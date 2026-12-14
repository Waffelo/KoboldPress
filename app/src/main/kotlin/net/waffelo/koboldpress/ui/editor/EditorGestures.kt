package net.waffelo.koboldpress.ui.editor

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import net.waffelo.koboldpress.document.editor.Corner
import net.waffelo.koboldpress.document.editor.Layer
import net.waffelo.koboldpress.document.editor.PAGE_HEIGHT
import net.waffelo.koboldpress.document.editor.PAGE_WIDTH
import net.waffelo.koboldpress.document.editor.Point
import net.waffelo.koboldpress.document.editor.TextLayer
import net.waffelo.koboldpress.document.editor.contains
import net.waffelo.koboldpress.document.editor.corners
import net.waffelo.koboldpress.document.editor.layerAt
import kotlin.math.cos
import kotlin.math.sin

internal val TOUCH_RADIUS = 24.dp
internal val ROTATE_OFFSET = 32.dp
internal val PAGE_PADDING = 24.dp

/** Where the page sits inside the canvas: its top left corner and pixels per millimetre. */
internal data class PageFrame(
    val origin: Offset,
    val scale: Float,
) {
    fun px(point: Point) = origin + Offset(point.x * scale, point.y * scale)

    fun mm(position: Offset) = Point((position.x - origin.x) / scale, (position.y - origin.y) / scale)
}

internal fun frame(
    width: Float,
    height: Float,
    padding: Float,
): PageFrame {
    val scale = minOf((width - 2 * padding) / PAGE_WIDTH, (height - 2 * padding) / PAGE_HEIGHT).coerceAtLeast(1f)
    return PageFrame(Offset((width - PAGE_WIDTH * scale) / 2, (height - PAGE_HEIGHT * scale) / 2), scale)
}

internal fun rotateHandle(
    layer: Layer,
    frame: PageFrame,
    distance: Float,
): Offset {
    val corners = layer.transform.corners()
    val top = (frame.px(corners[0]) + frame.px(corners[1])) / 2f
    val radians = Math.toRadians(layer.transform.rotation.toDouble())
    return top + Offset(sin(radians).toFloat(), -cos(radians).toFloat()) * distance
}

/** What a finger came down on: a handle of the selected layer, or nothing but the page. */
private data class Grab(
    val rotate: Boolean = false,
    val corner: Corner? = null,
) {
    val handle: Boolean get() = rotate || corner != null
}

private fun PointerInputScope.grab(
    position: Offset,
    frame: PageFrame,
    layer: Layer?,
): Grab {
    val movable = layer?.takeUnless { it.hidden || it.locked } ?: return Grab()
    val touch = TOUCH_RADIUS.toPx()
    val rotate = (position - rotateHandle(movable, frame, ROTATE_OFFSET.toPx())).getDistance() <= touch
    val nearest =
        movable.transform
            .corners()
            .map { (frame.px(it) - position).getDistance() }
            .withIndex()
            .minBy { it.value }
    return Grab(rotate, Corner.entries[nearest.index].takeIf { !rotate && nearest.value <= touch })
}

private fun EditorUiState.topmostAt(at: Point): Int? = document.layerAt(at.x, at.y)?.id

/** A selected layer keeps the drag, even below another one. */
private fun EditorUiState.draggedAt(at: Point): Int? =
    layer?.takeIf { !it.hidden && it.transform.contains(at.x, at.y) }?.id ?: topmostAt(at)

/**
 * One finger moves a layer or drags a handle, two fingers pinch and twist the selected one, and a
 * long press opens its menu.
 */
internal suspend fun PointerInputScope.editorGestures(
    viewModel: EditorViewModel,
    state: () -> EditorUiState,
    onMenu: (Offset) -> Unit,
    onEditText: () -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown()
    val frame = frame(size.width.toFloat(), size.height.toFloat(), PAGE_PADDING.toPx())
    val grab = grab(down.position, frame, state().layer)
    val at = frame.mm(down.position)
    if (!grab.handle && longPressed(down)) {
        val pressed = state().topmostAt(at)
        viewModel.select(pressed)
        if (pressed != null) onMenu(down.position)
        // Swallow the rest, so that lifting or moving does nothing more.
        do {
            val rest = awaitPointerEvent()
            rest.changes.forEach { it.consume() }
        } while (rest.changes.any { it.pressed })
    } else {
        follow(Fingers(grab, frame, viewModel, state, at, onEditText))
        viewModel.endGesture()
    }
}

/** True if the finger stays put, alone, for the long press time. A movement is left unread for [follow]. */
private suspend fun AwaitPointerEventScope.longPressed(down: PointerInputChange): Boolean =
    withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        var still = true
        while (still) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val finger = event.changes.firstOrNull { it.id == down.id }
            still = event.changes.size == 1 &&
                finger?.pressed == true &&
                (finger.position - down.position).getDistance() <= viewConfiguration.touchSlop
        }
        false
    } ?: true

/** Applies the fingers to the layer until they are all lifted. */
private suspend fun AwaitPointerEventScope.follow(fingers: Fingers) {
    var event = currentEvent
    while (event.changes.any { it.pressed }) {
        fingers.apply(event, viewConfiguration.touchSlop)
        event = awaitPointerEvent()
    }
    fingers.lifted()
}

/** What one touch has done so far; it came down at [start] holding [grab]. */
private class Fingers(
    private val grab: Grab,
    private val frame: PageFrame,
    private val viewModel: EditorViewModel,
    private val state: () -> EditorUiState,
    private val start: Point,
    private val onEditText: () -> Unit,
) {
    private var dragging = false
    private var pinching = false
    private var travelled = Offset.Zero

    fun apply(
        event: PointerEvent,
        slop: Float,
    ) {
        val pressed = event.changes.filter { it.pressed }
        if (!pinching && pressed.size > 1) {
            pinching = true
            // Two fingers act on what is already selected, wherever they land.
            if (state().layer == null) viewModel.select(state().topmostAt(start))
        }
        if (pinching) {
            val pan = event.calculatePan() / frame.scale
            viewModel.pinch(pan.x, pan.y, event.calculateZoom(), event.calculateRotation())
        } else {
            drag(pressed.first(), slop)
        }
        if (dragging || pinching || grab.handle) event.changes.forEach { it.consume() }
    }

    /** One finger turns or resizes by the handle it holds, or else moves the layer. */
    private fun drag(
        change: PointerInputChange,
        slop: Float,
    ) {
        val step = change.positionChange()
        travelled += step
        // A touch that stays put is a tap: it must not resize, turn or move anything.
        val started = !dragging && travelled.getDistance() > slop
        dragging = dragging || started
        if (!dragging) return
        val at = frame.mm(change.position)
        if (grab.rotate) {
            viewModel.rotateTo(at.x, at.y)
        } else if (grab.corner != null) {
            viewModel.dragCorner(grab.corner, at.x, at.y)
        } else {
            if (started) viewModel.select(state().draggedAt(start))
            val pan = (if (started) travelled else step) / frame.scale
            viewModel.pinch(pan.x, pan.y, 1f, 0f)
        }
    }

    fun lifted() {
        if (dragging || pinching || grab.handle) return
        val hit = state().topmostAt(start)
        // A tap on the already selected text opens it for editing.
        if (hit != null && hit == state().selected && state().layer is TextLayer) {
            onEditText()
        } else {
            viewModel.select(hit)
        }
    }
}
