package com.oryvii.unscroll.data.learning

import java.text.Normalizer
import kotlin.random.Random

/**
 * The tap-only rungs of an earlier design, chosen by review stage (the block screen uses [ExerciseMode]). [capSeconds] is the most study
 * seconds one item can credit: recognition (choosing) credits less than building a sentence from tiles.
 */
enum class Rung(val capSeconds: Int, val isArrangement: Boolean) {
    ARRANGE_FIRST(20, true),
    CHOOSE(20, false),
    ARRANGE_MEANING(25, true),
    LISTEN(20, false),
    ARRANGE_EXTRAS(40, true),
    MAINTENANCE(15, false)
}

enum class ExerciseMode {
    /** Pick the right sentence in the study language from four choices. */
    CHOOSE,
    /** Pick the missing word of the sentence. */
    CLOZE,
    /** Read the sentence without its reading and pick what it means. */
    MEANING,
    /** Build the sentence from word tiles; the first tile is already in place. */
    ARRANGE,
    /** Build the entire sentence from its meaning or pinyin, with every tile movable. */
    ARRANGE_FROM_MEANING,
    ARRANGE_FROM_PINYIN,
    /** See the characters and type their reading with tones. */
    PINYIN,
    /** Produce the traditional characters from the meaning. */
    HAN,
    /** Produce the missing traditional characters from the meaning and the rest of the sentence. */
    HAN_CLOZE,
    /** Hear a sentence and pick its meaning, characters, or reading. */
    LISTEN;

    val arrangesWholeSentence: Boolean get() = this == ARRANGE_FROM_MEANING || this == ARRANGE_FROM_PINYIN
    val usesTiles: Boolean get() = this == ARRANGE || arrangesWholeSentence
    val usesTextInput: Boolean get() = this == PINYIN || this == HAN || this == HAN_CLOZE
}

/** What the learner picks after hearing the sentence in [ExerciseMode.LISTEN]. */
enum class ListenAnswer {
    /** What the sentence means. */
    MEANING,
    /** The characters of the sentence. */
    HAN,
    /** The reading (pinyin) of the sentence. */
    PINYIN
}

/** A listening question answered by the written sentence or its reading: [options] hold the [target]. */
data class ListenQuestion(
    val answer: ListenAnswer,
    val options: List<String>,
    val target: String,
    /** The reading of each sentence option by its text; empty when the options are the readings themselves. */
    val readings: Map<String, String>
)

/** A fill-in-the-blank question written with the sentence. */
data class ClozeQuestion(
    val maskedSentence: String,
    val answer: String,
    val options: List<String>
)

/** Shuffled [tiles], the ordered [answer], and an optional starter provided in guided practice. */
data class ArrangeQuestion(
    val start: String?,
    val tiles: List<String>,
    val answer: List<String>
)

internal data class HanChunk(val text: String, val range: IntRange)

/**
 * Pure logic of the exercise: which rung, which units and options to show, how an answer is judged and how
 * much study time and bonus time it credits. It names no language: a sentence is cut into words, or into
 * characters when it is written in Han script, and the options come from the catalog itself.
 */
object ExerciseEngine {
    const val MAX_ARRANGE_HAN = 10
    /** Immediate start: no artificial 0.0s delay before bonus begins counting down. */
    const val TOO_FAST_MS = 0L

    /** Bonus starts at 100% at 0 ms and counts down smoothly to [SLOWEST_BONUS_SHARE] at [SLOWEST_BONUS_MS]. */
    const val FULL_BONUS_MS = 0L

    /** From here on (and for any slower answer) a right answer earns only [SLOWEST_BONUS_SHARE] of the full bonus. */
    const val SLOWEST_BONUS_MS = 40_000L
    const val SLOWEST_BONUS_SHARE = 0.1

    /** Study seconds one question is worth at best: with the ratio it gives the largest bonus of a question (4 s at 5:1). */
    const val QUESTION_STUDY_SECONDS = 20
    const val OPTION_COUNT = 4

    /**
     * Require the first correct answer and two successful scheduled reviews before locking hints.
     * A miss sends the item back to stage 0 and makes hints available again.
     */
    const val READING_HIDDEN_FROM_STAGE = 3

    /**
     * Hints are taken away one at a time as an item is remembered: stages below this one have meaning and reading,
     * from this stage the meaning is locked off (reading only), and from [READING_HIDDEN_FROM_STAGE] the reading is too (characters only).
     */
    const val MEANING_HIDDEN_FROM_STAGE = 2

    private const val LISTEN_FROM_STAGE = 3

    fun readingVisible(reviewStage: Int): Boolean = reviewStage < READING_HIDDEN_FROM_STAGE

    fun meaningVisible(reviewStage: Int): Boolean = reviewStage < MEANING_HIDDEN_FROM_STAGE

    /** A missed sentence comes back (practice only) once more after this many questions about other sentences. */
    const val REASK_AFTER_QUESTIONS = 3

    /** At most this many missed sentences wait for their re-ask; the oldest is dropped first. */
    const val MAX_PENDING_REASKS = 3

    /** Seconds the learner has to try to say the sentence before the choices can be shown (retrieval before recognition). */
    const val RECALL_SECONDS = 1

    /** The longest Han sentence whose reading is typed in full. */
    const val MAX_TYPED_HAN = 8
    private const val MAX_ARRANGE_WORDS = 10
    private const val MAX_EXTRA_TILES = 2

    /**
     * Lesson sentences can try harder formats on their first day as the same item reappears.
     * On later days the review stage guides format selection, with listening reserved for advanced reviews.
     */
    fun modesFor(
        reviewStage: Int,
        seenCount: Int,
        chinese: Boolean,
        lessonPractice: Boolean = false,
        introducedToday: Boolean = false
    ): List<ExerciseMode> {
        if (reviewStage <= 0) return listOf(ExerciseMode.CHOOSE)
        // A sentence met for the first time today: repeats borrow the review formats for variety. This only changes
        // how it is asked; a repeat that is not yet due never moves the review schedule ([ReviewSchedule.rate]).
        // Only the Traditional Chinese course does this; other languages keep their recognition-only first day.
        if (introducedToday && chinese) {
            return firstDayModes(
                seenCount,
                listOf(
                    ExerciseMode.CLOZE, ExerciseMode.ARRANGE, ExerciseMode.MEANING,
                    ExerciseMode.PINYIN, ExerciseMode.HAN_CLOZE, ExerciseMode.HAN, ExerciseMode.CHOOSE
                )
            )
        }
        if (reviewStage < ReviewSchedule.CONFIRMED_STAGE && !lessonPractice) return listOf(ExerciseMode.CHOOSE)
        val ladder = when {
            reviewStage < ReviewSchedule.CONFIRMED_STAGE ->
                listOf(ExerciseMode.CLOZE, ExerciseMode.ARRANGE, ExerciseMode.MEANING)
            chinese && reviewStage == ReviewSchedule.CONFIRMED_STAGE ->
                listOf(ExerciseMode.HAN_CLOZE, ExerciseMode.HAN, ExerciseMode.ARRANGE, ExerciseMode.PINYIN)
            chinese ->
                listOf(ExerciseMode.HAN, ExerciseMode.PINYIN, ExerciseMode.MEANING, ExerciseMode.HAN_CLOZE, ExerciseMode.ARRANGE)
            else -> listOf(ExerciseMode.ARRANGE, ExerciseMode.CLOZE, ExerciseMode.MEANING)
        }
        val formats = buildList {
            addAll(ladder)
            if (lessonPractice && ExerciseMode.CLOZE !in ladder) add(ExerciseMode.CLOZE)
            if (reviewStage >= ReviewSchedule.CONFIRMED_STAGE) {
                add(ExerciseMode.ARRANGE_FROM_MEANING)
                if (chinese) add(ExerciseMode.ARRANGE_FROM_PINYIN)
            }
        }
        val reviewFormats = if (reviewStage >= LISTEN_FROM_STAGE) formats + ExerciseMode.LISTEN else formats
        return rotateModes(reviewFormats, seenCount)
    }

    /**
     * Word recognition starts with meaning-to-character choices and adds the reverse direction and writing.
     * Its [CategoryKind.TYPING] companion continues to practise the reading.
     */
    fun wordModesFor(
        kind: CategoryKind,
        reviewStage: Int,
        seenCount: Int,
        introducedToday: Boolean = false
    ): List<ExerciseMode> = when {
        kind == CategoryKind.TYPING -> listOf(ExerciseMode.PINYIN, ExerciseMode.CHOOSE)
        reviewStage <= 0 -> listOf(ExerciseMode.CHOOSE)
        introducedToday -> firstDayModes(seenCount, listOf(ExerciseMode.MEANING, ExerciseMode.HAN, ExerciseMode.CHOOSE))
        reviewStage >= ReviewSchedule.CONFIRMED_STAGE && seenCount % 2 == 0 ->
            listOf(ExerciseMode.HAN, ExerciseMode.MEANING, ExerciseMode.CHOOSE)
        seenCount % 2 == 0 -> listOf(ExerciseMode.MEANING, ExerciseMode.CHOOSE)
        else -> listOf(ExerciseMode.CHOOSE)
    }

    /** Adds one supported format per repeat after the first recognition question, then rotates through them. */
    private fun firstDayModes(seenCount: Int, formats: List<ExerciseMode>): List<ExerciseMode> {
        val repeatIndex = seenCount.coerceAtLeast(2) - 2
        return rotateModes(formats.take(repeatIndex + 1), repeatIndex)
    }

    private fun rotateModes(formats: List<ExerciseMode>, index: Int): List<ExerciseMode> {
        val first = Math.floorMod(index, formats.size)
        val ordered = formats.drop(first) + formats.take(first)
        return if (ExerciseMode.CHOOSE in ordered) ordered else ordered + ExerciseMode.CHOOSE
    }

    fun rungFor(stage: Int, firstSession: Boolean): Rung = when {
        stage <= 0 && firstSession -> Rung.ARRANGE_FIRST
        stage <= 1 -> Rung.CHOOSE
        stage == 2 -> Rung.ARRANGE_MEANING
        stage == 3 -> Rung.LISTEN
        stage == 4 -> Rung.ARRANGE_EXTRAS
        else -> Rung.MAINTENANCE
    }

    /** A Han sentence of more than [MAX_ARRANGE_HAN] characters is never arranged: it is chosen instead. */
    fun effectiveRung(rung: Rung, text: String): Rung {
        if (!rung.isArrangement || !hasHan(text) || units(text).size <= MAX_ARRANGE_HAN) return rung
        return if (rung == Rung.ARRANGE_EXTRAS) Rung.MAINTENANCE else Rung.CHOOSE
    }

    /** Lower-case words without punctuation (apostrophes kept), or the Han characters of a Han sentence. */
    fun units(text: String): List<String> =
        if (hasHan(text)) {
            text.filter { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN }.map { it.toString() }
        } else {
            text.split(' ').map { word -> word.lowercase().filter { it.isLetterOrDigit() || it == '\'' } }.filter { it.isNotEmpty() }
        }

    /** Exact comparison of the units; identical tiles are interchangeable because strings are compared, never tile ids. */
    fun matches(answer: List<String>, target: List<String>): Boolean = answer == target

    /** Bonus milliseconds for [studySeconds] study seconds at a ratio of [ratio] study minutes per bonus minute (5 means 5:1). */
    fun bonusMs(studySeconds: Double, ratio: Int): Long {
        require(ratio > 0) { "The ratio must be positive" }
        return (studySeconds * 1000 / ratio).toLong()
    }

    /**
     * Share of the question's full bonus an answer earns by how long the learner took after the choices appeared:
     * all of it up to [FULL_BONUS_MS], then less and less (a straight line) down to [SLOWEST_BONUS_SHARE] at
     * [SLOWEST_BONUS_MS], so letting the screen sit before answering never pays more than answering at once.
     */
    fun speedShare(thinkingMs: Long): Double = when {
        thinkingMs <= FULL_BONUS_MS -> 1.0
        thinkingMs >= SLOWEST_BONUS_MS -> SLOWEST_BONUS_SHARE
        else -> 1.0 - (1.0 - SLOWEST_BONUS_SHARE) * (thinkingMs - FULL_BONUS_MS) / (SLOWEST_BONUS_MS - FULL_BONUS_MS)
    }

    /**
     * Bonus milliseconds one multiple-choice answer earns: only a correct answer counts, not one given in a blink
     * ([TOO_FAST_MS]), at most [QUESTION_STUDY_SECONDS] study seconds divided by the ratio, and less the slower
     * it came ([speedShare]). [thinkingMs] is the time from showing the choices to the answer.
     */
    fun choiceBonusMs(correct: Boolean, thinkingMs: Long, ratio: Int): Long {
        if (!correct || thinkingMs < TOO_FAST_MS) return 0L
        return bonusMs(QUESTION_STUDY_SECONDS * speedShare(thinkingMs), ratio)
    }

    /** A right answer given with no optional hint shown earns this share (in percent) of the normal per-answer bonus. */
    const val HINT_FREE_BONUS_PERCENT = 150

    /**
     * The most bonus seconds one right answer can earn: [baseSeconds] from the settings, or [HINT_FREE_BONUS_PERCENT] of it
     * (rounded half up) for a [hintFree] answer. The live ticker and the credit both use this, so they cannot disagree.
     */
    fun bonusSecondsFor(baseSeconds: Int, hintFree: Boolean): Int =
        if (hintFree) (baseSeconds * HINT_FREE_BONUS_PERCENT + 50) / 100 else baseSeconds

    /** Bonus milliseconds for a direct [maxSeconds] per-answer reward, scaled down by [speedShare]. */
    fun choiceBonusMsForSeconds(correct: Boolean, thinkingMs: Long, maxSeconds: Int): Long {
        if (!correct || maxSeconds <= 0 || thinkingMs < TOO_FAST_MS) return 0L
        return (maxSeconds * 1000.0 * speedShare(thinkingMs)).toLong()
    }

    /**
     * Four options for a choice: the target and its three own distractors when it has them; else the target and three other sentences of the same language, within 30% of its
     * length (widening to 50%, then to any length). The easy form takes two from the same scene and one from
     * another; the hard form takes the most similar sentences of the same scene. Never two equal options.
     */
    fun options(target: Phrase, pool: List<Phrase>, language: StudyLanguage, hard: Boolean, random: Random): List<String> {
        val targetText = target.text(language)
        // A sentence with its own distractors: three near-misses of the right sentence, so the choice is about one tiny detail.
        val own = target.distractors(language)
        if (own.size >= PhraseCatalog.DISTRACTOR_COUNT) return (listOf(targetText) + own.take(PhraseCatalog.DISTRACTOR_COUNT)).shuffled(random)
        val targetUnits = units(targetText)
        val others = pool.filter { it.supports(language) && it.id != target.id && it.text(language) != targetText }
        val chosen = LinkedHashMap<String, String>() // normalised key -> text
        chosen[key(targetUnits)] = targetText

        fun similarity(p: Phrase) = units(p.text(language)).count { it in targetUnits }
        fun take(candidates: List<Phrase>, count: Int) {
            var left = count
            for (p in candidates.shuffled(random).sortedByDescending(::similarity)) {
                if (left == 0) break
                val text = p.text(language)
                if (chosen.putIfAbsent(key(units(text)), text) == null) left--
            }
        }
        for (band in listOf(0.3, 0.5, Double.MAX_VALUE)) {
            val low = targetUnits.size * (1 - band)
            val high = targetUnits.size * (1 + band)
            val inBand = others.filter { units(it.text(language)).size.toDouble() in low..high }
            val sameScene = inBand.filter { it.category.id == target.category.id }
            val otherScene = inBand.filter { it.category.id != target.category.id }
            if (hard) {
                take(sameScene, OPTION_COUNT - chosen.size)
            } else {
                take(sameScene, minOf(2, OPTION_COUNT - chosen.size))
                take(otherScene, OPTION_COUNT - chosen.size)
            }
            take(inBand, OPTION_COUNT - chosen.size)
            if (chosen.size >= OPTION_COUNT) break
        }
        return chosen.values.toList().shuffled(random)
    }

    /**
     * Four meaning options for reading or listening. Built-in material has reviewed alternatives;
     * other cards use distinct meanings from the same scene first, then the rest of [pool].
     */
    fun meaningOptions(target: Phrase, pool: List<Phrase>, random: Random): List<String> {
        if (target.meaningDistractors.isNotEmpty()) {
            return (listOf(target.meaning) + target.meaningDistractors).shuffled(random)
        }
        val chosen = LinkedHashMap<String, String>()
        chosen[target.meaning.lowercase()] = target.meaning
        val others = pool.filter { it.id != target.id && it.meaning.isNotBlank() }
        val sameScene = others.filter { it.category.id == target.category.id }.shuffled(random)
        val otherScene = others.filter { it.category.id != target.category.id }.shuffled(random)
        for (candidate in sameScene + otherScene) {
            if (chosen.size >= OPTION_COUNT) break
            chosen.putIfAbsent(candidate.meaning.lowercase(), candidate.meaning)
        }
        return chosen.values.toList().shuffled(random)
    }

    /** The ways a heard sentence can be answered, in the order they take turns; only a language with a reading can be answered in writing. */
    fun listenAnswersFor(seenCount: Int, hasReading: Boolean): List<ListenAnswer> {
        if (!hasReading) return listOf(ListenAnswer.MEANING)
        val all = listOf(ListenAnswer.HAN, ListenAnswer.MEANING, ListenAnswer.PINYIN)
        val first = Math.floorMod(seenCount, all.size)
        return all.drop(first) + all.take(first)
    }

    /**
     * A question answered after hearing [target]: its four sentences ([ListenAnswer.HAN]) or their four readings
     * ([ListenAnswer.PINYIN]). By ear a sentence that sounds the same as the right one (the same toned reading, or one
     * of its accepted alternatives) would be a second right answer, so such a set is refused; so is a set where a
     * sentence has no reading, or (for readings) where two options sound the same. Null when the set cannot be made.
     */
    fun listenByEar(
        target: Phrase,
        pool: List<Phrase>,
        language: StudyLanguage,
        answer: ListenAnswer,
        random: Random
    ): ListenQuestion? {
        if (answer == ListenAnswer.MEANING) return null
        val sentence = target.text(language)
        val targetReading = target.reading(language)?.takeIf { it.isNotBlank() } ?: return null
        val sentences = options(target, pool, language, hard = false, random)
        if (sentences.size != OPTION_COUNT || sentence !in sentences) return null
        val known = HashMap<String, String>()
        known[sentence] = targetReading
        target.distractors(language).zip(target.distractorReadings(language)).forEach { (text, reading) -> known.putIfAbsent(text, reading) }
        for (phrase in pool) {
            val text = phrase.text(language)
            if (text in sentences && text !in known) phrase.reading(language)?.let { known[text] = it }
        }
        val readings = LinkedHashMap<String, String>()
        for (text in sentences) readings[text] = known[text]?.takeIf { it.isNotBlank() } ?: return null
        val accepted = listOf(targetReading) + target.alternativeReadings(language)
        if (sentences.any { it != sentence && PinyinAnswer.matches(readings.getValue(it), accepted) }) return null
        if (answer == ListenAnswer.HAN) return ListenQuestion(answer, sentences, sentence, readings)
        val spoken = sentences.map { readings.getValue(it) }
        for (i in spoken.indices) {
            for (j in i + 1 until spoken.size) {
                if (PinyinAnswer.matches(spoken[i], listOf(spoken[j])) || PinyinAnswer.matches(spoken[j], listOf(spoken[i]))) return null
            }
        }
        return ListenQuestion(answer, spoken, targetReading, emptyMap())
    }

    /** Where [word] stands in [sentence] (a whole word in a Latin sentence), or null when it is not there. */
    fun blankRange(sentence: String, word: String): IntRange? {
        if (hasHan(sentence)) {
            val at = sentence.indexOf(word)
            return if (at < 0) null else at until at + word.length
        }
        return Regex("(?<![A-Za-z'])" + Regex.escape(word) + "(?![A-Za-z'])").find(sentence)?.range
    }

    /**
     * The fill-in-the-blank question written with the sentence, or null when it has none.
     * A single entry is a typed blank; four include authored options.
     */
    fun cloze(target: Phrase, language: StudyLanguage, random: Random): ClozeQuestion? {
        val words = target.cloze(language)
        if (words.size != 1 && words.size != OPTION_COUNT) return null
        val sentence = target.text(language)
        val range = blankRange(sentence, words.first()) ?: return null
        val masked = sentence.substring(0, range.first) + "____" + sentence.substring(range.last + 1)
        return ClozeQuestion(masked, words.first(), words.shuffled(random))
    }

    private val pinyinSyllables = Regex("[\\p{L}\\p{M}:]+[0-5]?")

    /** Mask the reading of the very same characters as the cloze, preserving punctuation outside the blank. */
    internal fun maskedClozeReading(sentence: String, blank: ClozeQuestion, reading: String): String? {
        val start = blank.maskedSentence.indexOf("____")
        if (start < 0 || blank.maskedSentence.replaceFirst("____", blank.answer) != sentence) return null
        val firstSyllable = sentence.take(start).count(::isHan)
        val missingSyllables = blank.answer.count(::isHan)
        val syllables = pinyinSyllables.findAll(reading).toList()
        if (missingSyllables == 0 || syllables.size != sentence.count(::isHan)) return null
        val first = syllables[firstSyllable].range.first
        val last = syllables[firstSyllable + missingSyllables - 1].range.last
        return reading.replaceRange(first..last, "____")
    }

    /** Multi-character words of a vocabulary grouped by first character, longest first; build once, cut many sentences. */
    internal class HanIndex(vocabulary: Collection<String>) {
        val wordsByInitial: Map<Char, List<String>> = vocabulary.asSequence()
            .filter { it.length > 1 && it.all(::isHan) }
            .sortedByDescending { it.length }
            .groupBy { it.first() }
    }

    /** Uses known words as units before falling back to a single Han character. Ranges preserve the original punctuation. */
    internal fun hanChunks(sentence: String, vocabulary: Set<String>): List<HanChunk> = hanChunks(sentence, HanIndex(vocabulary))

    internal fun hanChunks(sentence: String, index: HanIndex): List<HanChunk> {
        val wordsByInitial = index.wordsByInitial
        return buildList {
            var at = 0
            while (at < sentence.length) {
                val initial = sentence[at]
                if (!isHan(initial)) {
                    at++
                    continue
                }
                val word = wordsByInitial[initial]?.firstOrNull { sentence.startsWith(it, at) } ?: initial.toString()
                val end = at + word.length
                add(HanChunk(word, at until end))
                at = end
            }
        }
    }

    /** Blanks one word taught in the sentence's lesson. Its authored cloze identifies the part worth practising. */
    internal fun lessonCloze(
        target: Phrase,
        language: StudyLanguage,
        lessonWords: List<VocabularyWord>,
        chunks: List<HanChunk>,
        random: Random,
        slotGroups: List<Set<String>> = emptyList()
    ): ClozeQuestion? {
        val sentence = target.text(language)
        val words = lessonWords.associateBy { it.text }
        val authoredRange = target.cloze(language).firstOrNull()?.let { blankRange(sentence, it) }
        val candidates = chunks.filter { it.text in words && sentence.indexOf(it.text) == sentence.lastIndexOf(it.text) }
        val focus = candidates.filter { authoredRange != null && it.range.first in authoredRange && it.range.last in authoredRange }
        val blank = focus.ifEmpty { candidates }.maxByOrNull { it.text.length } ?: return null
        val answer = words.getValue(blank.text)
        val answerGlosses = glosses(answer.meaning).toSet()
        val wrong = lessonWords.asSequence()
            .filter { word ->
                word.text.isNotBlank() && word.text !in sentence && answer.text !in word.text &&
                    word.text !in answer.text && glosses(word.meaning).none { it in answerGlosses } &&
                    !sameSlot(answer.text, word.text, slotGroups)
            }
            .map { it.text }
            .distinct()
            .toList()
            .shuffled(random)
            .sortedBy { kotlin.math.abs(it.length - answer.text.length) }
            .take(OPTION_COUNT - 1)
        if (wrong.size != OPTION_COUNT - 1) return null
        return ClozeQuestion(sentence.replaceRange(blank.range, "____"), answer.text, (wrong + answer.text).shuffled(random))
    }

    /**
     * Whether two words fill the same slot of a sentence ([slotGroups], from the vocabulary data): swapping one for the other still
     * gives a correct sentence, so offering both as choices would give a blank two right answers when the meaning is hidden.
     */
    internal fun sameSlot(a: String, b: String, slotGroups: List<Set<String>>): Boolean = slotGroups.any { a in it && b in it }

    private fun glosses(meaning: String): Sequence<String> =
        meaning.splitToSequence(',', ';', '/').map { it.trim().lowercase() }

    /** The words of [text] as tiles show them: Han characters, or words with their capitals and without punctuation. */
    fun tileUnits(text: String): List<String> =
        if (hasHan(text)) {
            units(text)
        } else {
            text.split(' ').map { word -> word.trim { !it.isLetterOrDigit() && it != '\'' } }.filter { it.isNotEmpty() }
        }

    /**
     * Tiles to build the sentence from, or null when it is too short or too long for it. The first unit is given,
     * so a sentence that could be turned around still has one answer. Arrangements without lesson chunks can
     * add extra tiles from the sentence's authored options.
     */
    fun arrange(
        target: Phrase,
        language: StudyLanguage,
        random: Random,
        chunks: List<String> = emptyList(),
        wholeSentence: Boolean = false
    ): ArrangeQuestion? {
        val sentence = target.text(language)
        val all = chunks.ifEmpty { tileUnits(sentence) }
        val max = if (hasHan(sentence)) MAX_ARRANGE_HAN else MAX_ARRANGE_WORDS
        val minimum = if (wholeSentence) 2 else 3
        if (all.size !in minimum..max) return null
        val extras = if (wholeSentence || chunks.isNotEmpty()) emptyList() else (target.cloze(language).drop(1) + target.distractors(language))
            .flatMap { tileUnits(it) }
            .distinct()
            .filter { it !in all }
            .shuffled(random)
            .take(MAX_EXTRA_TILES)
        val rest = if (wholeSentence) all else all.drop(1)
        if (rest.distinct().size == 1 && extras.isEmpty()) return null
        val shuffled = (rest + extras).shuffled(random)
        val tiles = if (shuffled == rest) {
            val different = shuffled.indexOfFirst { it != shuffled.first() }
            shuffled.toMutableList().apply {
                this[0] = shuffled[different]
                this[different] = shuffled.first()
            }
        } else shuffled
        return ArrangeQuestion(all.first().takeUnless { wholeSentence }, tiles, rest)
    }

    fun matchesHan(input: String, expected: String): Boolean {
        fun written(text: String) = Normalizer.normalize(text, Normalizer.Form.NFC)
            .filterNot { it.isWhitespace() || Character.getType(it) in punctuationTypes }
        return written(input) == written(expected)
    }

    private val punctuationTypes = setOf(
        Character.CONNECTOR_PUNCTUATION.toInt(), Character.DASH_PUNCTUATION.toInt(),
        Character.START_PUNCTUATION.toInt(), Character.END_PUNCTUATION.toInt(),
        Character.INITIAL_QUOTE_PUNCTUATION.toInt(), Character.FINAL_QUOTE_PUNCTUATION.toInt(),
        Character.OTHER_PUNCTUATION.toInt()
    )

    /** Whether the learner can be asked to type the reading of [target]. */
    fun canTypeReading(target: Phrase, language: StudyLanguage): Boolean =
        !target.reading(language).isNullOrBlank() && units(target.text(language)).size <= MAX_TYPED_HAN

    fun canTypeHan(text: String): Boolean = hasHan(text) && units(text).size <= 12

    private fun key(units: List<String>) = units.joinToString("\u0001")

    private fun isHan(char: Char) = Character.UnicodeScript.of(char.code) == Character.UnicodeScript.HAN
    private fun hasHan(text: String) = text.any(::isHan)
}
