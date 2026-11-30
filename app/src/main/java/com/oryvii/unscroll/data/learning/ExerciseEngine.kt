package com.oryvii.unscroll.data.learning

import kotlin.random.Random

/**
 * The tap-only rungs, chosen by review stage (docs/LEARNING_CONTENT.md section 11; the block screen asks [CHOOSE]
 * questions, the other rungs are not used yet). [capSeconds] is the most study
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
    /** Pick the right sentence in the study language from four choices (stages 0–1). */
    CHOOSE,
    /** Fill the missing grammar/key word in the sentence (stages 2, 4+). */
    CLOZE,
    /** Listen to the spoken sentence and pick its meaning (stage 3). */
    LISTEN
}

/** A fill-in-the-blank question built automatically from a sentence and its near-miss distractors. */
data class ClozeQuestion(
    val maskedSentence: String,
    val answer: String,
    val options: List<String>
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
     * From this review stage on (the sentence was remembered once and has come back) the reading (pinyin) under the
     * options is hidden, so the learner starts to know the characters themselves. A miss sends the stage back to 0,
     * which brings the reading back.
     */
    const val READING_HIDDEN_FROM_STAGE = 1

    fun readingVisible(reviewStage: Int): Boolean = reviewStage < READING_HIDDEN_FROM_STAGE

    /** Seconds the learner has to try to say the sentence before the choices can be shown (retrieval before recognition). */
    const val RECALL_SECONDS = 1

    fun modeFor(reviewStage: Int): ExerciseMode = when {
        reviewStage <= 1 -> ExerciseMode.CHOOSE
        reviewStage == 3 -> ExerciseMode.LISTEN
        else -> ExerciseMode.CLOZE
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
     * Four meaning options for [ExerciseMode.LISTEN]: the target meaning plus three other meanings from the same
     * scene first, then the rest of [pool].
     */
    fun meaningOptions(target: Phrase, pool: List<Phrase>, random: Random): List<String> {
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

    /**
     * Builds a fill-in-the-blank ([ClozeQuestion]) by diffing [target] against its own near-miss distractors to
     * isolate a single key grammar/vocabulary span, then topping up to 4 options from same-scene pool diffs.
     */
    fun cloze(target: Phrase, pool: List<Phrase>, language: StudyLanguage, random: Random): ClozeQuestion? {
        val sentence = target.text(language)
        val isHan = hasHan(sentence)
        val diffs = target.distractors(language).mapNotNull { diffSpan(sentence, it, isHan) }
        if (diffs.isEmpty()) return fallbackCloze(target, pool, language, random)
        val bestGroup = diffs.groupBy { Triple(it.start, it.end, it.answer) }
            .maxByOrNull { (_, list) -> list.map { it.distractor }.distinct().size }
            ?: return null
        val (start, end, answer) = bestGroup.key
        val options = LinkedHashMap<String, String>()
        options[answer.lowercase()] = answer
        bestGroup.value.forEach { d ->
            if (options.size < OPTION_COUNT) options.putIfAbsent(d.distractor.lowercase(), d.distractor)
        }
        if (options.size < OPTION_COUNT) {
            val answerLen = if (isHan) answer.length else answer.split(' ').size
            val others = pool.filter { it.id != target.id && it.supports(language) }
            val ordered = others.filter { it.category.id == target.category.id }.shuffled(random) +
                others.filter { it.category.id != target.category.id }.shuffled(random)
            for (phrase in ordered) {
                if (options.size >= OPTION_COUNT) break
                val text = phrase.text(language)
                for (d in phrase.distractors(language)) {
                    if (options.size >= OPTION_COUNT) break
                    val span = diffSpan(text, d, isHan) ?: continue
                    val cand = span.answer
                    val candLen = if (isHan) cand.length else cand.split(' ').size
                    if (candLen == answerLen && cand.isNotBlank()) {
                        options.putIfAbsent(cand.lowercase(), cand)
                    }
                }
            }
        }
        if (options.size < OPTION_COUNT) return fallbackCloze(target, pool, language, random)
        val masked = sentence.substring(0, start) + "____" + sentence.substring(end)
        return ClozeQuestion(masked, answer, options.values.toList().shuffled(random))
    }

    /**
     * A compact curriculum does not need three hand-written wrong sentences for every item. When none are supplied,
     * hide one real character/word and draw the other choices from the same lesson first. This keeps later reviews
     * productive while every option remains vocabulary the learner has already met.
     */
    private fun fallbackCloze(
        target: Phrase,
        pool: List<Phrase>,
        language: StudyLanguage,
        random: Random
    ): ClozeQuestion? {
        val sentence = target.text(language)
        val sameLesson = pool.filter { it.id != target.id && it.category.id == target.category.id && it.supports(language) }
        val otherLessons = pool.filter { it.id != target.id && it.category.id != target.category.id && it.supports(language) }
        val sources = (sameLesson.shuffled(random) + otherLessons.shuffled(random)).map { it.text(language) }

        if (hasHan(sentence)) {
            val positions = sentence.indices.filter { Character.UnicodeScript.of(sentence[it].code) == Character.UnicodeScript.HAN }
            if (positions.isEmpty()) return null
            val at = positions[positions.size / 2]
            val answer = sentence[at].toString()
            val options = LinkedHashMap<String, String>()
            options[answer] = answer
            sources.asSequence().flatMap { units(it).asSequence() }.forEach { candidate ->
                if (options.size < OPTION_COUNT && candidate != answer) options.putIfAbsent(candidate, candidate)
            }
            if (options.size < OPTION_COUNT) return null
            return ClozeQuestion(
                sentence.substring(0, at) + "____" + sentence.substring(at + 1),
                answer,
                options.values.toList().shuffled(random)
            )
        }

        val words = Regex("[A-Za-z']+").findAll(sentence).toList()
        if (words.isEmpty()) return null
        val chosen = words.asReversed().firstOrNull { it.value.length > 2 } ?: words[words.size / 2]
        val answer = chosen.value
        val options = LinkedHashMap<String, String>()
        options[answer.lowercase()] = answer
        sources.asSequence().flatMap { text -> Regex("[A-Za-z']+").findAll(text).map { it.value } }.forEach { candidate ->
            if (options.size < OPTION_COUNT && !candidate.equals(answer, ignoreCase = true)) {
                options.putIfAbsent(candidate.lowercase(), candidate)
            }
        }
        if (options.size < OPTION_COUNT) return null
        return ClozeQuestion(
            sentence.substring(0, chosen.range.first) + "____" + sentence.substring(chosen.range.last + 1),
            answer,
            options.values.toList().shuffled(random)
        )
    }

    private data class DiffSpan(val start: Int, val end: Int, val answer: String, val distractor: String)

    private fun diffSpan(target: String, distractor: String, isHan: Boolean): DiffSpan? {
        if (target == distractor) return null
        return if (isHan) {
            var p = 0
            while (p < target.length && p < distractor.length && target[p] == distractor[p]) p++
            var s = 0
            while (s < target.length - p && s < distractor.length - p &&
                target[target.length - 1 - s] == distractor[distractor.length - 1 - s]
            ) s++
            val tEnd = target.length - s
            val dEnd = distractor.length - s
            val tMid = target.substring(p, tEnd)
            val dMid = distractor.substring(p, dEnd)
            if (tMid.length in 1..4 && dMid.length in 1..4 && tMid != dMid &&
                tMid.all { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN } &&
                dMid.all { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN }
            ) {
                DiffSpan(p, tEnd, tMid, dMid)
            } else null
        } else {
            val tw = target.split(' ')
            val dw = distractor.split(' ')
            var p = 0
            while (p < tw.size && p < dw.size && tw[p] == dw[p]) p++
            var s = 0
            while (s < tw.size - p && s < dw.size - p && tw[tw.size - 1 - s] == dw[dw.size - 1 - s]) s++
            val tCount = tw.size - s - p
            val dCount = dw.size - s - p
            if (tCount !in 1..2 || dCount !in 1..2) return null
            val rawT = tw.subList(p, tw.size - s).joinToString(" ")
            val rawD = dw.subList(p, dw.size - s).joinToString(" ")
            val cleanT = rawT.trimEnd { !it.isLetterOrDigit() && it != '\'' }
            val cleanD = rawD.trimEnd { !it.isLetterOrDigit() && it != '\'' }
            if (cleanT.isBlank() || cleanD.isBlank() || cleanT.equals(cleanD, ignoreCase = true)) return null
            val charStart = if (p == 0) 0 else tw.take(p).sumOf { it.length + 1 }
            val charEnd = charStart + cleanT.length
            if (charEnd > target.length) return null
            DiffSpan(charStart, charEnd, cleanT, cleanD)
        }
    }

    private fun key(units: List<String>) = units.joinToString("\u0001")

    private fun hasHan(text: String) = text.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN }
}
