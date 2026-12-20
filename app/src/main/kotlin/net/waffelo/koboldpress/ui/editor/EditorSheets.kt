package net.waffelo.koboldpress.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.document.editor.ImageLayer
import net.waffelo.koboldpress.document.editor.Layer
import net.waffelo.koboldpress.document.editor.TextLayer
import net.waffelo.koboldpress.protocol.PrintState
import net.waffelo.koboldpress.ui.print.ExportButtons
import net.waffelo.koboldpress.ui.print.PrintAnimation
import net.waffelo.koboldpress.ui.print.PrintButton
import net.waffelo.koboldpress.ui.print.PrintProgress
import net.waffelo.koboldpress.ui.print.PrinterLine
import net.waffelo.koboldpress.ui.print.animationsOn
import kotlin.math.roundToInt

private const val SHEET_RATIO = 2f / 3f
private val ROW_HEIGHT = 104.dp

private val BACKGROUNDS =
    listOf(
        0xFFFFFFFF to R.string.color_white,
        0xFF000000 to R.string.color_black,
        0xFF9E9E9E to R.string.color_grey,
        0xFFF5EBD8 to R.string.color_cream,
        0xFFC62828 to R.string.color_red,
        0xFFF9A825 to R.string.color_yellow,
        0xFF2E7D32 to R.string.color_green,
        0xFF1565C0 to R.string.color_blue,
        0xFFF48FB1 to R.string.color_pink,
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackgroundSheet(
    color: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(stringResource(R.string.editor_background), Modifier.padding(horizontal = 24.dp))
        ColorRow(color, Modifier.padding(16.dp)) { onPick(it) }
    }
}

/** The fixed colours, as round swatches. */
@Composable
internal fun ColorRow(
    selected: Int?,
    modifier: Modifier = Modifier,
    onPick: (Int) -> Unit,
) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BACKGROUNDS.forEach { (value, label) ->
            val name = stringResource(label)
            val on = selected == value.toInt()
            val outline = MaterialTheme.colorScheme.run { if (on) primary else outlineVariant }
            Box(
                Modifier
                    .padding(bottom = 12.dp)
                    .size(48.dp)
                    .background(Color(value), CircleShape)
                    .border(if (on) 4.dp else 1.dp, outline, CircleShape)
                    .selectable(on, role = Role.RadioButton) { onPick(value.toInt()) }
                    .semantics { contentDescription = name },
            )
        }
    }
}

/** Layers from top to bottom; hold and drag one to reorder. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LayersSheet(
    state: EditorUiState,
    viewModel: EditorViewModel,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            val layers = state.document.layers
            if (layers.isEmpty()) Text(stringResource(R.string.editor_empty), Modifier.padding(16.dp))
            layers.asReversed().forEach { layer ->
                // Numbered in the order the photos were added, so that names follow a reorder.
                LayerRow(layer, layer.id, state, viewModel)
            }
        }
    }
}

@Composable
private fun LayerRow(
    layer: Layer,
    number: Int,
    state: EditorUiState,
    viewModel: EditorViewModel,
) {
    var dragged by remember { mutableFloatStateOf(0f) }
    val id by rememberUpdatedState(layer.id)
    val selected = state.selected == layer.id
    val enabled = !state.printing
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .height(ROW_HEIGHT)
            .graphicsLayer { translationY = dragged }
            .background(if (selected) colors.secondaryContainer else Color.Transparent, MaterialTheme.shapes.medium)
            .selectable(selected) { viewModel.select(layer.id) }
            .pointerInput(Unit) {
                detectDragGesturesAfterLongPress(
                    onDrag = { change, amount ->
                        change.consume()
                        dragged += amount.y
                    },
                    onDragEnd = {
                        // The list runs from the top layer down, so dragging down lowers it.
                        val steps = -(dragged / ROW_HEIGHT.toPx()).roundToInt()
                        dragged = 0f
                        if (steps != 0) viewModel.edit { it.move(id, steps) }
                    },
                    onDragCancel = { dragged = 0f },
                )
            }.padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (layer is ImageLayer) {
            Image(
                viewModel.photos.bitmap(layer.source).asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(56.dp),
            )
        } else {
            Icon(painterResource(R.drawable.ic_title), null, Modifier.size(56.dp))
        }
        Column {
            val name = (layer as? TextLayer)?.style?.text ?: stringResource(R.string.collage_photo, number)
            Text(name, maxLines = 1)
            Row {
                TextButton(onClick = { viewModel.edit { it.setHidden(layer.id, !layer.hidden) } }, enabled = enabled) {
                    Text(stringResource(if (layer.hidden) R.string.editor_show else R.string.editor_hide))
                }
                TextButton(onClick = { viewModel.edit { it.setLocked(layer.id, !layer.locked) } }, enabled = enabled) {
                    Text(stringResource(if (layer.locked) R.string.editor_unlock else R.string.editor_lock))
                }
                TextButton(
                    onClick = { viewModel.edit { it.delete(layer.id) } },
                    enabled = enabled && !layer.locked,
                ) { Text(stringResource(R.string.editor_delete)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PrintSheet(
    state: EditorUiState,
    viewModel: EditorViewModel,
    onOpenPrinter: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Redraws the page on opening, and when a photo that was still loading arrives.
    LaunchedEffect(state.history.present) { viewModel.preparePrint() }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.height(360.dp).aspectRatio(SHEET_RATIO), contentAlignment = Alignment.Center) {
                val print = state.print
                val animate = animationsOn() && (state.printing || print == PrintState.Done)
                state.preview?.let { page ->
                    val image =
                        remember(page) {
                            Bitmap
                                .createBitmap(page.argb, page.width, page.height, Bitmap.Config.ARGB_8888)
                                .asImageBitmap()
                        }
                    if (animate && print != null) {
                        key(state.copy?.number) {
                            PrintAnimation(image, print, Modifier.fillMaxHeight(), state.printer?.printSeconds)
                        }
                    } else {
                        Image(image, stringResource(R.string.print_preview), Modifier.fillMaxSize())
                    }
                }
                if (state.rendering) LoadingIndicator()
                if (state.loadFailed) {
                    Text(stringResource(R.string.editor_load_failed), color = MaterialTheme.colorScheme.error)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.print_autocorrect))
                Switch(
                    checked = state.autoCorrect,
                    onCheckedChange = viewModel::setAutoCorrect,
                    enabled = !state.printing,
                )
            }
            PrinterLine(state.printer, state.connection, onOpenPrinter)
            PrintProgress(state.print, state.connection, state.copy, viewModel::stopCopies)
            PrintButton(
                state.canPrint && !state.printing,
                state.print == PrintState.Done,
                state.printer?.sheetsLeft,
                viewModel::print,
                state.preview != null && state.printer != null && !state.busy && !state.rendering,
                viewModel::addToQueue,
            )
            // The preview is gone if the activity was recreated behind the file picker.
            ExportButtons(state.preview != null) { state.preview ?: viewModel.exportPage() }
        }
    }
}
