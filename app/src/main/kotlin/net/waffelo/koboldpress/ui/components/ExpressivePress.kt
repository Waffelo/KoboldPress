package net.waffelo.koboldpress.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue

/**
 * 0 when idle, springing to 1 while [interactionSource] is pressed, using the theme's expressive
 * fast spatial spring (it overshoots a little, which gives presses their squishy feel).
 * Read the returned state only in layout/draw lambdas to keep presses recomposition-free.
 */
@Composable
fun rememberPressProgress(interactionSource: InteractionSource): State<Float> {
    val pressed by interactionSource.collectIsPressedAsState()
    return animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "pressProgress",
    )
}
