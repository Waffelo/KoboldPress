package net.waffelo.koboldpress.ui.jobs

import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import net.waffelo.koboldpress.R

/** How many queued sheets wait, and the way to them. */
class QueueLink(
    val waiting: Int,
    val open: () -> Unit,
)

val LocalQueueLink = compositionLocalOf<QueueLink?> { null }

@Composable
internal fun QueueButton(
    waiting: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalButton(onClick = onClick, modifier = modifier) {
        Text(
            if (waiting > 0) {
                pluralStringResource(R.plurals.queue_waiting_count, waiting, waiting)
            } else {
                stringResource(R.string.queue_title)
            },
        )
    }
}
