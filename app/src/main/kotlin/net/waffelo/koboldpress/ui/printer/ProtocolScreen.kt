package net.waffelo.koboldpress.ui.printer

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.printer.ProtocolLog

/** The frames exchanged with the printer, newest at the bottom, with text export. Image bytes are not logged. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProtocolScreen(
    log: ProtocolLog,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val entries by log.entries.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    LaunchedEffect(entries.size) { if (entries.isNotEmpty()) listState.scrollToItem(entries.lastIndex) }
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.protocol_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back))
                    }
                },
                actions = {
                    TextButton(
                        enabled = entries.isNotEmpty(),
                        onClick = {
                            val send =
                                Intent(Intent.ACTION_SEND)
                                    .setType("text/plain")
                                    .putExtra(Intent.EXTRA_TEXT, log.text())
                            context.startActivity(Intent.createChooser(send, null))
                        },
                    ) { Text(stringResource(R.string.protocol_share)) }
                    TextButton(enabled = entries.isNotEmpty(), onClick = log::clear) {
                        Text(stringResource(R.string.protocol_clear))
                    }
                },
            )
        },
    ) { padding ->
        if (entries.isEmpty()) {
            Text(stringResource(R.string.protocol_empty), Modifier.padding(padding).padding(16.dp))
        } else {
            LazyColumn(
                Modifier.padding(padding).fillMaxSize().padding(horizontal = 12.dp),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(entries) {
                    Text(it.text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
