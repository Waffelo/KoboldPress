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

private const val PERMISSION = Manifest.permission.BLUETOOTH_CONNECT

private fun hasPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED

/** The printer screen: pairing, the connection and everything the printer reports about itself. */
@Suppress("LongMethod") // registers the activity-result launchers and lifecycle effects in one place
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PrinterScreen(
    viewModel: PrinterViewModel,
    onBack: () -> Unit,
    onOpenLog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current
    var granted by remember { mutableStateOf(hasPermission(context)) }
    var askedAndDenied by remember { mutableStateOf(false) }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            granted = ok
            askedAndDenied = !ok
        }
    val associationLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            viewModel.onAssociationResult(result.resultCode, result.data)
        }
    val enableBluetoothLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) viewModel.onStart()
        }

    // Returning from the system settings page may have granted the permission.
    LifecycleStartEffect(Unit) {
        granted = hasPermission(context)
        onStopOrDispose { }
    }
    // The link is open (and polled) only while the screen is visible and allowed to use Bluetooth.
    // No address until the saved list is read: starting before that would connect, abort and connect again.
    val address = state.printer?.address
    LifecycleStartEffect(granted, address) {
        val start = granted && address != null
        if (start) viewModel.onStart()
        onStopOrDispose { viewModel.onHidden() }
    }
    LaunchedEffect(state.pendingAssociation) {
        state.pendingAssociation?.let {
            associationLauncher.launch(IntentSenderRequest.Builder(it).build())
            viewModel.associationLaunched()
        }
    }

    val openAppSettings = {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
        )
    }
    val openBluetoothSettings = { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
    var confirmForget by remember { mutableStateOf<String?>(null) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.printer_title)) },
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
        ) {
            if (state.storeCorrupt) {
                InfoCard(stringResource(R.string.printer_store_corrupt), isError = true) {
                    Button(
                        onClick = viewModel::resetSavedPrinters,
                    ) { Text(stringResource(R.string.printer_store_reset)) }
                }
            }
            PrinterBody(
                state = state,
                granted = granted,
                permanentlyDenied =
                    askedAndDenied && activity?.let { !it.shouldShowRequestPermissionRationale(PERMISSION) } == true,
                viewModel = viewModel,
                onAllow = { permissionLauncher.launch(PERMISSION) },
                onOpenAppSettings = openAppSettings,
                onOpenBluetoothSettings = openBluetoothSettings,
                onForget = { confirmForget = it },
                onEnableBluetooth = { enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
            )
            TextButton(onClick = onOpenLog) { Text(stringResource(R.string.printer_open_log)) }
        }
    }
    confirmForget?.let { target ->
        ForgetDialog(onConfirm = {
            confirmForget = null
            viewModel.forget(target)
        }, onDismiss = { confirmForget = null })
    }
}

@Composable
private fun ForgetDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.printer_forget_title)) },
        text = { Text(stringResource(R.string.printer_forget_body)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.printer_forget)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun InfoCard(
    text: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    isError: Boolean = false,
    actions: @Composable ColumnScope.() -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        modifier = modifier.fillMaxWidth(),
        colors =
            CardDefaults.cardColors(
                containerColor = if (isError) scheme.errorContainer else scheme.surfaceContainerHigh,
                contentColor = if (isError) scheme.onErrorContainer else scheme.onSurface,
            ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium)
            Text(text, style = MaterialTheme.typography.bodyMedium)
            actions()
        }
    }
}

@Composable
private fun PermissionCard(
    permanentlyDenied: Boolean,
    onAllow: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    InfoCard(
        title = stringResource(R.string.printer_perm_title),
        text =
            stringResource(
                if (permanentlyDenied) R.string.printer_perm_denied else R.string.printer_perm_rationale,
            ),
    ) {
        if (permanentlyDenied) {
            Button(onClick = onOpenSettings) { Text(stringResource(R.string.printer_perm_settings)) }
        } else {
            Button(onClick = onAllow) { Text(stringResource(R.string.printer_perm_allow)) }
        }
    }
}

@Composable
private fun EmptyState(
    state: PrinterUiState,
    onAdd: () -> Unit,
    onBluetoothSettings: () -> Unit,
) {
    InfoCard(
        title = stringResource(R.string.printer_empty_title),
        text = stringResource(R.string.printer_empty_body),
    ) {
        Icon(painterResource(R.drawable.ic_print), contentDescription = null, modifier = Modifier.size(32.dp))
        if (state.pairing) {
            Text(stringResource(R.string.printer_pairing), style = MaterialTheme.typography.labelLarge)
        }
        state.pairFailure?.let { failure ->
            Text(
                stringResource(
                    when (failure) {
                        PairFailure.Rejected -> R.string.printer_pair_rejected
                        PairFailure.TimedOut -> R.string.printer_pair_timeout
                        PairFailure.Failed -> R.string.printer_pair_failed
                    },
                ),
                color = MaterialTheme.colorScheme.error,
            )
        }
        Button(onClick = onAdd, enabled = !state.pairing) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.printer_add))
        }
        OutlinedButton(onClick = onBluetoothSettings) { Text(stringResource(R.string.printer_bt_settings)) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ColumnScope.StatusContent(
    state: PrinterUiState,
    name: String,
    address: String,
    onReconnect: () -> Unit,
    onDisconnect: () -> Unit,
    onAutoOff: (Int) -> Unit,
    onTestPattern: () -> Unit,
    onEnableBluetooth: () -> Unit,
) {
    Text(name, style = MaterialTheme.typography.headlineSmall)
    when (val connection = state.connection) {
        Connection.Connecting -> {
            LoadingIndicator(Modifier.align(Alignment.CenterHorizontally))
            Text(stringResource(R.string.printer_connecting), Modifier.align(Alignment.CenterHorizontally))
        }

        Connection.Disconnected -> {
            InfoCard(stringResource(R.string.printer_disconnected)) {
                Button(onClick = onReconnect) { Text(stringResource(R.string.printer_reconnect)) }
            }
        }

        is Connection.Failed -> {
            val bluetoothOff = connection.error == PrinterError.BluetoothOff
            InfoCard(
                title = if (bluetoothOff) stringResource(R.string.printer_bt_off_title) else null,
                text =
                    stringResource(
                        if (bluetoothOff) R.string.printer_bt_off_body else connection.error.messageRes(),
                    ),
                isError = true,
            ) {
                if (bluetoothOff) {
                    Button(onClick = onEnableBluetooth) { Text(stringResource(R.string.printer_bt_turn_on)) }
                } else {
                    Button(onClick = onReconnect) { Text(stringResource(R.string.printer_reconnect)) }
                }
            }
        }

        is Connection.Connected -> {
            ConnectedContent(connection.snapshot, address, state.autoOffFailed, onAutoOff)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onReconnect) { Text(stringResource(R.string.printer_refresh)) }
                OutlinedButton(onClick = onDisconnect) { Text(stringResource(R.string.printer_disconnect)) }
            }
            var confirmTest by remember { mutableStateOf(false) }
            OutlinedButton(onClick = { confirmTest = true }) { Text(stringResource(R.string.printer_test_pattern)) }
            if (confirmTest) {
                AlertDialog(
                    onDismissRequest = { confirmTest = false },
                    title = { Text(stringResource(R.string.printer_test_pattern)) },
                    text = { Text(stringResource(R.string.printer_test_pattern_warning)) },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmTest = false
                            onTestPattern()
                        }) { Text(stringResource(R.string.printer_test_pattern_print)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmTest = false }) { Text(stringResource(R.string.action_cancel)) }
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ColumnScope.PrinterBody(
    state: PrinterUiState,
    granted: Boolean,
    permanentlyDenied: Boolean,
    viewModel: PrinterViewModel,
    onAllow: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onForget: (String) -> Unit,
    onEnableBluetooth: () -> Unit,
) {
    when {
        !granted -> {
            PermissionCard(permanentlyDenied, onAllow, onOpenAppSettings)
        }

        !state.loaded -> {
            LoadingIndicator(Modifier.align(Alignment.CenterHorizontally))
        }

        state.printer == null -> {
            EmptyState(state, onAdd = viewModel::addPrinter, onBluetoothSettings = onOpenBluetoothSettings)
        }

        else -> {
            PaperCard(state.printer.sheetsLeft, viewModel::setSheets)
            StatusContent(
                state = state,
                name = state.printer.displayName,
                address = state.printer.address,
                onReconnect = viewModel::onStart,
                onDisconnect = viewModel::onStop,
                onAutoOff = viewModel::setAutoOff,
                onTestPattern = viewModel::printTestPattern,
                onEnableBluetooth = onEnableBluetooth,
            )
            SavedPrintersCard(
                printers = state.printers,
                defaultAddress = state.printer.address,
                adding = state.pairing,
                busy = state.busy,
                onAdd = viewModel::addPrinter,
                onSetDefault = viewModel::setDefault,
                onRename = viewModel::rename,
                onForget = onForget,
            )
        }
    }
}
