package net.waffelo.koboldpress.ui.jobs

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.printer.Connection
import net.waffelo.koboldpress.printer.JobStatus
import net.waffelo.koboldpress.printer.PrintJob
import net.waffelo.koboldpress.printer.PrintQueue
import net.waffelo.koboldpress.protocol.PrintState
import net.waffelo.koboldpress.ui.print.ExportButtons
import net.waffelo.koboldpress.ui.print.PrintProgress

private val Limits = listOf(50, 200, 0)

/** Every printed sheet, newest first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    queue: PrintQueue,
    connection: Connection,
    onBack: () -> Unit,
) {
    val index by queue.store.index.collectAsStateWithLifecycle()
    val print by queue.state.collectAsStateWithLifecycle()
    val copy by queue.copy.collectAsStateWithLifecycle()
    val running by queue.running.collectAsStateWithLifecycle()
    val sheets = index.jobs.filter { it.status == JobStatus.Done }.sortedByDescending { it.printed }
    var open by rememberSaveable { mutableStateOf<Long?>(null) }
    JobScaffold(
        R.string.feature_history_title,
        onBack,
        actions = { HistoryMenu(queue, index.limit, sheets.isNotEmpty()) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            // A finished print needs no message here.
            PrintProgress(print.takeIf { it != PrintState.Done }, connection, copy, queue::stop)
            if (sheets.isEmpty()) Text(stringResource(R.string.history_empty))
            LazyColumn(Modifier.weight(1f)) {
                items(sheets, key = { it.id }) { SheetRow(it, queue) { open = it.id } }
            }
        }
    }
    val job = sheets.firstOrNull { it.id == open } ?: return
    var deleting by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = { open = null },
        // Half open would hide export and delete.
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        val file = queue.store.file(job.id)
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Thumbnail(file, Modifier.height(320.dp))
            Button(
                onClick = {
                    queue.printNow(1, job.mode) { file.readBytes() }
                    open = null
                },
                enabled = !running,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.history_reprint)) }
            Row { ExportButtons(true) { uprightPage(file) } }
            TextButton(onClick = { deleting = true }) { Text(stringResource(R.string.history_delete)) }
        }
    }
    if (deleting) {
        Confirm(
            R.string.history_delete_confirm,
            R.string.history_delete,
            onConfirm = {
                queue.remove(job.id)
                open = null
            },
            onDismiss = { deleting = false },
        )
    }
}

@Composable
private fun Confirm(
    question: Int,
    action: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(stringResource(question)) },
        confirmButton = {
            TextButton(onClick = {
                onConfirm()
                onDismiss()
            }) { Text(stringResource(action)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.history_cancel)) } },
    )
}

@Composable
private fun SheetRow(
    job: PrintJob,
    queue: PrintQueue,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val date =
        remember(job.printed) {
            DateUtils.formatDateTime(
                context,
                job.printed ?: job.created,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME,
            )
        }
    val mode =
        stringResource(
            when (job.mode) {
                "Collage" -> R.string.feature_collage_title
                "Batch" -> R.string.feature_batch_print_title
                "Poster" -> R.string.feature_poster_title
                else -> R.string.feature_print_title
            },
        )
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { Thumbnail(queue.store.file(job.id), Modifier.width(48.dp)) },
        headlineContent = { Text(date) },
        supportingContent = { Text(listOfNotNull(mode, job.printer).joinToString(" · ")) },
    )
}

/** How many sheets to keep, and clearing them all. */
@Composable
private fun HistoryMenu(
    queue: PrintQueue,
    limit: Int,
    any: Boolean,
) {
    var expanded by remember { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { expanded = true }) { Text(stringResource(R.string.history_options)) }
    DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
        Limits.forEach { choice ->
            val label =
                if (choice == 0) {
                    stringResource(R.string.history_keep_all)
                } else {
                    stringResource(R.string.history_keep_last, choice)
                }
            DropdownMenuItem(
                text = { Text(if (choice == limit) "✓ $label" else label) },
                onClick = {
                    queue.store.setLimit(choice)
                    expanded = false
                },
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.history_clear)) },
            enabled = any,
            onClick = {
                expanded = false
                confirm = true
            },
        )
    }
    if (confirm) {
        Confirm(
            R.string.history_clear_confirm,
            R.string.history_clear,
            onConfirm = { queue.store.remove { it.status == JobStatus.Done } },
            onDismiss = { confirm = false },
        )
    }
}
