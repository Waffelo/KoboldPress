package net.waffelo.koboldpress.ui.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** Colours for one feature tile: the tile itself and the shaped badge that holds its icon. */
@Immutable
data class FeatureColors(
    val container: Color,
    val content: Color,
    val badge: Color,
    val onBadge: Color,
)
