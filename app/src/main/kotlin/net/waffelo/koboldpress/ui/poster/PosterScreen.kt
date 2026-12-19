package net.waffelo.koboldpress.ui.poster

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.scale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.document.PageSize
import net.waffelo.koboldpress.document.editor.Transform
import net.waffelo.koboldpress.document.poster.PosterGrid
import net.waffelo.koboldpress.ui.jobs.JobScaffold

private const val PREVIEW_SIDE = 1280
private const val LINE = 2f
private const val SNAP = 0.6f
private const val BADGE_ALPHA = 0.6f
private val HANDLE = 48.dp

/** @param onSubmitted the sheets are in the queue. */
@Composable
fun PosterScreen(
    viewModel: PosterViewModel,
    sheetsLeft: Int?,
    hasPrinter: Boolean,
    onBack: () -> Unit,
    onSubmitted: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf(false) }
    val picker =
        rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let { viewModel.pick(it.toString()) } }
    JobScaffold(R.string.feature_poster_title, onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val pick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
            if (state.photo != null) {
                OutlinedButton(pick, Modifier.fillMaxWidth(), enabled = !state.busy) {
                    Text(stringResource(R.string.poster_pick))
                }
            }
            if (state.loadFailed) {
                Text(stringResource(R.string.editor_load_failed), color = MaterialTheme.colorScheme.error)
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (state.photo != null) {
                    Preview(state, viewModel)
                } else {
                    Button(pick, enabled = !state.busy) { Text(stringResource(R.string.poster_pick)) }
                }
            }
            if (state.photo != null) {
                Text(stringResource(R.string.poster_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.poster_resize), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Settings(state, viewModel)
            }
            Submit(state, sheetsLeft, hasPrinter, onPrint = { confirm = true }) {
                viewModel.submit(false)
                onSubmitted()
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(pluralStringResource(R.plurals.poster_confirm_title, state.sheets, state.sheets)) },
            text = { Text(stringResource(R.string.poster_confirm_message)) },
            confirmButton = {
                TextButton({
                    confirm = false
                    viewModel.submit(true)
                    onSubmitted()
                }) { Text(pluralStringResource(R.plurals.batch_print_sheets, state.sheets, state.sheets)) }
            },
            dismissButton = { TextButton({ confirm = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** The poster as it will print: the photo, the sheet borders and the print order. Drag and pinch move the photo. */
@Composable
private fun Preview(
    state: PosterUiState,
    viewModel: PosterViewModel,
) {
    val photo = checkNotNull(state.photo)
    val grid = state.grid
    val image by produceState<ImageBitmap?>(null, photo.source) {
        value =
            withContext(Dispatchers.Default) {
                val full = viewModel.bitmap(photo)
                val side = maxOf(full.width, full.height)
                if (side <= PREVIEW_SIDE) {
                    full.asImageBitmap()
                } else {
                    full.scale(full.width * PREVIEW_SIDE / side, full.height * PREVIEW_SIDE / side).asImageBitmap()
                }
            }
    }
    val posterW = grid.columns * PageSize.WIDTH_MM.toFloat()
    val posterH = grid.rows * PageSize.HEIGHT_MM.toFloat()
    val placement = state.placement() ?: return
    val at = placement.transform(grid)
    val lines = MaterialTheme.colorScheme.primary
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // The poster is as large as fits, so each added row or column makes the sheets smaller.
        val fitted = minOf(maxWidth, maxHeight * (posterW / posterH))
        val cell by rememberUpdatedState(
            with(LocalDensity.current) {
                (fitted / grid.columns).toPx() to
                    (fitted * (posterH / posterW) / grid.rows).toPx()
            },
        )
        Box(Modifier.size(fitted, fitted * (posterH / posterW))) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.White)
                    .pointerInput(Unit) { detectTapGestures(onDoubleTap = { viewModel.resetFraming() }) }
                    .pointerInput(grid, state.fill) {
                        detectTransformGestures { centroid, pan, zoom, _ ->
                            val mmPerPx = posterW / size.width
                            val aboutX = (centroid.x - size.width / 2f) * mmPerPx
                            val aboutY = (centroid.y - size.height / 2f) * mmPerPx
                            viewModel.transform(pan.x * mmPerPx, pan.y * mmPerPx, zoom, aboutX, aboutY)
                        }
                    },
            ) {
                PosterCanvas(image, grid, at, lines)
                TileNumbers(grid, lines)
            }
            ResizeHandle(Modifier.align(Alignment.BottomEnd), { cell }, viewModel::resize)
        }
    }
}

/** Drag it outward to add a column or a row, inward to take one away; each step snaps and ticks. */
@Composable
private fun ResizeHandle(
    modifier: Modifier,
    cell: () -> Pair<Float, Float>,
    resize: (columns: Int, rows: Int) -> Boolean,
) {
    val haptics = LocalHapticFeedback.current
    Box(
        modifier
            .size(HANDLE)
            .background(MaterialTheme.colorScheme.primary, CircleShape)
            .pointerInput(Unit) {
                var x = 0f
                var y = 0f
                detectDragGestures(onDragEnd = {
                    x = 0f
                    y = 0f
                }, onDragCancel = {
                    x = 0f
                    y = 0f
                }) { change, drag ->
                    change.consume()
                    x += drag.x
                    y += drag.y
                    val (w, h) = cell()
                    val columns = (x / (w * SNAP)).toInt()
                    val rows = (y / (h * SNAP)).toInt()
                    if (columns != 0 || rows != 0) {
                        if (resize(columns.coerceIn(-1, 1), rows.coerceIn(-1, 1))) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                        x = 0f
                        y = 0f
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_resize),
            stringResource(R.string.poster_resize),
            tint = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

@Composable
private fun PosterCanvas(
    image: ImageBitmap?,
    grid: PosterGrid,
    at: Transform,
    lines: Color,
) {
    Canvas(Modifier.fillMaxSize()) {
        val pxPerMm = size.width / (grid.columns * PageSize.WIDTH_MM.toFloat())
        clipRect {
            image?.let {
                drawImage(
                    it,
                    dstOffset =
                        IntOffset(
                            ((at.cx - at.width / 2) * pxPerMm).toInt(),
                            ((at.cy - at.height / 2) * pxPerMm).toInt(),
                        ),
                    dstSize = IntSize((at.width * pxPerMm).toInt(), (at.height * pxPerMm).toInt()),
                )
            }
        }
        val cell = PageSize.WIDTH_MM.toFloat() * pxPerMm
        val cellH = PageSize.HEIGHT_MM.toFloat() * pxPerMm
        for (c in 1 until grid.columns) drawLine(lines, Offset(c * cell, 0f), Offset(c * cell, size.height), LINE)
        for (r in 1 until grid.rows) drawLine(lines, Offset(0f, r * cellH), Offset(size.width, r * cellH), LINE)
        drawRect(lines, style = Stroke(LINE * 2))
    }
}

/** The print order, row by row. */
@Composable
private fun TileNumbers(
    grid: PosterGrid,
    color: Color,
) {
    Column(Modifier.fillMaxSize()) {
        repeat(grid.rows) { row ->
            Row(Modifier.weight(1f).fillMaxWidth()) {
                repeat(grid.columns) { col ->
                    Box(Modifier.weight(1f).fillMaxSize().padding(4.dp)) {
                        Text(
                            (row * grid.columns + col + 1).toString(),
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.background(color.copy(alpha = BADGE_ALPHA)).padding(horizontal = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Settings(
    state: PosterUiState,
    viewModel: PosterViewModel,
) {
    Text("${state.grid.columns} × ${state.grid.rows}", style = MaterialTheme.typography.titleMedium)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(state.fill, { viewModel.setFill(true) }, { Text(stringResource(R.string.print_fill)) })
        FilterChip(!state.fill, { viewModel.setFill(false) }, { Text(stringResource(R.string.print_fit)) })
        Text(stringResource(R.string.print_autocorrect), Modifier.weight(1f))
        Switch(state.autoCorrect, viewModel::setAutoCorrect)
    }
}

@Composable
private fun Submit(
    state: PosterUiState,
    sheetsLeft: Int?,
    hasPrinter: Boolean,
    onPrint: () -> Unit,
    onQueue: () -> Unit,
) {
    val sheets = state.sheets
    if (sheetsLeft != null && sheets > 0) {
        // A warning, not a block: the count is the user's own and may be off.
        Text(
            pluralStringResource(R.plurals.paper_left, sheetsLeft, sheetsLeft),
            color =
                if (sheetsLeft < sheets) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
        )
    }
    val ready = sheets > 0 && !state.busy && hasPrinter
    if (!hasPrinter) Text(stringResource(R.string.print_no_printer))
    Button(onPrint, Modifier.fillMaxWidth(), enabled = ready) {
        Text(pluralStringResource(R.plurals.batch_print_sheets, sheets, sheets))
    }
    OutlinedButton(onQueue, Modifier.fillMaxWidth().padding(bottom = 8.dp), enabled = ready) {
        Text(stringResource(R.string.queue_add))
    }
}
