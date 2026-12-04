package com.oryvii.unscroll.data.learning

import kotlin.random.Random

/**
 * Chọn câu tiếp theo trong một ngôn ngữ: lọc câu vừa xem → ưu tiên câu tới hạn ôn → câu mới theo
 * tỷ lệ [ContentPool] và độ phổ biến → nếu đã đủ chỉ tiêu trong ngày thì ôn thêm câu đã gặp.
 *
 * Mỗi ngày nhắm tới [DAILY_NEW] câu mới (đổi được trong cài đặt) và bằng đó câu ôn, xen kẽ nhau.
 */
class PhraseSelector(
    /** Selection weight of every pool, by pool id (from the manifest). */
    private val poolWeights: Map<String, Int>,
    private val random: Random = Random.Default
) {

    /**
     * [progress] có thể chứa hàng của câu đã bị xóa khỏi nội dung; những hàng đó bị bỏ qua để không
     * làm lệch chỉ tiêu trong ngày.
     */
    fun pick(
        phrases: List<Phrase>,
        progress: Map<String, PhraseProgress>,
        now: Long,
        dayStart: Long,
        /** The levels of this language's track, simplest first: new sentences come from the first level not yet seen in full. */
        levelOrder: List<Level> = emptyList(),
        /** The group of the week: new sentences are drawn from it while it still has unseen ones. */
        focusCategoryId: String? = null,
        /** How long or hard a sentence is for this language; given, new sentences come from the easiest ones first. */
        complexityOf: ((Phrase) -> Int)? = null,
        /** The level of a sentence in the language being studied. */
        levelOf: (Phrase) -> Level = { it.level },
        /** New sentences wanted today in this language; the reviews wanted are as many. */
        dailyNew: Int = DAILY_NEW,
        /** The language's first lessons (category ids), interleaved across lessons so each day mixes multiple grammar types. */
        lessonOrder: List<String> = emptyList(),
        /** The grammar formula of a sentence in the language being studied, used to avoid repeating the same pattern in one day. */
        grammarOf: ((Phrase) -> String)? = null,
        /** New phrases come in the order they are written (a word list), not by the weighted draw. */
        inOrder: Boolean = false,
        /** Any lesson can supply reviews. First views come from this lesson. */
        activeLesson: Int? = null,
        /** Includes cards whose turn today has already moved them out of the eligible set. */
        trackHistory: List<Phrase> = phrases
    ): Phrase {
        require(phrases.isNotEmpty())

        val rested = phrases.filter { phrase ->
            progress[phrase.id]?.let { now - it.lastSeenAt >= REPEAT_COOLDOWN_MS } ?: true
        }
        val candidates = rested.ifEmpty { phrases }
        fun inActiveLesson(phrase: Phrase) = activeLesson == null || phrase.category.lesson == activeLesson

        // These counts balance new cards and reviews within the selected track.
        val newToday = trackHistory.count { phrase ->
            phrase.introducesStudyItem && progress[phrase.id]?.let { it.firstSeenAt >= dayStart } == true
        }
        // Only count a review toward today's quota once the learner actually answered it (which moves nextReviewAt into the future).
        val reviewsToday = trackHistory.count { phrase ->
            progress[phrase.id]?.let { it.firstSeenAt < dayStart && it.lastSeenAt >= dayStart && it.nextReviewAt > now } == true
        }

        val due = candidates.filter { phrase -> progress[phrase.id]?.let { it.nextReviewAt <= now } == true }
        val eligibleNew = candidates.filter {
            inActiveLesson(it) && it.id !in progress && (newToday < dailyNew || !it.introducesStudyItem)
        }
        val unseen = eligibleNew.filterNot { it.category.advanced }.ifEmpty { eligibleNew }
        val newQuotaLeft = unseen.isNotEmpty()

        val reviewTurn = due.isNotEmpty() &&
            (!newQuotaLeft || (reviewsToday < dailyNew && reviewsToday <= newToday))

        return when {
            // Sentences that are shown but never rated stay due, so the due set only grows: draw among the ones
            // that have waited longest, or a sentence could wait for months behind a random draw.
            reviewTurn -> weighted(due.sortedBy { progress.getValue(it.id).lastSeenAt }.take(REVIEW_WINDOW)) {
                reviewWeight(it, progress.getValue(it.id))
            }
            newQuotaLeft && inOrder -> unseen.first()
            newQuotaLeft -> {
                val lesson = if (lessonOrder.isEmpty()) null else {
                    val seenByLesson = phrases.asSequence().filter { it.id in progress }
                        .groupingBy { it.category.id }.eachCount()
                    nextLessonSentence(unseen, lessonOrder, seenByLesson)
                }
                lesson ?: nextDialogueSentence(unseen, focusCategoryId) ?: run {
                    val seenTodayGrammars = if (grammarOf == null) emptySet() else {
                        phrases.asSequence().filter { progress[it.id]?.let { row -> row.lastSeenAt >= dayStart } == true }
                            .mapTo(HashSet(), grammarOf)
                    }
                    pickNew(
                        diverseGrammar(
                            easiest(focused(simplestFirst(unseen, levelOrder, levelOf), focusCategoryId), complexityOf),
                            seenTodayGrammars,
                            grammarOf
                        )
                    )
                }
            }
            // Extra practice uses already-seen cards, even while they are cooling down.
            else -> weighted(
                candidates.filter { inActiveLesson(it) && it.id in progress }
                    .ifEmpty { coolingDown(phrases.filter(::inActiveLesson), progress) }
                    .ifEmpty { candidates.filter { it.id in progress } }
                    .ifEmpty { coolingDown(phrases, progress) }
            ) { phrase ->
                val stage = progress[phrase.id]?.reviewStage ?: 0
                // Câu đã thuộc giảm dần tần suất
                phrase.frequency.toDouble() / (1 + stage)
            }
        }
    }

    /**
     * The next unseen sentence across [lessonOrder]: the first lesson (course file) that still has an unseen sentence, and in it
     * the group with the fewest seen sentences so far (ties by [lessonOrder]), so a day mixes the grammar types of one lesson.
     */
    internal fun nextLessonSentence(
        unseen: List<Phrase>,
        lessonOrder: List<String>,
        seenByLesson: Map<String, Int> = emptyMap()
    ): Phrase? {
        val available = lessonOrder.filter { id -> unseen.any { it.category.id == id } }
        if (available.isEmpty()) return null
        // Lesson by lesson: only the first lesson that still has an unseen sentence gives one; its groups take turns.
        fun lessonNumber(id: String) = unseen.first { it.category.id == id }.category.lesson ?: Int.MAX_VALUE
        val current = available.minOf(::lessonNumber)
        val lesson = available.filter { lessonNumber(it) == current }.minBy { seenByLesson[it] ?: 0 }
        return unseen.first { it.category.id == lesson }
    }

    /**
     * When a weekly conversation scene ([focusCategoryId]) is active, advances through its unseen sentences in
     * dialogue order (turn 1 -> 2 -> 3...) instead of shuffling randomly, so each day's new sentences form
     * a coherent grammar-based conversation.
     */
    internal fun nextDialogueSentence(unseen: List<Phrase>, focusCategoryId: String?): Phrase? {
        if (focusCategoryId == null) return null
        return unseen.firstOrNull { it.category.id == focusCategoryId }
    }

    /** Prefers sentences whose grammar pattern has not been studied yet today; falls back to all [candidates] if none remain. */
    internal fun diverseGrammar(
        candidates: List<Phrase>,
        seenTodayGrammars: Set<String>,
        grammarOf: ((Phrase) -> String)?
    ): List<Phrase> {
        if (grammarOf == null || seenTodayGrammars.isEmpty()) return candidates
        return candidates.filter { grammarOf(it) !in seenTodayGrammars }.ifEmpty { candidates }
    }

    /** The unseen sentences of the first level in [levelOrder] that has any; all of them when no order is given. */
    internal fun simplestFirst(unseen: List<Phrase>, levelOrder: List<Level>, levelOf: (Phrase) -> Level = { it.level }): List<Phrase> {
        val level = levelOrder.firstOrNull { l -> unseen.any { levelOf(it) == l } } ?: return unseen
        return unseen.filter { levelOf(it) == level }
    }

    /**
     * The easiest third of [candidates] by [complexityOf] (at least one sentence), so a beginner's track climbs from
     * the simplest sentences to the hardest as the easy ones are used up; all of them when no measure is given.
     */
    internal fun easiest(candidates: List<Phrase>, complexityOf: ((Phrase) -> Int)?): List<Phrase> {
        if (complexityOf == null || candidates.size < 2) return candidates
        return candidates.sortedBy(complexityOf).take((candidates.size + 2) / 3)
    }

    /** The sentences of the group of the week when it has any, else all of them. */
    internal fun focused(unseen: List<Phrase>, focusCategoryId: String?): List<Phrase> =
        unseen.filter { it.category.id == focusCategoryId }.ifEmpty { unseen }

    /** Seen sentences still in their cooldown, without the one shown last (unless it is the only one). */
    private fun coolingDown(phrases: List<Phrase>, rows: Map<String, PhraseProgress>): List<Phrase> {
        val seen = phrases.filter { it.id in rows }
        if (seen.size < 2) return seen
        val latest = seen.maxBy { rows.getValue(it.id).lastSeenAt }
        return seen.filter { it !== latest }
    }

    /** Chọn nhóm theo tỷ lệ phân phối (chỉ trong các nhóm còn câu mới), rồi chọn câu theo độ phổ biến. */
    internal fun pickNew(unseen: List<Phrase>): Phrase {
        val byPool = unseen.groupBy { it.poolId }
        val pool = weighted(byPool.keys.toList()) { poolWeights.getValue(it).toDouble() }
        return weighted(byPool.getValue(pool)) { (it.frequency * it.frequency).toDouble() }
    }

    private fun reviewWeight(phrase: Phrase, progress: PhraseProgress): Double {
        val stageBoost = (ReviewSchedule.MASTERED_STAGE + 1 - progress.reviewStage).coerceAtLeast(1)
        val favoriteBoost = if (progress.favorite) 2 else 1
        return (phrase.frequency * stageBoost * favoriteBoost).toDouble()
    }

    private fun <T> weighted(options: List<T>, weight: (T) -> Double): T {
        val weights = options.map { weight(it).coerceAtLeast(0.0) }
        var roll = random.nextDouble() * weights.sum()
        options.forEachIndexed { index, option ->
            roll -= weights[index]
            if (roll < 0) return option
        }
        return options.last()
    }

    companion object {
        const val DAILY_NEW = LearningSettings.DEFAULT_DAILY_NEW
        /** A review turn draws among this many of the longest-waiting due sentences. */
        const val REVIEW_WINDOW = 10
        // Không lặp lại một câu trong khoảng này, trừ khi không còn câu nào khác
        const val REPEAT_COOLDOWN_MS = 2 * 60 * 60 * 1000L
    }
}
