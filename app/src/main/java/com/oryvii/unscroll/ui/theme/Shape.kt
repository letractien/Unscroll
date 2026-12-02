package com.oryvii.unscroll.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

val CornerRadiusExtraSmall = 8.dp
val CornerRadiusSmall = 10.dp
val CornerRadiusMedium = 14.dp
val CornerRadiusLarge = 20.dp
val CornerRadiusExtraLarge = 28.dp

val Shapes = Shapes(
    extraSmall = RoundedCornerShape(CornerRadiusExtraSmall),
    small = RoundedCornerShape(CornerRadiusSmall),
    medium = RoundedCornerShape(CornerRadiusMedium),
    large = RoundedCornerShape(CornerRadiusLarge),
    extraLarge = RoundedCornerShape(CornerRadiusExtraLarge)
)
