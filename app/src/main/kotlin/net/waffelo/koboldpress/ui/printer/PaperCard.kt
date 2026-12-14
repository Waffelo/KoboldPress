package net.waffelo.koboldpress.ui.printer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.waffelo.koboldpress.R

private val PACKS = listOf(10, 20, 50)

/** The paper count. The printer cannot say how many sheets it holds, so the user says what went in. */
@Composable
internal fun PaperCard(
    left: Int?,
    onSet: (Int?) -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.paper_title), style = MaterialTheme.typography.labelLarge)
            Text(
                if (left == null) {
                    stringResource(R.string.paper_untracked)
                } else {
                    pluralStringResource(R.plurals.paper_left, left, left)
                },
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(stringResource(R.string.paper_loaded))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PACKS.forEach { OutlinedButton(onClick = { onSet(it) }) { Text(it.toString()) } }
            }
            // For a part-used pack.
            if (left != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onSet(left - 1) }, enabled = left > 0) { Text("−1") }
                    OutlinedButton(onClick = { onSet(left + 1) }) { Text("+1") }
                    TextButton(onClick = { onSet(null) }) { Text(stringResource(R.string.paper_stop)) }
                }
            }
        }
    }
}
