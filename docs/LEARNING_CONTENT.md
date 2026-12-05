# Language Learning

When a limit is reached, the block screen shows **one complete, ready-to-use sentence**. The learner can read it, listen to it, save it and say whether they remembered it. The aim is a bank of *standard sentences to reuse*, not grammar lessons: the only structure shown is a one-line formula of the sentence being studied (the `grammar` field); the later question forms (section 11) include a fill-in-the-blank written with each sentence.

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
    {"tag": "en-US", "name": "English", "speech": "en-US", "levels": ["B1", "B2", "C1"]},
    {"tag": "zh-Hant-TW", "name": "繁體中文", "speech": "zh-TW", "readingSystem": "pinyin", "levels": ["A1", "A2", "B1"], "simplestFirst": true} ],
  "pools": [{"id": "everyday", "weight": 60}, {"id": "situations", "weight": 40}],
  "levelPools": {},
  "categories": [{"id": "cafe_order", "idPrefix": "cafe", "pool": "everyday",
                  "title": {"en": "At the Café"}}, ...] }
```

| Field | Meaning |
| :--- | :--- |
| `meaningLanguage` | BCP 47 tag of the learner's own language: meanings and usage notes are written in it. It is never a study language. |
| `languages[].tag` | Canonical BCP 47 tag (`zh-Hant-TW`: language, ISO 15924 script, region). It is the key of the language in the content, in the database and in the settings, so **never change it**: a renamed tag orphans that language's progress and saved sentences and resets the learner's choice (renaming one needs a Room migration like `MIGRATION_12_13` and a settings rewrite). |
| `languages[].name` | The language's own name, shown on the language chips. |
| `languages[].speech` | Locale given to text-to-speech; may be less specific than `tag`. |
| `languages[].startWith` | Optional list of category ids a language starts with. Traditional Chinese lists all thirteen lessons in manifest order; new sentences are taken in turn from the lesson seen least. Each lesson contains 8–10 items. |
| `languages[].levels` | Optional track of the language. The rebuilt source set is deliberately A1 only: 147 items: greetings, identity, countries, objects, numbers, dates, measure words, possession, longer and linked sentences, then yes-or-no questions, large numbers and the remaining course words and four vocabulary groups (titles, names, animals, things). |
| `languages[].simplestFirst` | Optional boolean: teach this language from the simplest sentence to the most complex. New sentences then come from the easiest (shortest) third of what is left in the current group, so the track climbs as the easy ones are used up. On for Traditional Chinese, because the learner is just beginning in it; English takes complex and compound sentences of every kind from the start. |
| `languages[].readingSystem` | Optional transcription shown under the sentence. When present, every phrase must carry a reading for the language. |
| `pools[].weight` | Desired percentage of *new* sentences drawn from the pool (a selection weight, not a share of study time). |
| `levelPools` | Phrases of a CEFR level are drawn from the given pool whatever their category says. May be empty (it is, in the current content: every category's own pool applies). |
| `categories[]` | `id` is also the file name; `idPrefix` starts every phrase id; `title` is keyed by UI language code and must have `en` (the fallback). For a numbered lesson, `advanced: true` introduces the category's sentences after the foundation sentences. |

### phrases/\<category id\>.json

```json
{"id": "cafe_002", "level": "A1", "frequency": 5,
 "text": {"en-US": "Can I have a medium iced latte, please?", "zh-Hant-TW": "請給我一杯中杯冰拿鐵。", "vi": "Cho tôi một ly latte đá cỡ vừa nhé."},
 "reading": {"zh-Hant-TW": "Qǐng gěi wǒ yì bēi zhōng bēi bīng ná tiě."},
 "grammar": {"en-US": "Can + I + V + this + on?", "zh-Hant-TW": "S + 可以 + V + 嗎？"},
 "note": {"vi": "Bạn gọi đồ uống, nói rõ cỡ ly và nóng hay lạnh."}}
```

| Field | Meaning |
| :--- | :--- |
| `id` | `<idPrefix>_<3 or more digits>` (the prefix has lowercase letters and digits only, no underscore). Progress is saved by id: **never rename or reuse an id**. Retire a sentence by deleting it; a new sentence takes a number higher than any id ever used in that category (not merely the next free one, which may be a retired id). The first content set (prefixes `daily`, `resp`, `agree`, `think`, `conn`, `op`, `work`, `tech`: function-based categories such as *Agreement* or *Technical*) was replaced in full by everyday scenes; those prefixes are retired and **must not be reused**, or old progress would attach to new sentences. |
| `level` | `A1`..`C1`: approximate CEFR difficulty of the sentence, judged from its English line. |
| `levels` | Optional, by language tag: the level of the sentence **in that language** when it differs from `level` (a sentence can be easy in English and hard in Chinese, as with a short request that uses the 把 pattern). Each language's track and its simplest-first order use this level, and the card shows it. |
| `frequency` | 1 (rare) to 5 (said every day). Common sentences are shown more often. |
| `text` | The sentence in **every** study language plus its meaning in the meaning language. |
| `reading` | Transcription for exactly the languages that have a `readingSystem`. |
| `note` | When to use the sentence, in the meaning language only. |
| `grammar` | For **every study language**, the **formula** of that language's sentence, shown under the question while the learner tries to say it (section 11), for example `Could you + V + O + because + S + have to + V?`. Parts are joined by ` + `; the fixed words of the sentence stay as they are and the rest are slots (`S` subject, `V` verb, `V-ing`, `V-ed`, `O`, `N`, `Adj`, `Adv`, `Time`, `Place`, `Num+M`, `Clause`). Each language has its own, because each has its own word order. It follows the sentence word by word, ends with the sentence's own final mark, at most 120 characters, English formulas in Latin letters only, Chinese ones with Traditional characters for the fixed words, no Vietnamese. |

The parser (`PhraseCatalog`) is strict: an unknown or missing field, a text missing for some language, a stray language, a non-canonical tag, a bad level or frequency, a duplicate id or an empty category throws. `LearningSchemaTest` keeps the schemas true to the real files and to the parser.

## 2. Content rules

* **Source: everyday conversation.** Each category is one ordinary scene (meeting a friend, ordering at a café, eating out, shopping, making plans, getting around, being at home, a phone call, feeling unwell, chatting with neighbors, hobbies and free time, planning a weekend trip, getting to know someone new) and its sentences are the lines of a realistic dialogue in it, both speakers' lines. Write what people actually say in that moment in Taiwan, not textbook or specialist language (no jargon, no lecture or paper phrasing). Each line must still make sense alone on a card; the `note` says who speaks and when, which carries the context of the dialogue. Keep dialogue-only replies out unless they can be padded into a natural full sentence ("Sounds good to me.", not "OK.").
* **Where the later scenes come from.** *Hobbies & Free Time*, *A Weekend Trip* and *Getting to Know Someone* were adapted from the situations of public everyday-English conversation videos (the beginner video "Simple Daily English Conversations | Listening and Speaking Practice for Beginners" and the "Max and Mia" podcast episode "Learn English the Smart Way: Real Dialogues for Daily Life", read through their public transcripts): who the speakers are, what they talk about and how a talk moves from one turn to the next. **Every sentence in the files was written afresh**; no line of any transcript is copied, so there is no third-party text in the app. Treat any new video the same way: take the situation and the flow, write the sentences yourself.
* **Complex and compound sentences, in full.** Everyday talk is more than "Yes." and "Me too.": every scene also carries lines that join two ideas with a conjunction (*because, if, although, so, but, while, since, so that, whether*; 因為, 如果, 雖然, 所以, 但是, 既然) or with a relative clause. Both halves are always written out, never cut to a fragment, and the sentence still stands alone on a card. The first set of scenes was mostly short simple lines (about 7 words on average, 14% with a conjunction); the lines added since (ids `…_021` upward in each scene, level B1-B2) are of this kind.
* A **complete sentence** a person would really say: for Latin-script languages a capital letter, ending `. ? !`, at least four words, at most two sentences. A connector such as *On top of that* or *That being said* always appears inside a full sentence, because that exact text is what *Listen* speaks.
* **No** `…`, `+`, `S + V`-style notation or placeholders, in any field.
* Traditional Chinese is written as in **Taiwan** (計畫, 專案, 檔案, 資料庫, 晶片, 良率...): full-width punctuation, no Latin letters or digits, **no simplified characters**.
* Pinyin uses Hanyu Pinyin syllables with tone marks, but is laid out **spaced by syllable** to help learners identify tones. An erhua suffix joins its preceding syllable (這兒, zhèr). Sentence beginnings and proper names start with a capital. Neutral tones carry no mark, but only where the *character* allows it: particles (的 們 個 嗎 了 得 麼 吧 呢 啊), the second syllable of listed words (意思, 例子, 位子, 認識), a repeated character (謝謝, 聽聽) and the second verb of V-一-V; `rules.json` lists them and the test checks the character, not just the letters. Third-tone sandhi is **not** written. 不 and 一 are written as pronounced: `bú` before a 4th tone, `yí` before a 4th or neutral tone, `yì` before 1st-3rd tones, `yī` word-finally, in ordinals and weekdays; in a V-一-V repetition (試一試) 一 is toneless `yi`. Pinyin was chosen over Zhuyin because the learners are Vietnamese.
* Readings follow the **Taiwan Ministry of Education** dictionaries (《重編國語辭典修訂本》, 《一字多音審訂表》) where Taiwan and Mainland differ (品質 pǐn zhí, 研究 yán jiù, 星期 xīng qí, 消息 xiāo xí). The Concised Mandarin Chinese Dictionary (《國語辭典簡編本》) takes priority for the modern learner readings. See the sources and pronunciation conventions in [CHINESE_CONTENT_RULES.md](CHINESE_CONTENT_RULES.md).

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
7. **Courses with word cards (Traditional Chinese).** The daily amount counts new **words** (readings do not count). New **sentences** have an allowance of the same size, and a sentence opens only once every course word in it has been introduced (`SentenceUnlock`; it cuts the sentence with the longest known word first). Characters that are not course words (names, 們, particles) never block a sentence, and a sentence with no course word at all follows lesson order. Sentences do not count towards finishing a lesson (`CourseLesson`): about 60 sentences need words of a later lesson, so they open as those words are introduced. A sentence already seen stays reviewable whatever its words.

The first correct answer schedules confirmation one day later. A second correct answer at or after that due time confirms the item and opens the harder sentence formats. Subsequent gaps are 3, 7, 14 and 30 days, then 60 days for maintenance. Early extra practice leaves the due date and stage in place. A miss resets the item and schedules it four hours later. Showing a card by itself records the view and leaves its due date in place.

`PhraseRepository` ties it together:

* The learner studies **one or several languages** of the registry. Progress is tracked **per language** (`phrase_progress` has the composite key `phraseId + language`). With several, each block uses the language with the fewest views today. **A card and its question show one language only** (plus the Vietnamese meaning); there are no reference lines of the other language.
* **Tracks.** A language draws its sentences only from its track (`languages[].levels`); the review counts, the daily target and the wrong options of a question all use that track. Within a track, new sentences come from the simplest level that still has unseen ones (Chinese: all of A1, then A2).
* **Focus: a day, a week, a month.** A day is 5 new sentences and the reviews due. A week is **one group** (scene) of the track, chosen by `FocusPlan` from the week number (every device gives the same group in the same week; only scenes with at least 4 sentences in the track count); new sentences come from it while it still has unseen ones, then from the rest. A month is about four such groups in a row, the main scenes first (the manifest's order), and the cycle then goes on to the next four.
* Reopening the block screen within 60 seconds keeps the same sentence (nothing is written and none of the daily target is spent). The kept sentence is dropped as soon as its language is switched off or the feature is disabled.
* "Views today" for the language balance counts the distinct sentences touched today in each language, so repeated extra practice of one sentence does not move the balance.

## 6. Screens and settings

* **Block screen** (`BlockActivity` + `BlockViewModel`): the card fills the screen and shows **one exercise** whenever Language learning is on (section 11): the meaning in Vietnamese on top, four sentences in the study language to choose from, *I don't know* and *Check* on one row; the *Close* button stays below it. After the answer the card shows the verdict, the right sentence as before (level and category, *Save*, one block per study language with its reading and a play / pause button, the meaning, the usage note and when it will come back) and *Next question*. There is no title, heart icon or "limit reached" line while the card shows. The screen closes itself after **30 seconds without a touch** (any touch restarts the count, and it is paused while a sentence is read aloud). The sentence is chosen by `BlockViewModel.prepareBeforeLaunch` just before the activity starts, and the question is built a moment later (the screen fades in when it is ready). When the feature is off or no sentence is available the plain "Time's up" screen shows instead. A failure in this part never breaks blocking: the card just does not appear (if only the question fails, the sentence card is shown).
* **Language learning** (dashboard card → `LearningScreen`): feature on/off, the languages from the manifest (at least one stays selected), then collapsible sections for today's sentences, the saved sentences and a library of every sentence filterable by category (each with a play / pause button; today's sentences can be saved). Settings are in the `learning` SharedPreferences file, as BCP 47 tags.
* The same screen has the card **Bonus time from learning**: a switch and the choice of ratio, 5:1 or 10:1 (section 11).
* Texts are tagged with their language so devices not set to that language still draw the right glyph forms.

## 7. Speech

Built-in Taiwanese Mandarin lines, partner turns and words use bundled offline speech. Playback takes a byte range from `learning/speech/zh-TW/course.mp3` using `index.json`. The clips are synthesized using the Xinran voice from [PrimeTTS v2.1](https://huggingface.co/Luigi/PrimeTTS), released under Apache 2.0.

Other text uses Android text-to-speech. Traditional Chinese requires a locally installed Taiwan voice for this fallback. The listening exercise unlocks its choices after playback starts. The learner can turn on pinyin beside the audio while answering. The meaning stays hidden until the result, where both appear automatically. The learner can skip the question even before playback. Skipping before the audio starts leaves the existing review schedule in place.

To refresh the clips after changing text or pinyin, download the pinned model and symbol table. Python needs `numpy`, `onnxruntime` and `pypinyin==0.55.0`. Put `ffmpeg` on the path.

```sh
hf download Luigi/PrimeTTS v21_mbistft_16k/primetts_v21_3voice.onnx scripts/symbol_table.json --revision 7c47a46121d7006b2fc3cf7c49349fe5a86a9c5d --local-dir /path/to/PrimeTTS
python tools/generate_taiwan_audio.py /path/to/PrimeTTS
```

## 8. Storage, migration and backup

* `phrase_progress` is in the same Room database as the limits (version 13). `MIGRATION_11_12` dropped the old English-only table (**anything saved or progressed in that older build is discarded**: its ids named sentences that no longer exist). `MIGRATION_12_13` converted the stored language values from enum names to BCP 47 tags. Limits are untouched by both.
* `AppDatabaseSchemaTest` compares the migration's `CREATE TABLE` with the schema Room exported to `app/schemas/.../12.json` and `13.json` and checks the migration chain from version 7 has no gap. `MigrationTest` (instrumented, needs a device or emulator) runs the real migrations on SQLite.
* Progress (database) and settings (`learning.xml`) are included in the backup rules.

## 9. Tests and what they cannot check

`PhraseContentTest` validates the real files: sentence completeness, no pattern symbols, unique ids and sentences, trimmed NFC text, Traditional-only characters, syllable count including erhua, missing tone marks, the 不/一 convention, and that every study language has a rule set. `PhraseCatalogTest` checks the strict parser on placeholder fixtures. `LearningSchemaTest` checks the schemas. `NoVocabularyInCodeTest` enforces section 4. `PhraseSelectorTest`, `ReviewScheduleTest`, `LearningSettingsTest` and `PhraseRepositoryTest` cover the algorithm.

Automated tests cover the content format and question behavior. The content review checks the partner turns, Vietnamese and English meanings, and Taiwan Mandarin vocabulary and pinyin against the lesson text and pronunciation references.

## 10. How to add things

* **A scene** (preferred way to grow the content): pick one everyday situation, write its dialogue turn by turn, drop the lines that need the previous line to make sense, and add the rest as a category (below). Neutral tones: only the particles, repeated characters and words listed in section 2 lose their tone mark; every other syllable (朋友, 東西, 喜歡 ...) is written with its full tone.
* **A sentence**: append an object to the right phrase file with an id higher than any ever used in that category; give it a text in every study language, a reading where required, a note. Run `./gradlew :app:testDebugUnitTest`: a failure names the id and the broken rule.
* **A category**: add it to `manifest.json` (`id`, `idPrefix`, `pool`, `title`) and create `phrases/<id>.json`. No Kotlin changes. `PhraseContentTest` expects at least 18 sentences per category and 150 in total, no empty pool, and pool weights adding up to 100.
* **A language**: add it to `languages` in `manifest.json`, then add its `text` (and `reading`) to **every** phrase. The app needs no Kotlin change, but `PhraseContentTest` picks the content checks by language/script code (`en` → Latin rules, `zh` + `Hant` + `pinyin` → the Chinese rules in `rules.json`) and fails with a clear message for a language it has no rule set for: add that rule set (data in `rules.json`, a small check in the test) so the new content is validated too. The device needs a text-to-speech voice for `speech`.

## 11. Questions and bonus time

The first recognition exercise reveals its choices after the learner has a chance to recall the answer. A correct answer schedules a spaced confirmation. A wrong answer offers one immediate retry and returns to the easiest format at the next scheduled review. Retries after seeing the correction count as practice. The first answer determines that turn's spaced review rating.

| Form | Prompt | Response |
|---|---|---|
| `CHOOSE` | Meaning and optional partner turn | Select the sentence matching the meaning. Built-in Chinese choices are natural sentences from the same lesson. |
| `HAN_CLOZE` | Meaning and sentence with a blank | Type the missing phrase in traditional characters. |
| `HAN` | Meaning | Type the sample wording in traditional characters. |
| `CLOZE` | Meaning and sentence with a blank | Fill the blank using the sentence's lesson vocabulary or its authored choices. |
| `MEANING` | Written text | Choose its meaning. |
| `ARRANGE` | Meaning and the first tile | Build the sentence from shuffled tiles. Chinese lesson tiles keep known words together. |
| `ARRANGE_FROM_MEANING` | Meaning | Put every tile in order with no starter tile. |
| `ARRANGE_FROM_PINYIN` | Pinyin | Transcribe the pinyin by putting every Han tile in order. |
| `PINYIN` | Characters | Type pinyin with tone marks or numbers (1–4, 0 or 5 for neutral tone). Ü can be typed as v or u:. |
| `LISTEN` | Audio | Play the clip and choose the meaning, written sentence, or pinyin. |

A new or missed sentence uses `CHOOSE`. On the first day, repeats of a correctly answered Chinese lesson sentence can move from guided blanks and tiles to reading and typing. Full-sentence arrangements join the rotation after confirmation. Listening joins at stage 3. Word repeats can reverse the prompt or ask the learner to write the word. The linked pinyin card practises pronunciation. A later spaced confirmation adds harder formats to the scheduled review rotation. Repeating an item on its first day keeps the same progress record and does not increment the review count. Dialogue recognition uses the partner turn and authored choices. Mean is optional when the partner turn is the prompt. When the translation is the prompt, it stays visible. The generator validates the boundaries of each authored cloze.

**Bonus time** uses a per-language switch and base seconds per correct answer on the Language learning screen. Each language also has an **Allow over daily cap** switch. Both switches start off and are saved in `learning.xml` by `BonusSettingsStore`.

* Every unassisted correct answer outside a retry can earn bonus time. The base is configurable from 2 to 20 seconds. When an optional hint is available and left unused, the maximum for that answer is 150% of the base. The use of an optional hint, retries after a miss, wrong answers and skipped questions earn zero.
* **The slower the answer, the smaller the share** (`ExerciseEngine.speedShare`). The timer starts when the answer controls appear. The share decreases from 100% to 10% over 40 seconds and then holds at 10%. The result shows the amount credited, explains when the cap limits the award, and indicates any portion credited over the cap.
* **The bonus is one bank shared by all limited apps** (`BonusBankStore`, file `bonus_bank.xml`, not backed up). The balance carries over at local midnight. Each language counts its own daily earnings against `BonusSettings.capMinutes` (30 by default). With **Allow over daily cap** enabled for that language, eligible answers keep earning time. When the switch is turned off, the cap applies to the full amount already earned in that language that day. On upgrade, the old shared daily earnings count toward both caps until local midnight. Bonus time is earned only against a used-up **daily or period quota**, excluding restricted time windows and earned-time blocks.
* **It can be spent at once, on any app.** After a right answer the result screen offers *Open <app> now · <time> of bonus left* when the bank has time; the monitor (`UsageMonitorService.spendBonus`) lets a limited app run past its limit while the bank has time and takes the time that passes out of the bank (`BonusSpending.spentMs`: only the gap between two checks up to 5 s, so a screen left off or another app in front spends nothing), so two apps never spend the same minutes. When the bank is empty the app is blocked again. Per-app balances of older builds were not carried over.
* Questions are shown whether bonus is on or off; the switch only decides whether answers earn time.

## 12. Daily amount, the two languages, pinyin and your own sentences

**Per language.** The card under the language tabs changes settings for the selected tab, including *New items per day*, *Which sentences*, custom sentences and *Bonus time*. Both bonus switches and the daily earnings belong to the selected language. The bonus bank is shared. A language without its own settings uses the applicable values from older builds.

**Little, every day.** The Language learning screen limits how many new words and sentences are introduced per language (3, 5, 8, 10, 15, 20, 25 or 30, with 5 by default). Practice of previously introduced words and sentences continues after the daily allowance is used, including pinyin cards for known words. The allowance resets at local midnight.

**One language or both.** The switches of the language tabs choose the languages studied on break. With one on, every question is in that language; with both on they take turns, one sentence each (`TrackChooser`: the language shown longest ago goes next).

**Hints fade out.** The learner can use Mean and Pin when the exercise offers them. A question eligible for a reward starts with its optional hints off. Showing an optional hint forfeits the reward for that question, even if the hint is hidden again. The target translation for a blank and the reading for an arrangement from pinyin are required prompts. A miss sends the card back to stage 0 and makes hints available again.

**Your own sentences.** *Which sentences* chooses the built-in sentences or the learner's own (`LearningSource`). With *My sentences* a language that has none of the learner's sentences uses the built-in ones, so a break always has a question. A sentence of your own is added with a form whose fields are the fields of an entry of `phrases/<category>.json`, for one study language:

| Field | Required | Meaning |
|---|---|---|
| language | yes | One of the study languages (its BCP 47 tag). |
| `text` | yes | The sentence in that language. |
| `text` (meaning) | yes | The same sentence in the learner's language: it is the cue of the question. |
| `reading` | no | The reading (pinyin) of a language that has a reading system. |
| `grammar` | no | The formula of the sentence, such as `S + V + O`; shown under the question when present. |
| `note` | no | When to use the sentence; shown on the sentence card when present. |
| `id`, `level`, `frequency`, `levels` | automatic | `id` is `my_<number>`, never reused; the others get fixed values, and every custom sentence is studied. |

The sentences are kept by `CustomPhraseStore` in the app's private file `learning_custom_phrases.json`, an array of entries in the same shape as the phrase files (with only the language of the sentence and the meaning in `text`), so the format is the documented one. They join the catalog in a category *My sentences* (`PhraseCatalog.load`); the built-in files, their schemas and tests are untouched. A damaged file or entry is skipped when reading and never breaks the break screen. The file is part of the backup, next to the progress of those sentences.

## 13. Compact track and generated practice

The built-in track contains 342 foundation sentences and 34 advanced conversation turns in 40 groups. Each lesson's conversation group follows its foundation sentences. The checker verifies the size of both parts and the 10% ratio across the course. Each Chinese item has a partner turn, a typed blank and a transfer prompt. [Curriculum and PDF coverage](TRADITIONAL_CHINESE_CURRICULUM.md)

## Word cards

The generator creates two cards per distinct vocabulary entry, 810 cards for 405 words. Recognition introduces a word through its meaning and uses one place in the daily allowance. Its pinyin card becomes available after the recognition card is answered correctly. Confirmed recognition cards can also ask for the traditional spelling. The daily allowance counts new words; new sentences have an allowance of their own and open once the words in them are introduced (section 5, item 7). A new sentence that contains a word learned today is chosen before other new sentences (`SentenceUnlock.preferAnchored`). Lesson 1 teaches the plural pronouns 我們, 你們 and 他們 and the polite 您 (Hán Việt: nâm, MOE reading ㄋㄧㄣˊ) as words (supplemental vocabulary). Lessons 2, 3 and 5 add 前面, 舒服, 其實 and 方便 the same way. Each appears in at least two sentences of its lesson. The course displays `shū fú` for 舒服 and accepts `shū fu` in pinyin exercises. [MOE Concised Mandarin Chinese Dictionary](https://dict.concised.moe.edu.tw/dictView.jsp?ID=35270), [MOE Revised Mandarin Chinese Dictionary](https://dict.revised.moe.edu.tw/search.jsp?word=%E8%88%92%E6%9C%8D). The words that fill the same slot of a sentence (`slotGroups`) live in `tools/lessons/shared.json` and the generator writes them to `vocabulary.json`.
