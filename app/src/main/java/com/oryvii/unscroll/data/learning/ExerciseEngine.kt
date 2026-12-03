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
    /** See the characters and type their reading with tones. */
    PINYIN,
    /** Produce the traditional characters from the meaning. */
    HAN,
    /** Produce the missing traditional characters from the meaning and the rest of the sentence. */
    HAN_CLOZE,
    /** Listen to the spoken sentence and pick its meaning. */
    LISTEN;

    val usesTextInput: Boolean get() = this == PINYIN || this == HAN || this == HAN_CLOZE
}

/** A fill-in-the-blank question written with the sentence. */
data class ClozeQuestion(
    val maskedSentence: String,
    val answer: String,
    val options: List<String>
)

/** The tiles of an [ExerciseMode.ARRANGE] question: [start] is given, [tiles] are the rest plus a few that do not belong. */
data class ArrangeQuestion(
    val start: String,
    val tiles: List<String>,
    val answer: List<String>
)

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

    fun readingVisible(reviewStage: Int): Boolean = reviewStage < READING_HIDDEN_FROM_STAGE

    /** Seconds the learner has to try to say the sentence before the choices can be shown (retrieval before recognition). */
    const val RECALL_SECONDS = 1

    /** The longest Han sentence whose reading is typed in full. */
    const val MAX_TYPED_HAN = 8
    private const val MAX_ARRANGE_WORDS = 10
    private const val MAX_EXTRA_TILES = 2

    /**
     * Production follows a successful spaced confirmation of this item. Once confirmed, the item alternates
     * through the available formats. Recognition is always available as a fallback.
     */
    fun modesFor(reviewStage: Int, seenCount: Int, chinese: Boolean): List<ExerciseMode> {
        if (reviewStage < ReviewSchedule.CONFIRMED_STAGE) return listOf(ExerciseMode.CHOOSE)
        val ladder = when {
            chinese && reviewStage == ReviewSchedule.CONFIRMED_STAGE ->
                listOf(ExerciseMode.HAN_CLOZE, ExerciseMode.HAN, ExerciseMode.ARRANGE, ExerciseMode.PINYIN, ExerciseMode.LISTEN)
            chinese ->
                listOf(ExerciseMode.HAN, ExerciseMode.PINYIN, ExerciseMode.MEANING, ExerciseMode.LISTEN, ExerciseMode.HAN_CLOZE, ExerciseMode.ARRANGE)
            else -> listOf(ExerciseMode.ARRANGE, ExerciseMode.CLOZE, ExerciseMode.MEANING, ExerciseMode.LISTEN)
        }
        val first = Math.floorMod(seenCount, ladder.size)
        return ladder.drop(first) + ladder.take(first) + ExerciseMode.CHOOSE
    }

    /**
     * The question forms of a word card, best first; the last one is always [ExerciseMode.CHOOSE]. A new word is picked from
     * four words by its meaning; once remembered, it also comes the other way round (read the word, pick the meaning). A
     * [CategoryKind.TYPING] card always asks for the reading.
     */
    fun wordModesFor(kind: CategoryKind, reviewStage: Int, seenCount: Int): List<ExerciseMode> = when {
        kind == CategoryKind.TYPING -> listOf(ExerciseMode.PINYIN, ExerciseMode.CHOOSE)
        reviewStage <= 0 -> listOf(ExerciseMode.CHOOSE)
        reviewStage >= ReviewSchedule.CONFIRMED_STAGE && seenCount % 2 == 0 ->
            listOf(ExerciseMode.HAN, ExerciseMode.MEANING, ExerciseMode.CHOOSE)
        seenCount % 2 == 0 -> listOf(ExerciseMode.MEANING, ExerciseMode.CHOOSE)
        else -> listOf(ExerciseMode.CHOOSE)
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

    /** The words of [text] as tiles show them: Han characters, or words with their capitals and without punctuation. */
    fun tileUnits(text: String): List<String> =
        if (hasHan(text)) {
            units(text)
        } else {
            text.split(' ').map { word -> word.trim { !it.isLetterOrDigit() && it != '\'' } }.filter { it.isNotEmpty() }
        }

    /**
     * Tiles to build the sentence from, or null when it is too short or too long for it. The first unit is given,
     * so a sentence that could be turned around still has one answer. Extra tiles come from the wrong chunks and
     * wrong sentences written with it.
     */
    fun arrange(target: Phrase, language: StudyLanguage, random: Random): ArrangeQuestion? {
        val sentence = target.text(language)
        val all = tileUnits(sentence)
        val max = if (hasHan(sentence)) MAX_ARRANGE_HAN else MAX_ARRANGE_WORDS
        if (all.size !in 3..max) return null
        val extras = (target.cloze(language).drop(1) + target.distractors(language))
            .flatMap { tileUnits(it) }
            .distinct()
            .filter { it !in all }
            .shuffled(random)
            .take(MAX_EXTRA_TILES)
        val rest = all.drop(1)
        return ArrangeQuestion(all.first(), (rest + extras).shuffled(random), rest)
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

    private fun hasHan(text: String) = text.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN }
}
