package com.oryvii.unscroll.ui.block

/**
 * Constants for Block feature
 * All magic numbers and configuration values are stored here
 */
object BlockConstants {
    // Auto-close timing
    const val AUTO_CLOSE_DELAY_MS = 30_000L // Auto-close block screen after 30 seconds

    // UI Dimensions (in dp)
    const val ICON_SIZE = 40
    const val HEADER_BADGE_SIZE = 30
    const val HEADER_ICON_SIZE = 16
    const val EMPTY_BADGE_SIZE = 80
    const val CONTENT_PADDING_HORIZONTAL = 14
    const val CONTENT_PADDING_VERTICAL = 8
    const val CONTENT_MAX_WIDTH = 560
    const val VERTICAL_SPACING_SMALL = 6
    const val VERTICAL_SPACING_LARGE = 20
    const val BUTTON_MIN_HEIGHT = 42
    const val RESULT_BUTTON_MIN_HEIGHT = 32
    const val RESULT_BUTTON_VERTICAL_PADDING = 3
    const val CARD_CORNER_RADIUS = 20

    // Question text: one size for every sentence and option the learner reads (the theme has no 18 sp step).
    const val QUESTION_TEXT_SP = 18
    const val QUESTION_LINE_HEIGHT_SP = 26
    const val CARD_SURFACE_ALPHA = 0.35f
    const val CARD_INNER_ALPHA = 0.22f
}
