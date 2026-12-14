package net.waffelo.koboldpress.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.withTranslation
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.document.editor.Layer
import net.waffelo.koboldpress.document.editor.PAGE_HEIGHT
import net.waffelo.koboldpress.document.editor.PAGE_WIDTH
import net.waffelo.koboldpress.document.editor.Point
import net.waffelo.koboldpress.document.editor.corners
import net.waffelo.koboldpress.render.drawDocument

/** The edge zone that borderless printing may trim, in millimetres. */
private const val SAFE_INSET = 1.5f
private val HANDLE_RADIUS = 7.dp

@Composable
internal fun EditorCanvas(
    state: EditorUiState,
    viewModel: EditorViewModel,
    onEditText: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latest by rememberUpdatedState(state)
    val edit by rememberUpdatedState(onEditText)
    var menu by remember { mutableStateOf<Offset?>(null) }
    val haptics = LocalHapticFeedback.current
    val guides = state.snapped?.let { it.vertical to it.horizontal }
    val before =
        state.selected
            ?.let(state.history.present::layer)
            ?.transform
            ?.rotation
    val rightAngle =
        state.snapped
            ?.transform
            ?.rotation
            ?.takeIf { it != before && it % RIGHT_ANGLE == 0f }
    LaunchedEffect(guides, rightAngle) {
        val onGuide = guides != null && (guides.first + guides.second).isNotEmpty()
        if (state.snapping && (onGuide || rightAngle != null)) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }
    val description = stringResource(R.string.editor_canvas)
    val accent = MaterialTheme.colorScheme.primary
    val guide = MaterialTheme.colorScheme.tertiary
    Box(modifier.semantics { contentDescription = description }) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(Unit) {
                editorGestures(viewModel, { latest }, { menu = it }, { edit() })
            },
        ) {
            val frame = frame(size.width, size.height, PAGE_PADDING.toPx())
            val pageSize = Size(PAGE_WIDTH * frame.scale, PAGE_HEIGHT * frame.scale)
            drawIntoCanvas {
                val canvas = it.nativeCanvas
                canvas.withTranslation(frame.origin.x, frame.origin.y) {
                    clipRect(0f, 0f, pageSize.width, pageSize.height)
                    drawDocument(
                        this,
                        latest.document,
                        frame.scale,
                        typefaceOf = viewModel.photos::typeface,
                        bitmapOf = viewModel.photos::bitmap,
                    )
                }
            }
            drawSafeArea(frame)
            drawGuides(state, frame, guide)
            state.layer?.takeUnless { it.hidden }?.let { drawSelection(it, frame, accent) }
        }
        menu?.let { position ->
            val offset = with(LocalDensity.current) { Modifier.offset(position.x.toDp(), position.y.toDp()) }
            Box(offset.size(1.dp)) { LayerMenu(state.layer, viewModel) { menu = null } }
        }
    }
}

private const val RIGHT_ANGLE = 90f

private fun DrawScope.drawSafeArea(frame: PageFrame) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
    val inset = SAFE_INSET * frame.scale
    val size = Size(PAGE_WIDTH * frame.scale - 2 * inset, PAGE_HEIGHT * frame.scale - 2 * inset)
    val start = frame.origin + Offset(inset, inset)
    // Two passes, so that it shows on light and dark photos.
    drawRect(Color.White.copy(alpha = 0.6f), start, size, style = Stroke(2.dp.toPx()))
    drawRect(Color.Black.copy(alpha = 0.5f), start, size, style = Stroke(1.dp.toPx(), pathEffect = dash))
}

private fun DrawScope.drawGuides(
    state: EditorUiState,
    frame: PageFrame,
    color: Color,
) {
    val snapped = state.snapped ?: return
    snapped.vertical.forEach {
        drawLine(color, frame.px(Point(it, 0f)), frame.px(Point(it, PAGE_HEIGHT)), 2.dp.toPx())
    }
    snapped.horizontal.forEach {
        drawLine(color, frame.px(Point(0f, it)), frame.px(Point(PAGE_WIDTH, it)), 2.dp.toPx())
    }
}

private fun DrawScope.drawSelection(
    layer: Layer,
    frame: PageFrame,
    color: Color,
) {
    val corners = layer.transform.corners().map(frame::px)
    corners.forEachIndexed { index, corner ->
        drawLine(color, corner, corners[(index + 1) % corners.size], 2.dp.toPx())
    }
    if (layer.locked) return
    val handle = rotateHandle(layer, frame, ROTATE_OFFSET.toPx())
    drawLine(color, (corners[0] + corners[1]) / 2f, handle, 2.dp.toPx())
    (corners + handle).forEach {
        drawCircle(Color.White, HANDLE_RADIUS.toPx(), it)
        drawCircle(color, HANDLE_RADIUS.toPx(), it, style = Stroke(3.dp.toPx()))
    }
}

@Composable
private fun LayerMenu(
    layer: Layer?,
    viewModel: EditorViewModel,
    onClose: () -> Unit,
) {
    DropdownMenu(expanded = layer != null, onDismissRequest = onClose) {
        val id = layer?.id ?: return@DropdownMenu
        val items =
            listOf(
                R.string.editor_duplicate to { viewModel.edit { it.duplicate(id) } },
                R.string.editor_delete to { viewModel.edit { it.delete(id) } },
                R.string.editor_forward to { viewModel.edit { it.move(id, 1) } },
                R.string.editor_backward to { viewModel.edit { it.move(id, -1) } },
                (if (layer.locked) R.string.editor_unlock else R.string.editor_lock) to
                    { viewModel.edit { it.setLocked(id, !layer.locked) } },
            )
        items.forEach { (label, action) ->
            DropdownMenuItem(
                text = { Text(stringResource(label)) },
                onClick = {
                    action()
                    onClose()
                },
            )
        }
    }
}
