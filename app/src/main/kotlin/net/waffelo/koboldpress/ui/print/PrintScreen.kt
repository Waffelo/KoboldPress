package net.waffelo.koboldpress.ui.print

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.bluetooth.store.SavedPrinter
import net.waffelo.koboldpress.printer.Connection
import net.waffelo.koboldpress.protocol.PrintState
import net.waffelo.koboldpress.render.FitMode
import net.waffelo.koboldpress.ui.printer.messageRes
import net.waffelo.koboldpress.ui.printer.paperLabelRes

private const val SHEET_RATIO = 2f / 3f
private const val PERCENT = 100
internal const val IMAGE_MIME = "image/*"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PrintScreen(
    viewModel: PrintViewModel,
    onBack: () -> Unit,
    onOpenPrinter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val picker =
        rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let { viewModel.pick(it.toString()) } }
    val pick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
    val files = rememberLauncherForActivityResult(OpenDocument()) { uri -> uri?.let { viewModel.pick(it.toString()) } }
    val pickFile = { files.launch(arrayOf(IMAGE_MIME)) }
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!asked && state.photo == null) {
            asked = true
            pick()
        }
    }
    ConnectWhileStarted(state.printer?.address, viewModel::onStart, viewModel::onStop)
    KeepScreenOn(state.printing)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.print_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Preview(state)
            Options(state, viewModel, pick, pickFile)
            PrinterLine(state.printer, state.connection, onOpenPrinter)
            PrintProgress(state.print, state.connection)
            Button(onClick = viewModel::print, enabled = state.canPrint, modifier = Modifier.fillMaxWidth()) {
                Icon(painterResource(R.drawable.ic_print), null, Modifier.padding(end = 8.dp))
                Text(stringResource(R.string.print_button))
            }
        }
    }
}

/** The printer link is open while a screen that prints is visible. */
@Composable
internal fun ConnectWhileStarted(
    address: String?,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    LifecycleStartEffect(address) {
        if (address != null) onStart()
        onStopOrDispose { if (address != null) onStop() }
    }
}

@Composable
internal fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(on) {
        view.keepScreenOn = on
        onDispose { view.keepScreenOn = false }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Preview(state: PrintUiState) {
    Box(Modifier.height(420.dp).aspectRatio(SHEET_RATIO), contentAlignment = Alignment.Center) {
        val page = state.preview
        if (page != null) {
            val image =
                remember(page) {
                    Bitmap.createBitmap(page.argb, page.width, page.height, Bitmap.Config.ARGB_8888).asImageBitmap()
                }
            Image(image, stringResource(R.string.print_preview), Modifier.fillMaxSize())
        }
        if (state.busy) LoadingIndicator()
        if (state.loadFailed) Text(stringResource(R.string.print_load_failed), color = MaterialTheme.colorScheme.error)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Options(
    state: PrintUiState,
    viewModel: PrintViewModel,
    onPick: () -> Unit,
    onPickFile: () -> Unit,
) {
    val enabled = !state.printing
    Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        FitMode.entries.forEachIndexed { index, mode ->
            ToggleButton(
                checked = state.mode == mode,
                onCheckedChange = { viewModel.setMode(mode) },
                enabled = enabled,
                shapes =
                    if (index == 0) {
                        ButtonGroupDefaults.connectedLeadingButtonShapes()
                    } else {
                        ButtonGroupDefaults.connectedTrailingButtonShapes()
                    },
                modifier = Modifier.semantics { role = Role.RadioButton },
            ) {
                Text(stringResource(if (mode == FitMode.Fill) R.string.print_fill else R.string.print_fit))
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = viewModel::rotate, enabled = enabled && state.photo != null) {
            Text(stringResource(R.string.print_rotate))
        }
        OutlinedButton(onClick = onPick, enabled = enabled) {
            Text(stringResource(R.string.print_choose_photo))
        }
        OutlinedButton(onClick = onPickFile, enabled = enabled) {
            Text(stringResource(R.string.import_files))
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.print_autocorrect))
        Switch(checked = state.autoCorrect, onCheckedChange = viewModel::setAutoCorrect, enabled = enabled)
    }
}

@Composable
internal fun PrinterLine(
    printer: SavedPrinter?,
    connection: Connection,
    onOpenPrinter: () -> Unit,
) {
    val text =
        if (printer == null) {
            stringResource(R.string.print_no_printer)
        } else {
            when (connection) {
                Connection.Disconnected -> {
                    printer.name
                }

                Connection.Connecting -> {
                    stringResource(R.string.printer_connecting)
                }

                is Connection.Failed -> {
                    stringResource(connection.error.messageRes())
                }

                is Connection.Connected -> {
                    val status = connection.snapshot.status
                    val battery = stringResource(R.string.printer_battery_percent, status.power.batteryPercent)
                    "${printer.name} · $battery · ${stringResource(status.paperLabelRes())}"
                }
            }
        }
    Text(text, style = MaterialTheme.typography.bodyMedium)
    if (printer == null || connection is Connection.Failed) {
        OutlinedButton(onClick = onOpenPrinter) { Text(stringResource(R.string.printer_title)) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PrintProgress(
    print: PrintState?,
    connection: Connection,
) {
    val full = Modifier.fillMaxWidth()
    when (print) {
        null -> {
            Unit
        }

        PrintState.Checking -> {
            LinearWavyProgressIndicator(full)
            Text(stringResource(R.string.print_checking))
        }

        is PrintState.Sending -> {
            val fraction = print.sentBytes.toFloat() / print.totalBytes
            LinearWavyProgressIndicator(progress = { fraction }, modifier = full)
            Text(stringResource(R.string.print_sending, (fraction * PERCENT).toInt()))
            Text(stringResource(R.string.print_no_cancel), style = MaterialTheme.typography.bodySmall)
        }

        is PrintState.Printing -> {
            LinearWavyProgressIndicator(progress = { print.percent / PERCENT.toFloat() }, modifier = full)
            Text(stringResource(R.string.print_printing))
        }

        PrintState.Done -> {
            Text(stringResource(R.string.print_done))
        }

        is PrintState.Failed -> {
            val color = MaterialTheme.colorScheme.error
            Text(stringResource(print.reason.messageRes(connection)), color = color)
            if (print.sheetMayBeUsed) Text(stringResource(R.string.print_sheet_maybe_used), color = color)
        }
    }
}
