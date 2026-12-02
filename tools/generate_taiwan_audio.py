"""Package the course's written readings as offline, synthesized Taiwan Mandarin audio.

Run after generate_beginner_curriculum.mjs. Requires ffmpeg, numpy, onnxruntime,
pypinyin 0.55, and the two pinned PrimeTTS files documented in LEARNING_CONTENT.md.
"""

import argparse
import json
import subprocess
from pathlib import Path
from tempfile import TemporaryDirectory

import numpy as np
import onnxruntime as ort
from pypinyin.style.bopomofo import converter


LEARNING = Path(__file__).resolve().parents[1] / "app/src/main/assets/learning"
LANGUAGE = "zh-Hant-TW"
VOICE_MODEL = "v21_mbistft_16k/primetts_v21_3voice.onnx"
TONE = {"ˊ": 2, "ˇ": 3, "ˋ": 4, "˙": 5}
PUNCTUATION = ",.?!"


def course_readings():
    readings = {}
    for path in sorted((LEARNING / "phrases" / LANGUAGE).glob("*.json")):
        for phrase in json.loads(path.read_text(encoding="utf-8")):
            entries = [(phrase["text"][LANGUAGE], phrase["reading"][LANGUAGE])]
            if "leadIn" in phrase:
                entries.append((phrase["leadIn"][LANGUAGE], phrase["leadInReading"][LANGUAGE]))
            entries.extend(zip(
                phrase.get("distractors", {}).get(LANGUAGE, []),
                phrase.get("distractorReadings", {}).get(LANGUAGE, []),
                strict=True,
            ))
            for text, reading in entries:
                if readings.setdefault(text, reading.lower()) != reading.lower():
                    raise ValueError(f"Conflicting readings for {text}")
    return readings


def phonemes(reading, symbols):
    ids, tones = [0], [0]
    for syllable in reading.split():
        bare = syllable.rstrip(PUNCTUATION)
        erhua = bare != "er" and bare.endswith("r") and len(bare) > 2
        bopo = converter.to_bopomofo(bare[:-1] if erhua else bare)
        tone = TONE.get(bopo[-1], 1)
        phones = bopo[:-1] if bopo[-1] in TONE else bopo
        if phones in tuple("ㄓㄔㄕㄖㄗㄘㄙ"):
            phones += "ㄭ"
        if erhua:
            phones += "ㄦ"
        for phone in phones:
            ids.extend((symbols[phone], 0))
            tones.extend((tone, 0))
        for mark in syllable[len(bare):]:
            ids.extend((symbols[mark], 0))
            tones.extend((0, 0))
    return {
        "x": np.array([ids], dtype=np.int64),
        "tone": np.array([tones], dtype=np.int64),
        "lang": np.zeros((1, len(ids)), dtype=np.int64),
        "x_lengths": np.array([len(ids)], dtype=np.int64),
        "sid": np.array([0], dtype=np.int64),
        "noise_scale": np.array([0.0], dtype=np.float32),
        "length_scale": np.array([1.05], dtype=np.float32),
    }


def generate(model):
    symbols = json.loads((model / "scripts/symbol_table.json").read_text(encoding="utf-8"))
    # The v2.1 frontend appends the syllabic vowel to the older symbol table.
    symbol_ids = dict(zip(symbols["symbols"] + ["ㄭ"], range(len(symbols["symbols"]) + 1)))
    options = ort.SessionOptions()
    options.intra_op_num_threads = 2
    session = ort.InferenceSession(model / VOICE_MODEL, sess_options=options, providers=["CPUExecutionProvider"])
    readings = course_readings()
    destination = LEARNING / "speech" / "zh-TW"
    destination.mkdir(parents=True, exist_ok=True)
    build = LEARNING.parents[4] / "build"
    build.mkdir(exist_ok=True)
    index, offset = {}, 0
    with TemporaryDirectory(dir=build, prefix="taiwan-audio-") as staging:
        sound = Path(staging) / "course.mp3"
        with sound.open("wb") as output:
            for i, (text, reading) in enumerate(readings.items(), 1):
                samples = session.run(None, phonemes(reading, symbol_ids))[0].reshape(-1)
                if samples.size < 1600 or not np.isfinite(samples).all() or np.max(np.abs(samples)) < 0.01:
                    raise ValueError(f"Silent or invalid synthesis for {text}")
                clip = subprocess.run(
                    ["ffmpeg", "-hide_banner", "-loglevel", "error", "-f", "f32le", "-ar", "16000", "-ac", "1",
                     "-i", "pipe:0", "-b:a", "32k", "-map_metadata", "-1", "-write_xing", "0", "-f", "mp3", "pipe:1"],
                    input=samples.astype("<f4").tobytes(), capture_output=True, check=True,
                ).stdout
                output.write(clip)
                index[text] = [offset, len(clip), reading]
                offset += len(clip)
                if i % 50 == 0:
                    print(f"Synthesized {i}/{len(readings)}", flush=True)
        sound.replace(destination / "course.mp3")
        (destination / "index.json").write_text(json.dumps(index, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"Packaged {len(index)} clips ({offset:,} bytes)")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("model", type=Path, help="Directory containing the pinned PrimeTTS files")
    generate(parser.parse_args().model)
