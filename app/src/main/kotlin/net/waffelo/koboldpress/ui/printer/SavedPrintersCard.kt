package net.waffelo.koboldpress.ui.printer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.bluetooth.store.SavedPrinter

/** Every saved printer with make-default, rename and forget; the default one is marked. */
@Composable
internal fun SavedPrintersCard(
    printers: List<SavedPrinter>,
    defaultAddress: String?,
    adding: Boolean,
    busy: Boolean,
    onAdd: () -> Unit,
    onSetDefault: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onForget: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var renaming by remember { mutableStateOf<SavedPrinter?>(null) }
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.printer_saved_title), style = MaterialTheme.typography.titleMedium)
            printers.forEach { printer ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(printer.displayName, style = MaterialTheme.typography.bodyLarge)
                    if (printer.address == defaultAddress) {
                        Text(stringResource(R.string.printer_is_default), style = MaterialTheme.typography.labelMedium)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (printer.address != defaultAddress) {
                            TextButton(onClick = { onSetDefault(printer.address) }) {
                                Text(stringResource(R.string.printer_make_default))
                            }
                        }
                        TextButton(onClick = { renaming = printer }) { Text(stringResource(R.string.printer_rename)) }
                        TextButton(onClick = { onForget(printer.address) }) {
                            Text(stringResource(R.string.printer_forget))
                        }
                    }
                }
            }
            if (busy) Text(stringResource(R.string.printer_busy), color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = onAdd, enabled = !adding) { Text(stringResource(R.string.printer_add)) }
        }
    }
    renaming?.let { printer ->
        RenameDialog(
            initial = printer.nickname.orEmpty(),
            hint = printer.name,
            onConfirm = {
                onRename(printer.address, it)
                renaming = null
            },
            onDismiss = { renaming = null },
        )
    }
}

@Composable
private fun RenameDialog(
    initial: String,
    hint: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.printer_rename)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(MAX_NICKNAME) },
                singleLine = true,
                placeholder = { Text(hint) },
            )
        },
        confirmButton = { Button(onClick = { onConfirm(text) }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

private const val MAX_NICKNAME = 30
