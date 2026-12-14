package net.waffelo.koboldpress.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.document.editor.Corner
import net.waffelo.koboldpress.document.editor.Crop
import kotlin.math.roundToInt

private val PADDING = 24.dp
private val TOUCH = 32.dp
private const val QUARTER_DEGREES = 90f

/** Where the whole photo is drawn inside the canvas. */
private fun area(
    width: Float,
    height: Float,
    padding: Float,
    photo: Size,
): Pair<Offset, Size> {
    val scale = minOf((width - 2 * padding) / photo.width, (height - 2 * padding) / photo.height).coerceAtLeast(0f)
    val drawn = Size(photo.width * scale, photo.height * scale)
    return Offset((width - drawn.width) / 2, (height - drawn.height) / 2) to drawn
}

private fun Crop.corner(
    corner: Corner,
    origin: Offset,
    size: Size,
) = origin +
    Offset(
        (if (corner.sx < 0) left else right) * size.width,
        (if (corner.sy < 0) top else bottom) * size.height,
    )

/** The whole photo with the crop rectangle on it; drag a corner to size it, or inside to move it. */
@Composable
internal fun CropCanvas(
    draft: CropDraft,
    viewModel: EditorViewModel,
    source: String,
    modifier: Modifier = Modifier,
) {
    val bitmap = viewModel.photos.bitmap(source)
    val photo = Size(draft.width.toFloat(), draft.height.toFloat())
    val latest by rememberUpdatedState(draft)
    val description = stringResource(R.string.editor_crop_area)
    Canvas(
        modifier
            .semantics { contentDescription = description }
            .pointerInput(source) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val (origin, drawn) = area(size.width.toFloat(), size.height.toFloat(), PADDING.toPx(), photo)
                    val corner =
                        Corner.entries
                            .minBy { (latest.crop.corner(it, origin, drawn) - down.position).getDistance() }
                            .takeIf {
                                (latest.crop.corner(it, origin, drawn) - down.position).getDistance() <= TOUCH.toPx()
                            }
                    drag(down.id) { change ->
                        if (corner != null) {
                            val at = change.position - origin
                            viewModel.dragCrop(corner, at.x / drawn.width, at.y / drawn.height)
                        } else {
                            val step = change.positionChange()
                            viewModel.moveCrop(step.x / drawn.width, step.y / drawn.height)
                        }
                        change.consume()
                    }
                }
            },
    ) {
        val (origin, drawn) = area(size.width, size.height, PADDING.toPx(), photo)
        drawPhoto(bitmap, draft, origin, drawn)
        val crop = draft.crop
        val start = crop.corner(Corner.TopLeft, origin, drawn)
        val end = crop.corner(Corner.BottomRight, origin, drawn)
        val shade = Color.Black.copy(alpha = 0.6f)
        val bottom = origin.y + drawn.height
        val right = origin.x + drawn.width
        drawRect(shade, origin, Size(drawn.width, start.y - origin.y))
        drawRect(shade, Offset(origin.x, end.y), Size(drawn.width, bottom - end.y))
        drawRect(shade, Offset(origin.x, start.y), Size(start.x - origin.x, end.y - start.y))
        drawRect(shade, Offset(end.x, start.y), Size(right - end.x, end.y - start.y))
        drawRect(Color.White, start, Size(end.x - start.x, end.y - start.y), style = Stroke(2.dp.toPx()))
        Corner.entries.forEach { drawCircle(Color.White, 8.dp.toPx(), crop.corner(it, origin, drawn)) }
    }
}

private fun DrawScope.drawPhoto(
    bitmap: Bitmap,
    draft: CropDraft,
    origin: Offset,
    drawn: Size,
) {
    // The photo's own size on screen, before its flips and turns.
    val upright = if (draft.turns % 2 == 1) Size(drawn.height, drawn.width) else drawn
    val middle = origin + Offset(drawn.width / 2, drawn.height / 2)
    withTransform({
        rotate(QUARTER_DEGREES * draft.turns, middle)
        scale(if (draft.flipH) -1f else 1f, if (draft.flipV) -1f else 1f, middle)
    }) {
        drawImage(
            bitmap.asImageBitmap(),
            dstOffset =
                IntOffset(
                    (middle.x - upright.width / 2).roundToInt(),
                    (middle.y - upright.height / 2).roundToInt(),
                ),
            dstSize = IntSize(upright.width.roundToInt(), upright.height.roundToInt()),
        )
    }
}
