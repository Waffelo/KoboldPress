package net.waffelo.koboldpress.ui.jobs

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.graphics.scale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.printer.Connection
import net.waffelo.koboldpress.printer.JobStatus
import net.waffelo.koboldpress.printer.PrintJob
import net.waffelo.koboldpress.printer.PrintQueue
import net.waffelo.koboldpress.protocol.PrintState
import net.waffelo.koboldpress.ui.print.PrintAnimation
import net.waffelo.koboldpress.ui.print.PrintProgress
import java.io.File

private const val PICTURE_SHRINK = 4
private const val PERCENT = 100
private const val HALF = 0.5f
private val CARD_CORNER = 28.dp
private val ANIMATION_HEIGHT = 240.dp

/** The sheets still to print, oldest first. */
@Composable
fun QueueScreen(
    queue: PrintQueue,
    connection: Connection,
    onBack: () -> Unit,
    printSeconds: Float? = null,
) {
    val index by queue.store.index.collectAsStateWithLifecycle()
    val paused by queue.paused.collectAsStateWithLifecycle()
    val running by queue.running.collectAsStateWithLifecycle()
    val print by queue.state.collectAsStateWithLifecycle()
    val copy by queue.copy.collectAsStateWithLifecycle()
    val jobs = index.jobs.filter { it.status != JobStatus.Done }
    JobScaffold(R.string.queue_title, onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // A finished print needs no message here.
            PrintProgress(print.takeIf { it != PrintState.Done }, connection, copy, queue::stop)
            if (jobs.isEmpty()) {
                Text(stringResource(R.string.queue_empty))
            } else if (paused || !running) {
                Button(
                    onClick = queue::resume,
                    enabled = jobs.any { it.status == JobStatus.Waiting },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.queue_start)) }
            } else {
                Button(onClick = queue::pause, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.queue_pause))
                }
            }
            LazyColumn(Modifier.weight(1f)) {
                items(jobs, key = { it.id }) { JobRow(it, queue) }
            }
            LiveSheet(jobs.firstOrNull { it.status == JobStatus.Printing }, print, queue, printSeconds)
        }
    }
}

@Composable
private fun JobRow(
    job: PrintJob,
    queue: PrintQueue,
) {
    val status =
        when (job.status) {
            JobStatus.Printing -> R.string.print_printing
            JobStatus.Failed -> R.string.queue_failed
            else -> R.string.queue_waiting
        }
    ListItem(
        leadingContent = { Thumbnail(queue.store.file(job.id), Modifier.width(48.dp)) },
        supportingContent = { Text(modeLabel(job.mode)) },
        headlineContent = {
            val color =
                if (job.status == JobStatus.Failed) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            Text(stringResource(status), color = color)
        },
        trailingContent = {
            if (job.status != JobStatus.Printing) {
                Row {
                    if (job.status == JobStatus.Failed) {
                        TextButton(onClick = { queue.retry(job.id) }) { Text(stringResource(R.string.queue_retry)) }
                    }
                    TextButton(onClick = { queue.remove(job.id) }) { Text(stringResource(R.string.queue_remove)) }
                }
            }
        },
    )
}

/** The sheet coming out of the printer, for the job being printed. It stays for the finish, after the job is gone. */
@Composable
private fun LiveSheet(
    printing: PrintJob?,
    print: PrintState?,
    queue: PrintQueue,
    printSeconds: Float?,
) {
    var last by remember { mutableStateOf<PrintJob?>(null) }
    LaunchedEffect(printing) { if (printing != null) last = printing }
    // Kept above the early return, so a tucked-away card stays tucked for the next sheet.
    val open = remember { Animatable(1f) }
    var picture by remember { mutableStateOf<ImageBitmap?>(null) }
    val file = last?.let { queue.store.file(it.id) }
    LaunchedEffect(file) {
        if (file != null) picture = withContext(Dispatchers.IO) { decodePicture(file) }
    }
    val moving = print is PrintState.Sending || print is PrintState.Printing || print == PrintState.Done
    val shown = picture
    if (print == null || !moving || shown == null) return
    LiveDock(shown, print, open, printSeconds)
}

private fun decodePicture(file: File): ImageBitmap {
    val page = uprightPage(file)
    return Bitmap
        .createBitmap(page.argb, page.width, page.height, Bitmap.Config.ARGB_8888)
        .scale(page.width / PICTURE_SHRINK, page.height / PICTURE_SHRINK)
        .asImageBitmap()
}

/**
 * The animation on a card. Drag the card down to tuck the picture away, leaving the handle and the status line;
 * drag it up, or tap the handle, to bring it back.
 */
@Composable
private fun LiveDock(
    picture: ImageBitmap,
    print: PrintState,
    open: Animatable<Float, AnimationVector1D>,
    printSeconds: Float?,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val range by rememberUpdatedState(with(LocalDensity.current) { ANIMATION_HEIGHT.toPx() })

    fun settle(to: Float) =
        scope.launch {
            open.animateTo(to, spring(Spring.DampingRatioMediumBouncy))
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    val status =
        when (print) {
            is PrintState.Sending -> {
                stringResource(
                    R.string.print_sending,
                    print.sentBytes * PERCENT / print.totalBytes,
                )
            }

            is PrintState.Printing -> {
                stringResource(R.string.print_printing)
            }

            else -> {
                stringResource(R.string.print_done)
            }
        }
    Surface(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { settle(if (open.value > HALF) 1f else 0f) },
                    onDragCancel = { settle(if (open.value > HALF) 1f else 0f) },
                ) { change, drag ->
                    change.consume()
                    scope.launch { open.snapTo((open.value - drag / range).coerceIn(0f, 1f)) }
                }
            },
        shape = RoundedCornerShape(CARD_CORNER),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp,
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Handle { settle(if (open.value > HALF) 0f else 1f) }
            Text(status, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(ANIMATION_HEIGHT * open.value)
                    .clipToBounds()
                    .alpha(open.value),
                contentAlignment = Alignment.TopCenter,
            ) {
                PrintAnimation(
                    picture,
                    print,
                    Modifier.requiredHeight(ANIMATION_HEIGHT).padding(vertical = 8.dp),
                    printSeconds,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun Handle(onClick: () -> Unit) {
    Box(
        Modifier
            .size(width = 96.dp, height = 40.dp)
            .clickable(
                onClickLabel = stringResource(R.string.queue_card_toggle),
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(width = 36.dp, height = 4.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.outline),
        )
    }
}
