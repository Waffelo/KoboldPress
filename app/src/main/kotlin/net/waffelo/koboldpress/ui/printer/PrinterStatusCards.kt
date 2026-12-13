package net.waffelo.koboldpress.ui.printer

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.printer.Connection
import net.waffelo.koboldpress.printer.PrinterError
import net.waffelo.koboldpress.protocol.CommandFrames
import net.waffelo.koboldpress.protocol.PowerState
import net.waffelo.koboldpress.protocol.PrinterSnapshot

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ConnectedContent(
    snapshot: PrinterSnapshot,
    address: String,
    autoOffFailed: Boolean,
    onAutoOff: (Int) -> Unit,
) {
    BatteryCard(snapshot.status.power)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            InfoRow(R.string.printer_paper, stringResource(snapshot.status.paperLabelRes()))
            InfoRow(R.string.printer_queue, stringResource(snapshot.status.queueStatus.labelRes()))
        }
    }
    AutoOffCard(snapshot.settings.autoOffMinutes, autoOffFailed, onAutoOff)
    DetailsCard(snapshot, address)
}

@Composable
private fun BatteryCard(power: PowerState) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.printer_battery), style = MaterialTheme.typography.labelLarge)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.printer_battery_percent, power.batteryPercent),
                    style = MaterialTheme.typography.displayMedium,
                )
                if (power.charging) {
                    Icon(
                        painterResource(R.drawable.ic_battery_charging_full),
                        contentDescription = stringResource(R.string.printer_charging),
                    )
                }
            }
            LinearWavyProgressIndicator(progress = { power.batteryPercent / 100f }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AutoOffCard(
    current: Int,
    failed: Boolean,
    onAutoOff: (Int) -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.printer_auto_off), style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                val choices = CommandFrames.AUTO_OFF_CHOICES
                choices.forEachIndexed { index, minutes ->
                    ToggleButton(
                        checked = current == minutes,
                        onCheckedChange = { if (it) onAutoOff(minutes) },
                        modifier = Modifier.semantics { role = Role.RadioButton },
                        shapes =
                            when (index) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                choices.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            },
                    ) {
                        Text(pluralStringResource(R.plurals.printer_auto_off_minutes, minutes, minutes))
                    }
                }
            }
            if (failed) {
                Text(
                    stringResource(R.string.printer_auto_off_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun DetailsCard(
    snapshot: PrinterSnapshot,
    address: String,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val settings = snapshot.settings
            val info = snapshot.info
            InfoRow(R.string.printer_info_firmware, settings.firmware)
            InfoRow(R.string.printer_info_tmd, settings.tmdVersion)
            InfoRow(R.string.printer_info_photos, settings.photosPrinted.toString())
            InfoRow(R.string.printer_info_model, info.model)
            InfoRow(R.string.printer_info_serial, info.serial)
            InfoRow(R.string.printer_info_colour, stringResource(info.bodyColour.labelRes()))
            InfoRow(R.string.printer_info_address, info.btAddress.ifBlank { address })
        }
    }
}

@Composable
private fun InfoRow(
    labelRes: Int,
    value: String,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(labelRes), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.widthIn(max = 220.dp), style = MaterialTheme.typography.bodyLarge)
    }
}
