# Language Learning

When a limit is reached, the block screen shows **one complete, ready-to-use sentence**. The learner can read it, listen to it, save it and say whether they remembered it. The aim is a bank of *standard sentences to reuse*, not grammar lessons: there are no sentence patterns, formulas or fill-in-the-blank drills.

The feature is **data-driven**. Languages, categories, selection weights and every sentence live in standard files; the Kotlin code names no language, no category and holds no vocabulary (section 4). The one frozen exception is the historical database migration 12 to 13, which has to name the two tags the old enum values became.

## 1. Files

```
app/src/main/assets/learning/
  manifest.json                    registry: study languages, selection pools, categories
  phrases/<category id>.json       the sentences of one category
app/learning-schema/
  manifest.schema.json             JSON Schema (draft 2020-12) of manifest.json
  phrases.schema.json              JSON Schema (draft 2020-12) of a phrase file
app/src/test/resources/learning/
  rules.json                       data for the content validator (character and syllable lists)
```

All files are UTF-8, Unicode NFC, LF line endings. `.vscode/settings.json` maps the schemas to the files for editor validation and completion.

### manifest.json

```json
{ "formatVersion": 1,
  "meaningLanguage": "vi",
  "languages": [
    {"tag": "en-US", "name": "English", "speech": "en-US"},
    {"tag": "zh-Hant-TW", "name": "繁體中文", "speech": "zh-TW", "readingSystem": "pinyin"} ],
  "pools": [{"id": "common", "weight": 60}, ...],
  "levelPools": {"C1": "advanced"},
  "categories": [{"id": "daily_conversation", "idPrefix": "daily", "pool": "common",
                  "title": {"en": "Daily Conversation", "vi": "Giao tiếp hằng ngày"}}, ...] }
```

| Field | Meaning |
| :--- | :--- |
| `meaningLanguage` | BCP 47 tag of the learner's own language: meanings and usage notes are written in it. It is never a study language. |
| `languages[].tag` | Canonical BCP 47 tag (`zh-Hant-TW`: language, ISO 15924 script, region). It is the key of the language in the content, in the database and in the settings, so **never change it**: a renamed tag orphans that language's progress and saved sentences and resets the learner's choice (renaming one needs a Room migration like `MIGRATION_12_13` and a settings rewrite). |
| `languages[].name` | The language's own name, shown on the language chips. |
| `languages[].speech` | Locale given to text-to-speech; may be less specific than `tag`. |
| `languages[].readingSystem` | Optional transcription shown under the sentence. When present, every phrase must carry a reading for the language. |
| `pools[].weight` | Desired percentage of *new* sentences drawn from the pool (a selection weight, not a share of study time). |
| `levelPools` | Phrases of a CEFR level are drawn from the given pool whatever their category says. |
| `categories[]` | `id` is also the file name; `idPrefix` starts every phrase id; `title` is keyed by UI language code and must have `en` (the fallback). |

### phrases/\<category id\>.json

```json
{"id": "daily_001", "level": "A2", "frequency": 5,
 "text": {"en-US": "How have you been lately?", "zh-Hant-TW": "你最近過得怎麼樣？", "vi": "Dạo này bạn thế nào?"},
 "reading": {"zh-Hant-TW": "Nǐ zuì jìn guò de zěn me yàng?"},
 "note": {"vi": "Hỏi thăm người quen lâu ngày không gặp."}}
```

| Field | Meaning |
| :--- | :--- |
| `id` | `<idPrefix>_<3 or more digits>` (the prefix has lowercase letters and digits only, no underscore). Progress is saved by id: **never rename or reuse an id**. Retire a sentence by deleting it; a new sentence takes a number higher than any id ever used in that category (not merely the next free one, which may be a retired id). |
| `level` | `A1`..`C1`: approximate CEFR difficulty of the sentence, judged from the first study language, shown on the card for every language. |
| `frequency` | 1 (rare) to 5 (said every day). Common sentences are shown more often. |
| `text` | The sentence in **every** study language plus its meaning in the meaning language. |
| `reading` | Transcription for exactly the languages that have a `readingSystem`. |
| `note` | When to use the sentence, in the meaning language only. |

The parser (`PhraseCatalog`) is strict: an unknown or missing field, a text missing for some language, a stray language, a non-canonical tag, a bad level or frequency, a duplicate id or an empty category throws. `LearningSchemaTest` keeps the schemas true to the real files and to the parser.

## 2. Content rules

* A **complete sentence** a person would really say: for Latin-script languages a capital letter, ending `. ? !`, at least four words, at most two sentences. A connector such as *On top of that* or *That being said* always appears inside a full sentence, because that exact text is what *Listen* speaks.
* **No** `…`, `+`, `S + V`-style notation or placeholders, in any field.
* Traditional Chinese is written as in **Taiwan** (計畫, 專案, 檔案, 資料庫, 晶片, 良率...): full-width punctuation, no Latin letters or digits, **no simplified characters**.
* Pinyin uses Hanyu Pinyin syllables with tone marks, but is laid out **one syllable per Han character, separated by spaces**, so each syllable lines up with its character (a learning aid; the word-joined orthography of ISO 7098 / GB/T 16159 is not used). Lowercase, first letter of each sentence capitalised. Neutral tones carry no mark, but only where the *character* allows it: particles (的 們 個 嗎 了 得 麼 吧 呢 啊), the second syllable of listed words (意思, 例子), a repeated character (謝謝, 聽聽) and the second verb of V-一-V; `rules.json` lists them and the test checks the character, not just the letters. Third-tone sandhi is **not** written. 不 and 一 are written as pronounced: `bú` before a 4th tone, `yí` before a 4th or neutral tone, `yì` before 1st-3rd tones, `yī` word-finally, in ordinals and weekdays; in a V-一-V repetition (試一試) 一 is toneless `yi`. Pinyin was chosen over Zhuyin because the learners are Vietnamese.
* Readings follow the **Taiwan Ministry of Education** dictionaries (《重編國語辭典修訂本》, 《一字多音審訂表》) where Taiwan and Mainland differ (品質 pǐn zhí, 研究 yán jiù, 星期 xīng qí, 消息 xiāo xí). The content has not yet been checked against them by a native speaker.

## 3. Standards used

BCP 47 language tags (RFC 5646) with ISO 15924 scripts · CEFR levels · JSON (RFC 8259) validated by JSON Schema 2020-12 · UTF-8 and Unicode NFC · Hanyu Pinyin (ISO 7098) · Android `Locale` and text-to-speech for pronunciation · `Compose` text tagged with the language so the right CJK glyph variants are drawn.

## 4. No vocabulary in code

Vocabulary means any word, sentence, meaning, note, category title, or list of characters or syllables of the languages taught. It belongs in the files above. `NoVocabularyInCodeTest` fails the build when

* a Han, Kana or Hangul character appears in any Kotlin file (main, test or androidTest, comments included), or
* any sentence, meaning, note or category title of the content appears in a Kotlin file.

The Kotlin code only knows closed standards: the CEFR scale and the language-independent behaviour (selection, scheduling, storage, speech).

## 5. Selection and review

`PhraseSelector` picks the next sentence for one language:

1. Sentences shown in the last 2 hours are skipped (unless nothing else is left). When all the sentences already seen are cooling down and the daily target of new ones is used up, they repeat, but never the one shown last.
2. Daily target: **5 new + 5 review**, alternating. A review is a sentence whose `nextReviewAt` has passed.
3. New sentences: pick a pool by weight, then a sentence by `frequency²`. A review turn draws among the 10 longest-waiting due sentences (`REVIEW_WINDOW`), because sentences that are shown but never rated stay due. With few blocks a day (about 3), roughly 1.5 new sentences a day appear, since new and review turns alternate.
4. Review turns have no upper limit: a sentence that is due is always preferred while the review count lags behind the new count (so "5 review" is a pacing rule, not a cap), weighted by `frequency` × `(MASTERED_STAGE + 1 − reviewStage)`, saved sentences ×2. Once the day's new sentences are used up and nothing is due, extra practice uses sentences already seen, weighted by `frequency / (1 + reviewStage)`: mastered sentences fade out.
5. Saved sentences are twice as likely to be picked among the sentences due for review.
6. Progress rows of sentences that no longer exist are ignored, so they cannot distort the daily target or the language balance.

`ReviewSchedule`: the first view schedules a review after 1 day; the first *Got it* (at any time) moves the sentence to 3 days, then 7 → 14 → 30, then 60 (mastered), but **only** when the sentence is due or this is its first rating; tapping it on extra practice that shows up early changes nothing, so the spacing cannot be skipped in an afternoon. *Review again* resets the sentence and brings it back after 4 hours. A sentence that is merely shown (the block screen closed by itself after 3 seconds) records a view and uses up the daily target but leaves its schedule alone: a due sentence stays due, and is offered again after the 2-hour cool-down, until it is rated.

`PhraseRepository` ties it together:

* The learner studies **one or several languages** of the registry. Progress is tracked **per language** (`phrase_progress` has the composite key `phraseId + language`). With several, each block uses the language with the fewest views today and the card shows the others as reference lines.
* Reopening the block screen within 60 seconds keeps the same sentence (nothing is written and none of the daily target is spent). The kept sentence is dropped as soon as its language is switched off or the feature is disabled.
* "Views today" for the language balance counts the distinct sentences touched today in each language, so repeated extra practice of one sentence does not move the balance.

## 6. Screens and settings

* **Block screen** (`BlockActivity` + `BlockViewModel`): the collapsed card shows the sentence, its reading and the meaning. Tapping it stops the 3-second auto close and reveals *Listen*, *Slow*, *Save*, *Review again / Got it*, the usage note and the reference lines. A failure in this part never breaks blocking: the card just does not appear.
* **Language learning** (dashboard card → `LearningScreen`): feature on/off, the languages from the manifest (at least one stays selected) and the saved sentences (listen, remove). Settings are in the `learning` SharedPreferences file, as BCP 47 tags.
* Texts are tagged with their language so devices not set to that language still draw the right glyph forms.

## 7. Speech

`PhraseSpeaker` wraps Android `TextToSpeech`. The engine starts only when the learner opens a card and is released as soon as the screen is stopped (the block screen is `singleInstance` and stays alive after Home), then restarted if the card is still open. Listen always answers: it speaks, or shows a message when the engine is still starting, when the device has no text-to-speech engine at all, or when it has no voice for the language (a Traditional Chinese voice is often not installed and has to be added in *Settings → Text-to-speech*). Android only reports whether a voice exists for the language, not for the region: a device with only a Mainland Chinese voice will speak the Taiwan text with Mainland readings of a few words. `AndroidManifest.xml` declares the `TTS_SERVICE` query, without which Android 11+ hides every speech engine from the app.

## 8. Storage, migration and backup

* `phrase_progress` is in the same Room database as the limits (version 13). `MIGRATION_11_12` dropped the old English-only table (**anything saved or progressed in that older build is discarded**: its ids named sentences that no longer exist). `MIGRATION_12_13` converted the stored language values from enum names to BCP 47 tags. Limits are untouched by both.
* `AppDatabaseSchemaTest` compares the migration's `CREATE TABLE` with the schema Room exported to `app/schemas/.../12.json` and `13.json` and checks the migration chain from version 7 has no gap. `MigrationTest` (instrumented, needs a device or emulator) runs the real migrations on SQLite.
* Progress (database) and settings (`learning.xml`) are included in the backup rules.

## 9. Tests and what they cannot check

`PhraseContentTest` validates the real files: sentence completeness, no pattern symbols, unique ids and sentences, trimmed NFC text, Traditional-only characters, **one pinyin syllable per Han character**, missing tone marks, the 不/一 convention, and that every study language has a rule set. `PhraseCatalogTest` checks the strict parser on placeholder fixtures. `LearningSchemaTest` checks the schemas. `NoVocabularyInCodeTest` enforces section 4. `PhraseSelectorTest`, `ReviewScheduleTest`, `LearningSettingsTest` and `PhraseRepositoryTest` cover the algorithm.

These tests check **form, not truth**. They cannot tell whether a tone mark is the right one, whether a polyphonic character has the right reading, or whether a sentence is idiomatic in Taiwan. **A native Mandarin speaker should review `zh-Hant-TW` and the pinyin before release**, and a native English speaker the English. The current content was written and proof-read by AI only.

## 10. How to add things

* **A sentence**: append an object to the right phrase file with an id higher than any ever used in that category; give it a text in every study language, a reading where required, a note. Run `./gradlew :app:testDebugUnitTest`: a failure names the id and the broken rule.
* **A category**: add it to `manifest.json` (`id`, `idPrefix`, `pool`, `title`) and create `phrases/<id>.json`. No Kotlin changes. `PhraseContentTest` expects at least 18 sentences per category and 150 in total, no empty pool, and pool weights adding up to 100.
* **A language**: add it to `languages` in `manifest.json`, then add its `text` (and `reading`) to **every** phrase. The app needs no Kotlin change, but `PhraseContentTest` picks the content checks by language/script code (`en` → Latin rules, `zh` + `Hant` + `pinyin` → the Chinese rules in `rules.json`) and fails with a clear message for a language it has no rule set for: add that rule set (data in `rules.json`, a small check in the test) so the new content is validated too. The device needs a text-to-speech voice for `speech`.
