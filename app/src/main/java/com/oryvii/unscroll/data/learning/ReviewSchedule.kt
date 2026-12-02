package com.oryvii.unscroll.data.learning

/** A first success is confirmed on a later review, then the gaps grow to 3, 7, 14, 30 and 60 days. */
object ReviewSchedule {
    val INTERVAL_DAYS = listOf(1, 3, 7, 14, 30)
    val MASTERED_STAGE = INTERVAL_DAYS.size
    const val CONFIRMED_STAGE = 2
    private const val MASTERED_INTERVAL_DAYS = 60
    private const val DAY_MS = 24 * 60 * 60 * 1000L

    // "Chưa thuộc" thì quay lại sớm trong ngày thay vì đợi đủ 1 ngày
    const val AGAIN_DELAY_MS = 4 * 60 * 60 * 1000L

    fun intervalMs(stage: Int): Long =
        INTERVAL_DAYS.getOrElse((stage - 1).coerceAtLeast(0)) { MASTERED_INTERVAL_DAYS } * DAY_MS

    fun firstSeen(phraseId: String, language: String, now: Long) = PhraseProgress(
        phraseId = phraseId,
        language = language,
        firstSeenAt = now,
        lastSeenAt = now,
        seenCount = 1,
        reviewStage = 0,
        nextReviewAt = now + intervalMs(0)
    )

    /**
     * Câu được hiển thị mà chưa tự đánh giá (màn hình chặn tự đóng sau vài giây): chỉ ghi nhận lượt xem.
     * Lịch giữ nguyên, nên câu tới hạn vẫn tới hạn và được đề nghị lại (sau thời gian chờ của bộ chọn)
     * cho tới khi người học thật sự đánh giá; lướt qua không được tính là đã ôn.
     */
    fun seenAgain(progress: PhraseProgress, now: Long) = progress.copy(
        lastSeenAt = now,
        seenCount = progress.seenCount + 1
    )

    /** Chưa từng được đánh giá: lịch vẫn là lịch ban đầu do [firstSeen] đặt. */
    private fun isUnrated(progress: PhraseProgress) =
        progress.reviewStage == 0 && progress.nextReviewAt == progress.firstSeenAt + intervalMs(0)

    /**
     * "Got it" chỉ thăng bậc khi câu đã tới hạn hoặc đây là lần đánh giá đầu tiên. Bấm ở một câu chưa tới
     * hạn (ôn thêm hiện sớm) không chứng minh được trí nhớ dài hạn, nếu không thì 1-3-7-14-30 ngày có thể
     * bị bỏ qua trong vài giờ. "Review again" luôn đưa câu về đầu.
     */
    fun rate(progress: PhraseProgress, remembered: Boolean, now: Long): PhraseProgress = when {
        !remembered -> progress.copy(reviewStage = 0, nextReviewAt = now + AGAIN_DELAY_MS)
        progress.nextReviewAt <= now || isUnrated(progress) -> {
            val stage = minOf(progress.reviewStage + 1, MASTERED_STAGE)
            progress.copy(reviewStage = stage, nextReviewAt = now + intervalMs(progress.reviewStage + 1))
        }
        else -> progress
    }

    /** Số ngày tới lần ôn tiếp theo, làm tròn lên, tối thiểu 0. */
    fun daysUntilNextReview(progress: PhraseProgress, now: Long): Int =
        ((progress.nextReviewAt - now + DAY_MS - 1) / DAY_MS).toInt().coerceAtLeast(0)
}
