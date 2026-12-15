package net.waffelo.koboldpress.ui.jobs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.printer.Connection
import net.waffelo.koboldpress.printer.JobStatus
import net.waffelo.koboldpress.printer.PrintJob
import net.waffelo.koboldpress.printer.PrintQueue
import net.waffelo.koboldpress.protocol.PrintState
import net.waffelo.koboldpress.ui.print.PrintProgress

/** The sheets still to print, oldest first. */
@Composable
fun QueueScreen(
    queue: PrintQueue,
    connection: Connection,
    onBack: () -> Unit,
) {
    val index by queue.store.index.collectAsStateWithLifecycle()
    val paused by queue.paused.collectAsStateWithLifecycle()
    val running by queue.running.collectAsStateWithLifecycle()
    val print by queue.state.collectAsStateWithLifecycle()
    val copy by queue.copy.collectAsStateWithLifecycle()
    val jobs = index.jobs.filter { it.status != JobStatus.Done }
    JobScaffold(R.string.queue_title, onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // A finished print needs no message here.
            PrintProgress(print.takeIf { it != PrintState.Done }, connection, copy, queue::stop)
            if (jobs.isEmpty()) {
                Text(stringResource(R.string.queue_empty))
            } else if (paused || !running) {
                Button(
                    onClick = queue::resume,
                    enabled = jobs.any { it.status == JobStatus.Waiting },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.queue_start)) }
            } else {
                Button(onClick = queue::pause, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.queue_pause))
                }
            }
            LazyColumn(Modifier.weight(1f)) {
                items(jobs, key = { it.id }) { JobRow(it, queue) }
            }
        }
    }
}

@Composable
private fun JobRow(
    job: PrintJob,
    queue: PrintQueue,
) {
    val status =
        when (job.status) {
            JobStatus.Printing -> R.string.print_printing
            JobStatus.Failed -> R.string.queue_failed
            else -> R.string.queue_waiting
        }
    ListItem(
        leadingContent = { Thumbnail(queue.store.file(job.id), Modifier.width(48.dp)) },
        headlineContent = {
            val color =
                if (job.status == JobStatus.Failed) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            Text(stringResource(status), color = color)
        },
        trailingContent = {
            if (job.status != JobStatus.Printing) {
                Row {
                    if (job.status == JobStatus.Failed) {
                        TextButton(onClick = { queue.retry(job.id) }) { Text(stringResource(R.string.queue_retry)) }
                    }
                    TextButton(onClick = { queue.remove(job.id) }) { Text(stringResource(R.string.queue_remove)) }
                }
            }
        },
    )
}
