package net.waffelo.koboldpress.ui.sticker

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.document.PageSize
import net.waffelo.koboldpress.document.sticker.Arc
import net.waffelo.koboldpress.protocol.PrintState
import net.waffelo.koboldpress.ui.components.SourceSheet
import net.waffelo.koboldpress.ui.print.ConnectWhileStarted
import net.waffelo.koboldpress.ui.print.IMAGE_MIME
import net.waffelo.koboldpress.ui.print.KeepConnected
import net.waffelo.koboldpress.ui.print.KeepScreenOn
import net.waffelo.koboldpress.ui.print.PrintButton
import net.waffelo.koboldpress.ui.print.PrintProgress
import net.waffelo.koboldpress.ui.print.PrinterLine

private const val SHEET_RATIO = PageSize.WIDTH_MM.toFloat() / PageSize.HEIGHT_MM.toFloat()
private const val MAX_TEXT = 40

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StickerScreen(
    viewModel: StickerViewModel,
    onBack: () -> Unit,
    onOpenPrinter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var choosing by rememberSaveable { mutableStateOf(false) }
    val gallery =
        rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let { viewModel.pick(it.toString()) } }
    val files = rememberLauncherForActivityResult(OpenDocument()) { uri -> uri?.let { viewModel.pick(it.toString()) } }
    if (choosing) {
        SourceSheet(onDismiss = { choosing = false }) { fromFiles ->
            if (fromFiles) {
                files.launch(
                    arrayOf(IMAGE_MIME),
                )
            } else {
                gallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
            }
        }
    }
    ConnectWhileStarted(state.printer?.address, viewModel::onStart)
    if (state.printer != null) KeepConnected(state.connection, state.printing, viewModel::onStart)
    KeepScreenOn(state.printing)
    Scaffold(
        modifier = modifier,
        topBar = { StickerTopBar(onBack) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            StickerPreview(
                state,
                viewModel.typeface(),
                stringResource(R.string.print_preview),
                viewModel::select,
                { choosing = true },
                viewModel::resetFraming,
                viewModel::transform,
                Modifier.height(420.dp).aspectRatio(SHEET_RATIO),
            )
            Text(stringResource(R.string.sticker_hint), style = MaterialTheme.typography.bodySmall)
            if (state.loadFailed) {
                Text(
                    stringResource(R.string.editor_load_failed),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            FaceControls(state, viewModel) { choosing = true }
            OffsetControls(state, viewModel)
            PrintSection(state, viewModel, onOpenPrinter)
        }
    }
}

@Composable
private fun ColumnScope.FaceControls(
    state: StickerUiState,
    viewModel: StickerViewModel,
    onChoosePhoto: () -> Unit,
) {
    val face = state.face
    Text(stringResource(R.string.sticker_circle, state.selected + 1), style = MaterialTheme.typography.titleSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onChoosePhoto,
            enabled = !state.busy && !state.printing,
        ) { Text(stringResource(R.string.poster_pick)) }
        OutlinedButton(viewModel::turn, enabled = face.photo != null && !state.printing) {
            Text(stringResource(R.string.sticker_turn))
        }
    }
    OutlinedButton(viewModel::useOnBoth, enabled = !state.printing) { Text(stringResource(R.string.sticker_use_both)) }
    OutlinedTextField(
        face.text,
        { text -> viewModel.edit { it.copy(text = text.take(MAX_TEXT)) } },
        Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.sticker_text)) },
        singleLine = true,
        enabled = !state.printing,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(face.arc == Arc.Top, {
            viewModel.edit { it.copy(arc = Arc.Top) }
        }, { Text(stringResource(R.string.sticker_arc_top)) })
        FilterChip(face.arc == Arc.Bottom, {
            viewModel.edit { it.copy(arc = Arc.Bottom) }
        }, { Text(stringResource(R.string.sticker_arc_bottom)) })
        FilterChip(face.light, {
            viewModel.edit { it.copy(light = true) }
        }, { Text(stringResource(R.string.sticker_text_light)) })
        FilterChip(!face.light, {
            viewModel.edit { it.copy(light = false) }
        }, { Text(stringResource(R.string.sticker_text_dark)) })
    }
}

@Composable
private fun ColumnScope.OffsetControls(
    state: StickerUiState,
    viewModel: StickerViewModel,
) {
    var confirm by remember { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf(false) }
    // Rarely needed, so it stays folded until asked for.
    TextButton({ open = !open }) {
        Text(stringResource(R.string.sticker_offset_title), style = MaterialTheme.typography.titleSmall)
    }
    if (!open) return
    Text(stringResource(R.string.sticker_offset_hint), style = MaterialTheme.typography.bodySmall)
    OffsetRow(R.string.sticker_offset_x, state.offsetX, state.printer != null) { viewModel.nudge(it, 0) }
    OffsetRow(R.string.sticker_offset_y, state.offsetY, state.printer != null) { viewModel.nudge(0, it) }
    OutlinedButton({ confirm = true }, enabled = state.printer != null && !state.printing) {
        Text(stringResource(R.string.sticker_calibrate))
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.sticker_calibrate_title)) },
            text = { Text(stringResource(R.string.sticker_calibrate_message)) },
            confirmButton = {
                TextButton({
                    confirm = false
                    viewModel.printCalibration()
                }) { Text(stringResource(R.string.sticker_calibrate)) }
            },
            dismissButton = { TextButton({ confirm = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun OffsetRow(
    label: Int,
    value: Float,
    enabled: Boolean,
    nudge: (tenths: Int) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(label), Modifier.padding(end = 8.dp))
        OutlinedButton({ nudge(-1) }, enabled = enabled) { Text("−") }
        Text(stringResource(R.string.sticker_offset_value, value))
        OutlinedButton({ nudge(1) }, enabled = enabled) { Text("+") }
    }
}

@Composable
private fun ColumnScope.PrintSection(
    state: StickerUiState,
    viewModel: StickerViewModel,
    onOpenPrinter: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.print_autocorrect))
        Switch(state.autoCorrect, viewModel::setAutoCorrect, enabled = !state.printing)
    }
    PrinterLine(state.printer, state.connection, onOpenPrinter)
    PrintProgress(state.print, state.connection, state.copy, viewModel::stopCopies)
    if (state.sticker.isEmpty) Text(stringResource(R.string.sticker_empty))
    PrintButton(
        state.canPrint,
        state.print == PrintState.Done,
        state.printer?.sheetsLeft,
        viewModel::print,
        !state.sticker.isEmpty && !state.busy && state.printer != null,
        viewModel::addToQueue,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StickerTopBar(onBack: () -> Unit) {
    TopAppBar(
        title = { Text(stringResource(R.string.feature_round_sticker_title)) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back))
            }
        },
    )
}
