package net.waffelo.koboldpress.ui.editor

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.document.editor.ImageLayer
import net.waffelo.koboldpress.document.editor.TextLayer
import net.waffelo.koboldpress.document.editor.TextStyle
import net.waffelo.koboldpress.ui.components.SourceSheet
import net.waffelo.koboldpress.ui.print.ConnectWhileStarted
import net.waffelo.koboldpress.ui.print.IMAGE_MIME
import net.waffelo.koboldpress.ui.print.KeepConnected
import net.waffelo.koboldpress.ui.print.KeepScreenOn
import net.waffelo.koboldpress.ui.print.PrintProgress

private const val MAX_PICK = 10

private enum class Sheet { None, Source, Layers, Background, Text, EditText, Print }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    onBack: () -> Unit,
    onOpenPrinter: () -> Unit,
    modifier: Modifier = Modifier,
    /** Shared photos are about to arrive, so there is no need to ask for a source. */
    sharePending: Boolean = false,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Opens the photo source by itself on a blank page.
    var sheet by rememberSaveable {
        mutableStateOf(if (state.document.layers.isEmpty() && !sharePending) Sheet.Source else Sheet.None)
    }
    var adjusting by rememberSaveable { mutableStateOf(false) }
    ConnectWhileStarted(state.printer?.address, viewModel::onStart)
    KeepScreenOn(state.printing)
    BackHandler(enabled = state.crop != null || (adjusting && state.layer != null)) {
        if (state.crop != null) viewModel.cancelCrop() else adjusting = false
    }
    Sheets(sheet, state, viewModel, onOpenPrinter) { sheet = it }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.editor_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back))
                    }
                },
                actions = {
                    Button(
                        onClick = { sheet = Sheet.Print },
                        enabled = state.document.layers.isNotEmpty() && state.crop == null,
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_print), null, Modifier.padding(end = 8.dp))
                        Text(stringResource(R.string.print_button))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Page(state, viewModel, { sheet = Sheet.EditText }, Modifier.weight(1f).fillMaxWidth())
            if (sheet != Sheet.Print && state.printing) BackgroundPrint(state, viewModel)
            val crop = state.crop
            val layer = state.layer
            if (crop != null) {
                CropActions(crop, viewModel)
            } else {
                if (layer != null) {
                    if (adjusting && layer is ImageLayer) {
                        AdjustPanel(layer, viewModel) { adjusting = false }
                    } else {
                        LayerActions(layer, state, viewModel, { adjusting = true }) { sheet = Sheet.EditText }
                    }
                }
                Toolbar(state, viewModel) { sheet = it }
            }
            Spacer(Modifier.size(4.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Page(
    state: EditorUiState,
    viewModel: EditorViewModel,
    onEditText: () -> Unit,
    modifier: Modifier,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        val crop = state.crop
        val source = crop?.let { (state.document.layer(it.layer) as? ImageLayer)?.source }
        if (crop != null && source != null) {
            CropCanvas(crop, viewModel, source, Modifier.fillMaxSize())
        } else {
            EditorCanvas(state, viewModel, onEditText, Modifier.fillMaxSize())
        }
        if (state.busy) LoadingIndicator()
        if (state.loadFailed) {
            Text(
                stringResource(R.string.editor_load_failed),
                Modifier.align(Alignment.TopCenter),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** Undo and redo are always here. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Toolbar(
    state: EditorUiState,
    viewModel: EditorViewModel,
    onSheet: (Sheet) -> Unit,
) {
    val enabled = !state.printing
    HorizontalFloatingToolbar(expanded = true) {
        IconButton(onClick = viewModel::undo, enabled = enabled && state.history.canUndo) {
            Icon(painterResource(R.drawable.ic_undo), stringResource(R.string.editor_undo))
        }
        IconButton(onClick = viewModel::redo, enabled = enabled && state.history.canRedo) {
            Icon(painterResource(R.drawable.ic_redo), stringResource(R.string.editor_redo))
        }
        IconButton(onClick = { onSheet(Sheet.Source) }, enabled = enabled) {
            Icon(painterResource(R.drawable.ic_add), stringResource(R.string.collage_add))
        }
        IconButton(onClick = { onSheet(Sheet.Text) }, enabled = enabled) {
            Icon(painterResource(R.drawable.ic_title), stringResource(R.string.editor_add_text))
        }
        IconButton(onClick = { onSheet(Sheet.Layers) }) {
            Icon(painterResource(R.drawable.ic_layers), stringResource(R.string.editor_layers))
        }
        IconButton(onClick = { onSheet(Sheet.Background) }, enabled = enabled) {
            val name = stringResource(R.string.editor_background)
            Box(
                Modifier
                    .size(24.dp)
                    .background(Color(state.document.background), CircleShape)
                    .border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    .semantics { contentDescription = name },
            )
        }
        IconToggleButton(checked = state.snapping, onCheckedChange = { viewModel.toggleSnapping() }) {
            val tint = MaterialTheme.colorScheme.run { if (state.snapping) primary else outline }
            Icon(painterResource(R.drawable.ic_grid_on), stringResource(R.string.editor_snapping), tint = tint)
        }
    }
}

@Composable
private fun Sheets(
    sheet: Sheet,
    state: EditorUiState,
    viewModel: EditorViewModel,
    onOpenPrinter: () -> Unit,
    onSheet: (Sheet) -> Unit,
) {
    val gallery =
        rememberLauncherForActivityResult(PickMultipleVisualMedia(MAX_PICK)) { uris ->
            viewModel.add(uris.map { it.toString() })
        }
    val files =
        rememberLauncherForActivityResult(OpenMultipleDocuments()) { uris ->
            viewModel.add(uris.map { it.toString() })
        }
    val close = { onSheet(Sheet.None) }
    when (sheet) {
        Sheet.None -> {
            Unit
        }

        Sheet.Source -> {
            SourceSheet(onDismiss = close) { fromFiles ->
                if (fromFiles) {
                    files.launch(arrayOf(IMAGE_MIME))
                } else {
                    gallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                }
            }
        }

        Sheet.Text -> {
            val preview = { style: TextStyle -> viewModel.withText(state.history.present, null, style) }
            TextSheet(
                TextStyle(),
                viewModel.photos::typeface,
                viewModel.photos::bitmap,
                preview,
                viewModel::addText,
                close,
            )
        }

        Sheet.EditText -> {
            val layer = state.layer as? TextLayer
            if (layer != null) {
                val preview = { style: TextStyle -> viewModel.withText(state.history.present, layer.id, style) }
                TextSheet(layer.style, viewModel.photos::typeface, viewModel.photos::bitmap, preview, {
                    viewModel.setText(layer.id, it)
                }, close)
            }
        }

        Sheet.Layers -> {
            LayersSheet(state, viewModel, close)
        }

        Sheet.Background -> {
            BackgroundSheet(state.document.background, { color ->
                viewModel.edit { it.copy(background = color) }
            }, close)
        }

        Sheet.Print -> {
            if (state.printer != null) KeepConnected(state.connection, state.printing, viewModel::onStart)
            PrintSheet(state, viewModel, onOpenPrinter, close)
        }
    }
}

/** A job that keeps running after its print sheet was closed. */
@Composable
private fun BackgroundPrint(
    state: EditorUiState,
    viewModel: EditorViewModel,
) {
    PrintProgress(state.print, state.connection, state.copy, viewModel::stopCopies)
}
