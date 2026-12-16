package com.nova.downloader.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Material 3 "expressive" shape scale: soft, rounded corners everywhere.
 * The kit's default card sits at [NovaCardShape] (20dp); the M3 large and
 * extraLarge slots carry hero sheets and 24/28dp containers. Feature code
 * should use these values (8/12/16/20/24/28) instead of ad-hoc radii.
 */
val NovaCardShape = RoundedCornerShape(20.dp)

val NovaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)
