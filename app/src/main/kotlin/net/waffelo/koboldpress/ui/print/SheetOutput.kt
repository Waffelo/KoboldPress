package net.waffelo.koboldpress.ui.print

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.document.raster.Raster
import net.waffelo.koboldpress.ui.jobs.LocalQueueLink
import net.waffelo.koboldpress.ui.jobs.QueueButton
import net.waffelo.koboldpress.ui.printer.LocalPrinterChoice
import net.waffelo.koboldpress.ui.printer.PrinterChoiceRow
import java.io.File
import java.io.IOException

private const val MAX_COPIES = 10
private const val JPEG_QUALITY = 95
private const val NAME = "koboldpress"

/** Print with a number of copies. The count goes back to one after each print: a copy costs a sheet. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PrintButton(
    enabled: Boolean,
    /** The same sheet has just printed. */
    again: Boolean,
    /** Sheets left in the pack, or null if not counted. */
    sheetsLeft: Int?,
    onPrint: (copies: Int) -> Unit,
    /** The sheet can be queued, even while another one prints. */
    canQueue: Boolean,
    onQueue: (copies: Int) -> Unit,
) {
    var copies by rememberSaveable { mutableIntStateOf(1) }
    PrinterChoiceRow(LocalPrinterChoice.current)
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.print_copies))
        OutlinedButton(onClick = { copies-- }, enabled = copies > 1) { Text("−") }
        Text(copies.toString())
        OutlinedButton(onClick = { copies++ }, enabled = copies < MAX_COPIES) { Text("+") }
    }
    if (sheetsLeft != null) {
        // A warning, not a block: the count is the user's own and may be off.
        val short = sheetsLeft < copies
        Text(
            pluralStringResource(R.plurals.paper_left, sheetsLeft, sheetsLeft),
            color = if (short) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    val queue = LocalQueueLink.current
    val saving = queue?.saving == true
    SplitButtonLayout(
        leadingButton = {
            SplitButtonDefaults.LeadingButton(
                onClick = {
                    onPrint(copies)
                    copies = 1
                },
                enabled = enabled,
            ) {
                Icon(painterResource(R.drawable.ic_print), null, Modifier.padding(end = 8.dp))
                if (again && copies == 1) {
                    Text(stringResource(R.string.print_again), fontWeight = FontWeight.Bold)
                } else {
                    Text(pluralStringResource(R.plurals.print_button_copies, copies, copies))
                }
            }
        },
        trailingButton = {
            SplitButtonDefaults.TrailingButton(
                onClick = {
                    onQueue(copies)
                    copies = 1
                },
                enabled = canQueue && !saving,
            ) {
                Text(stringResource(if (saving) R.string.queue_saving else R.string.queue_add))
            }
        },
    )
    if (queue != null && queue.waiting > 0) QueueButton(queue.waiting, queue.open)
}

/** Saves or shares the sheet as it would print. [page] may block. */
@Composable
internal fun ExportButtons(
    enabled: Boolean,
    page: () -> Raster,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun run(block: () -> Unit) {
        scope.launch {
            val done = withContext(Dispatchers.Default) { runCatching(block) }
            if (done.isFailure) Toast.makeText(context, R.string.export_failed, Toast.LENGTH_LONG).show()
        }
    }

    fun save(format: Bitmap.CompressFormat): (Uri?) -> Unit =
        { uri -> if (uri != null) run { context.write(uri, page(), format) } }
    val png = rememberLauncherForActivityResult(CreateDocument("image/png"), save(Bitmap.CompressFormat.PNG))
    val jpeg = rememberLauncherForActivityResult(CreateDocument("image/jpeg"), save(Bitmap.CompressFormat.JPEG))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { png.launch("$NAME.png") }, enabled = enabled) {
            Text(stringResource(R.string.export_png))
        }
        OutlinedButton(onClick = { jpeg.launch("$NAME.jpg") }, enabled = enabled) {
            Text(stringResource(R.string.export_jpeg))
        }
        OutlinedButton(onClick = { run { context.share(page()) } }, enabled = enabled) {
            Text(stringResource(R.string.export_share))
        }
    }
}

private fun Context.write(
    uri: Uri,
    page: Raster,
    format: Bitmap.CompressFormat,
) {
    val bitmap = Bitmap.createBitmap(page.argb, page.width, page.height, Bitmap.Config.ARGB_8888)
    val out = contentResolver.openOutputStream(uri, "wt") ?: throw IOException("No stream for $uri")
    out.use { if (!bitmap.compress(format, JPEG_QUALITY, it)) throw IOException("Cannot write the image") }
}

private fun Context.share(page: Raster) {
    val file = File(cacheDir, "share").apply { mkdirs() }.resolve("$NAME.png")
    write(Uri.fromFile(file), page, Bitmap.CompressFormat.PNG)
    val uri = FileProvider.getUriForFile(this, "$packageName.share", file)
    val send =
        Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
