package net.waffelo.koboldpress.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon

/** How far the badge spins while it morphs, in degrees. */
private const val MORPH_ROTATION_DEGREES = 60f

/**
 * A Material 3 Expressive shape behind [content] that morphs from [shape] to [pressedShape] as
 * [progress] goes from 0 to 1, turning a little on the way. [progress] is read in the draw phase
 * only, so a running press animation never recomposes the badge.
 *
 * Both polygons must be normalised to the unit square, like every `MaterialShapes` entry.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MorphingShapeBadge(
    shape: RoundedPolygon,
    pressedShape: RoundedPolygon,
    color: Color,
    progress: () -> Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val morph = remember(shape, pressedShape) { Morph(shape, pressedShape) }
    Box(
        modifier =
            modifier.drawWithCache {
                val path = Path()
                val scale = Matrix()
                scale.scale(size.width, size.height)
                onDrawBehind {
                    val p = progress()
                    path.rewind()
                    morph.toPath(progress = p, path = path)
                    path.transform(scale)
                    rotate(MORPH_ROTATION_DEGREES * p) {
                        drawPath(path, color)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
