package com.oryvii.unscroll.data.learning

import kotlin.random.Random

/**
 * Chọn câu tiếp theo trong một ngôn ngữ: lọc câu vừa xem → ưu tiên câu tới hạn ôn → câu mới theo
 * tỷ lệ [ContentPool] và độ phổ biến → nếu đã đủ chỉ tiêu trong ngày thì ôn thêm câu đã gặp.
 *
 * Mỗi ngày nhắm tới [DAILY_NEW] câu mới và [DAILY_REVIEW] câu ôn, xen kẽ nhau.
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
        dayStart: Long
    ): Phrase {
        require(phrases.isNotEmpty())
        val ids = phrases.mapTo(HashSet()) { it.id }
        val rows = progress.filterKeys { it in ids }

        val rested = phrases.filter { phrase ->
            rows[phrase.id]?.let { now - it.lastSeenAt >= REPEAT_COOLDOWN_MS } ?: true
        }
        val candidates = rested.ifEmpty { phrases }

        val newToday = rows.values.count { it.firstSeenAt >= dayStart }
        val reviewsToday = rows.values.count { it.firstSeenAt < dayStart && it.lastSeenAt >= dayStart }

        val due = candidates.filter { phrase -> rows[phrase.id]?.let { it.nextReviewAt <= now } == true }
        val unseen = candidates.filter { it.id !in rows }
        val newQuotaLeft = unseen.isNotEmpty() && newToday < DAILY_NEW

        val reviewTurn = due.isNotEmpty() &&
            (!newQuotaLeft || (reviewsToday < DAILY_REVIEW && reviewsToday <= newToday))

        return when {
            // Sentences that are shown but never rated stay due, so the due set only grows: draw among the ones
            // that have waited longest, or a sentence could wait for months behind a random draw.
            reviewTurn -> weighted(due.sortedBy { rows.getValue(it.id).lastSeenAt }.take(REVIEW_WINDOW)) {
                reviewWeight(it, rows.getValue(it.id))
            }
            newQuotaLeft -> pickNew(unseen)
            // Hết chỉ tiêu câu mới: ôn thêm câu đã gặp. Câu còn trong thời gian chờ vẫn được lặp lại trước
            // khi thêm câu mới; chỉ dùng câu mới khi chưa gặp câu nào.
            else -> weighted(
                candidates.filter { it.id in rows }
                    .ifEmpty { coolingDown(phrases, rows) }
                    .ifEmpty { candidates }
            ) { phrase ->
                val stage = rows[phrase.id]?.reviewStage ?: 0
                // Câu đã thuộc giảm dần tần suất
                phrase.frequency.toDouble() / (1 + stage)
            }
        }
    }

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
        const val DAILY_NEW = 5
        /** A review turn draws among this many of the longest-waiting due sentences. */
        const val REVIEW_WINDOW = 10
        const val DAILY_REVIEW = 5
        // Không lặp lại một câu trong khoảng này, trừ khi không còn câu nào khác
        const val REPEAT_COOLDOWN_MS = 2 * 60 * 60 * 1000L
    }
}
