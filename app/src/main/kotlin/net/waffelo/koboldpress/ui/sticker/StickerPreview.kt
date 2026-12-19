package net.waffelo.koboldpress.ui.sticker

import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import net.waffelo.koboldpress.document.PageSize
import net.waffelo.koboldpress.document.collage.fitPhoto
import net.waffelo.koboldpress.document.sticker.StickerSheet
import net.waffelo.koboldpress.render.drawSticker
import net.waffelo.koboldpress.ui.collage.bitmap
import kotlin.math.hypot

private const val DASH = 8f
private const val SELECTED_STROKE = 5f
private const val CUT_STROKE = 2f

/**
 * The sheet as it will print, with the cut lines dashed. A tap picks a circle; a drag or pinch moves the photo
 * on the picked one.
 */
@Composable
internal fun StickerPreview(
    state: StickerUiState,
    typeface: Typeface,
    description: String,
    onSelect: (Int) -> Unit,
    onTransform: (dx: Float, dy: Float, zoomBy: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val face by rememberUpdatedState(state.face)
    val circles = StickerSheet.circles(state.offsetX, state.offsetY)
    val cutColor = MaterialTheme.colorScheme.primary
    Box(modifier.background(Color.White).semantics { contentDescription = description }) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(state.selected, state.offsetX, state.offsetY) {
                    detectTapGestures { tap ->
                        val scale = size.width / PageSize.WIDTH_MM.toFloat()
                        circles
                            .indexOfFirst {
                                hypot(
                                    tap.x - it.cx * scale,
                                    tap.y - it.cy * scale,
                                ) <= it.radius * scale
                            }.takeIf { it >= 0 }
                            ?.let(onSelect)
                    }
                }.pointerInput(state.selected) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val photo = face.photo ?: return@detectTransformGestures
                        val scale = size.width / PageSize.WIDTH_MM.toFloat()
                        val side = 2 * (StickerSheet.DIAMETER_MM / 2 + StickerSheet.BLEED_MM) * scale
                        val bitmap = photo.bitmap
                        val fit = fitPhoto(bitmap.width, bitmap.height, side, side, face.quarterTurns, face.zoom)
                        val dx = if (fit.maxX > 0f) pan.x / fit.maxX else 0f
                        val dy = if (fit.maxY > 0f) pan.y / fit.maxY else 0f
                        onTransform(dx, dy, zoom)
                    }
                },
        ) {
            val scale = size.width / PageSize.WIDTH_MM.toFloat()
            drawIntoCanvas {
                drawSticker(
                    it.nativeCanvas,
                    state.sticker,
                    scale,
                    state.offsetX,
                    state.offsetY,
                    typeface,
                ) { p -> p.bitmap }
            }
            circles.forEachIndexed { index, circle ->
                val selected = index == state.selected
                drawCircle(
                    cutColor,
                    circle.radius * scale,
                    Offset(circle.cx * scale, circle.cy * scale),
                    style =
                        Stroke(
                            if (selected) SELECTED_STROKE else CUT_STROKE,
                            pathEffect = if (selected) null else PathEffect.dashPathEffect(floatArrayOf(DASH, DASH)),
                        ),
                )
            }
        }
    }
}
