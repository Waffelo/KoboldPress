package net.waffelo.koboldpress.ui.collage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.document.PageSize
import net.waffelo.koboldpress.document.collage.fitPhoto
import net.waffelo.koboldpress.render.drawCollage

/** The sheet as it will be laid out, with one touch target per slot. */
@Composable
internal fun CollagePage(
    state: CollageUiState,
    viewModel: CollageViewModel,
    onPick: (slot: Int, fromFiles: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val collage = state.collage
    val description = stringResource(R.string.collage_preview)
    BoxWithConstraints(modifier.background(Color.White).semantics { contentDescription = description }) {
        val dpPerMm = maxWidth / PageSize.WIDTH_MM.toFloat()
        Canvas(Modifier.fillMaxSize()) {
            drawIntoCanvas { canvas ->
                val scale = size.width / PageSize.WIDTH_MM.toFloat()
                drawCollage(canvas.nativeCanvas, collage, scale) { it.bitmap }
            }
        }
        collage.slots.forEachIndexed { index, slot ->
            SlotTarget(
                index = index,
                state = state,
                viewModel = viewModel,
                onPick = onPick,
                modifier =
                    Modifier
                        .offset(dpPerMm * slot.x, dpPerMm * slot.y)
                        .size(dpPerMm * slot.width, dpPerMm * slot.height),
            )
        }
    }
}

@Composable
private fun SlotTarget(
    index: Int,
    state: CollageUiState,
    viewModel: CollageViewModel,
    onPick: (slot: Int, fromFiles: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cell = state.collage.shown[index]
    val filled = cell.photo != null
    val selected = state.selected == index
    var menu by remember { mutableStateOf(false) }
    val tap = {
        if (filled) viewModel.select(if (selected) null else index) else menu = true
    }
    val currentTap by rememberUpdatedState(tap)
    val label = stringResource(if (filled) R.string.collage_photo else R.string.collage_empty_slot, index + 1)
    val empty = MaterialTheme.colorScheme.surfaceVariant
    val outline = MaterialTheme.colorScheme.primary

    Box(
        modifier =
            modifier
                .then(if (filled) Modifier else Modifier.background(empty))
                .then(if (selected) Modifier.border(3.dp, outline) else Modifier)
                .semantics {
                    contentDescription = label
                    this.selected = selected
                    onClick {
                        tap()
                        true
                    }
                }.pointerInput(index) { detectTapGestures { currentTap() } }
                .then(if (filled) Modifier.panAndZoom(index, viewModel) else Modifier)
                // After the pan detector, so that a long press claims the drag first.
                .then(if (filled) Modifier.dragToSwap(index, viewModel) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (!filled) Icon(painterResource(R.drawable.ic_add), null)
        SourceMenu(menu, onDismiss = { menu = false }) { onPick(index, it) }
    }
}

@Composable
private fun SourceMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onPick: (fromFiles: Boolean) -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        listOf(false, true).forEach { fromFiles ->
            DropdownMenuItem(
                text = { Text(stringResource(if (fromFiles) R.string.import_files else R.string.import_gallery)) },
                onClick = {
                    onDismiss()
                    onPick(fromFiles)
                },
            )
        }
    }
}

private fun Modifier.panAndZoom(
    index: Int,
    viewModel: CollageViewModel,
): Modifier =
    pointerInput(index) {
        detectTransformGestures { _, pan, zoom, _ ->
            // Read the model directly: gestures arrive faster than the screen recomposes.
            val now =
                viewModel.state.value.collage.shown
                    .getOrNull(index)
            val photo = now?.photo?.bitmap ?: return@detectTransformGestures
            val width = size.width.toFloat()
            val height = size.height.toFloat()
            val fit = fitPhoto(photo.width, photo.height, width, height, now.quarterTurns, now.zoom * zoom)
            val panX = if (fit.maxX > 0f) pan.x / fit.maxX else 0f
            val panY = if (fit.maxY > 0f) pan.y / fit.maxY else 0f
            viewModel.edit { it.transform(index, zoom, panX, panY) }
        }
    }

/** Hold a photo and drag it onto another slot. */
private fun Modifier.dragToSwap(
    index: Int,
    viewModel: CollageViewModel,
): Modifier =
    pointerInput(index) {
        var drag = Offset.Zero
        detectDragGesturesAfterLongPress(
            onDragStart = {
                drag = it
                viewModel.select(index)
            },
            onDrag = { change, amount ->
                change.consume()
                drag += amount
            },
            onDragEnd = {
                val slots = viewModel.state.value.collage.slots
                val from = slots.getOrNull(index) ?: return@detectDragGesturesAfterLongPress
                // The drop point in page millimetres.
                val scale = size.width / from.width
                val x = from.x + drag.x / scale
                val y = from.y + drag.y / scale
                val target = slots.indexOfFirst { it.contains(x, y) }
                if (target >= 0 && target != index) {
                    viewModel.edit { it.swap(index, target) }
                    viewModel.select(target)
                }
            },
        )
    }
