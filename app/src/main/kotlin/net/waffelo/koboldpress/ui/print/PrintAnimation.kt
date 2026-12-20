// The shapes are proportions of the drawing; naming each one would hide the picture.
@file:Suppress("MagicNumber")

package net.waffelo.koboldpress.ui.print

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.protocol.PrintState

private const val NANOS = 1e9f
private const val PERCENT = 100f
private const val SHEET_WIDTH = 0.56f
private const val BODY_HEIGHT = 0.2f
private const val SHEET_HEIGHT = 0.72f
private const val SHEET_RATIO = 1.5f
private const val TILT = 4f
private const val HALF_TURN = 180f
private const val PULSE_MS = 700
private const val CYAN = 0xFF7FD8E8

/** False when the system's "Remove animations" setting is on. */
@Composable
internal fun animationsOn(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f }
}

/** The picture coming out of the printer, driven by what the printer reports. A failure freezes it. */
@Composable
internal fun PrintAnimation(
    picture: ImageBitmap,
    print: PrintState,
    modifier: Modifier = Modifier,
    /** How long this printer takes, null if not measured yet. */
    printSeconds: Float? = null,
) {
    val reported by rememberUpdatedState(
        when (print) {
            is PrintState.Printing -> print.percent / PERCENT
            PrintState.Done -> 1f
            else -> 0f
        },
    )
    var shown by remember { mutableFloatStateOf(0f) }
    val moving = print is PrintState.Printing || print == PrintState.Done
    LaunchedEffect(moving) {
        var last = withFrameNanos { it }
        while (moving) {
            withFrameNanos {
                shown = advance(shown, reported, (it - last) / NANOS, printSeconds ?: PRINT_SECONDS)
                last = it
            }
        }
    }
    val pop = remember { Animatable(0f) }
    val haptics = LocalHapticFeedback.current
    val done = print == PrintState.Done
    val out = done && shown >= 1f
    val fed by animateFloatAsState(sheetOut(shown, done), label = "fed")
    LaunchedEffect(out) {
        if (out) {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        } else {
            pop.snapTo(0f)
        }
    }
    val pulse by rememberInfiniteTransition().animateFloat(
        0f,
        1f,
        infiniteRepeatable(tween(PULSE_MS), RepeatMode.Reverse),
    )
    val description = stringResource(R.string.print_animation)
    val body = MaterialTheme.colorScheme.primaryContainer
    val dark = MaterialTheme.colorScheme.onPrimaryContainer
    val light = MaterialTheme.colorScheme.primary
    Canvas(modifier.aspectRatio(1f / SHEET_RATIO).semantics { contentDescription = description }) {
        val sheet = Size(size.width * SHEET_WIDTH, size.width * SHEET_WIDTH * SHEET_RATIO)
        val top = size.height * BODY_HEIGHT
        val left = (size.width - sheet.width) / 2
        val gone = size.height * (1f - SHEET_HEIGHT) - top
        drawBody(top, body, dark, light.copy(alpha = if (out) 1f else pulse))
        // The sheet slides down out of the slot: its bottom edge appears first.
        val y = top - sheet.height * (1f - fed) + gone * pop.value
        rotate(TILT * pop.value, Offset(size.width / 2, y + sheet.height / 2)) {
            clipRect(top = if (out) 0f else top) {
                // The printer feeds the picture out top first. It turns upright as it comes free.
                rotate(HALF_TURN * (1f - pop.value), Offset(size.width / 2, y + sheet.height / 2)) {
                    drawSheet(picture, Offset(left, y), sheet, shown)
                }
            }
        }
        if (print is PrintState.Sending) drawData(top, light, pulse)
    }
}

private fun DrawScope.drawSheet(
    picture: ImageBitmap,
    at: Offset,
    sheet: Size,
    shown: Float,
) {
    if (shown <= 0f) return
    drawImage(
        picture,
        dstOffset = IntOffset(at.x.toInt(), at.y.toInt()),
        dstSize = IntSize(sheet.width.toInt(), sheet.height.toInt()),
    )
    // The picture "develops": pale and bluish at first, full colour once the sheet is out.
    drawRect(Color(CYAN).copy(alpha = (1f - shown) / 2), at, sheet)
}

private fun DrawScope.drawBody(
    height: Float,
    body: Color,
    slot: Color,
    led: Color,
) {
    val corner = CornerRadius(height / 3)
    drawRoundRect(body, Offset(size.width * 0.12f, 0f), Size(size.width * 0.76f, height), corner)
    val width = size.width * (SHEET_WIDTH + 0.04f)
    drawRect(slot, Offset((size.width - width) / 2, height - height / 8), Size(width, height / 8))
    drawCircle(led, height / 10, Offset(size.width * 0.8f, height / 3))
}

/** Dots on their way into the printer while the picture is being sent. */
private fun DrawScope.drawData(
    top: Float,
    color: Color,
    phase: Float,
) {
    repeat(3) { i ->
        val y = top + (size.height - top) * (((i + 1) / 3f - phase / 3f) / 2)
        drawCircle(color, size.width / 60, Offset(size.width / 2, y))
    }
}
