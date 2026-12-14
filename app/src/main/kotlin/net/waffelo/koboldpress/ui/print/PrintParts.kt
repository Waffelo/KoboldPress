package net.waffelo.koboldpress.ui.print

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleStartEffect
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.bluetooth.store.SavedPrinter
import net.waffelo.koboldpress.printer.Connection
import net.waffelo.koboldpress.printer.CopyProgress
import net.waffelo.koboldpress.protocol.PrintState
import net.waffelo.koboldpress.ui.printer.messageRes
import net.waffelo.koboldpress.ui.printer.paperLabelRes

internal const val IMAGE_MIME = "image/*"
private const val PERCENT = 100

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
    copy: CopyProgress?,
) {
    val full = Modifier.fillMaxWidth()
    if (copy != null && print != null) Text(stringResource(R.string.print_copy, copy.number, copy.total))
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
