package com.oryvii.unscroll.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * Shared motion tokens so every screen transition, section expansion and press feedback
 * moves with the same calm, unhurried rhythm.
 */
object Motion {
    const val DURATION_STANDARD = 350
    const val DURATION_FAST = 150

    /** How far the screen underneath moves while another slides over it (parallax), as a fraction of width. */
    const val UNDERLAY_SHIFT_FRACTION = 4

    val EasingStandard = EaseInOutCubic

    val slideSpec: FiniteAnimationSpec<IntOffset> = tween(DURATION_STANDARD, easing = EasingStandard)
    val floatSpec: FiniteAnimationSpec<Float> = tween(DURATION_STANDARD, easing = EasingStandard)
    val fastFloatSpec: FiniteAnimationSpec<Float> = tween(DURATION_FAST, easing = EasingStandard)
    val sizeSpec: FiniteAnimationSpec<IntSize> = tween(DURATION_STANDARD, easing = EasingStandard)
    val fastColorSpec: FiniteAnimationSpec<Color> = tween(DURATION_FAST, easing = EasingStandard)
    val fastDpSpec: FiniteAnimationSpec<Dp> = tween(DURATION_FAST, easing = EasingStandard)

    val fadeInStandard: EnterTransition = fadeIn(tween(DURATION_STANDARD, easing = EasingStandard))
    val expandEnter: EnterTransition =
        expandVertically(sizeSpec) + fadeInStandard
    val collapseExit: ExitTransition =
        shrinkVertically(sizeSpec) + fadeOut(tween(DURATION_STANDARD, easing = EasingStandard))
}
