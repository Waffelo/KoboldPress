package net.waffelo.koboldpress.ui.batch

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.scale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.document.editor.Photo
import net.waffelo.koboldpress.ui.jobs.JobScaffold

private const val SHEET_RATIO = 2f / 3f
private const val THUMB_SIDE = 320
private const val QUARTER = 90f
private const val COLUMNS = 3

/** @param onSubmitted the sheets are in the queue. */
@Composable
fun BatchScreen(
    viewModel: BatchViewModel,
    sheetsLeft: Int?,
    hasPrinter: Boolean,
    onBack: () -> Unit,
    onSubmitted: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val picker =
        rememberLauncherForActivityResult(PickMultipleVisualMedia(MAX_PHOTOS)) { uris ->
            viewModel.add(uris.map { it.toString() })
        }
    JobScaffold(R.string.feature_batch_print_title, onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.batch_add)) }
            if (state.loadFailed) {
                Text(stringResource(R.string.editor_load_failed), color = MaterialTheme.colorScheme.error)
            }
            LazyVerticalGrid(
                GridCells.Fixed(COLUMNS),
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.photos, key = { it.source }) { Sheet(it, viewModel, state.fill) }
            }
            Settings(state, viewModel)
            Submit(state, sheetsLeft, hasPrinter) { start ->
                viewModel.submit(start)
                onSubmitted()
            }
        }
    }
}

/** How the photo will sit on its sheet; a tap removes it. A landscape photo is turned, as on the print. */
@Composable
private fun Sheet(
    photo: Photo,
    viewModel: BatchViewModel,
    fill: Boolean,
) {
    val image by produceState<ImageBitmap?>(null, photo.source) {
        value = withContext(Dispatchers.Default) { thumbnail(viewModel.bitmap(photo)) }
    }
    val modifier = Modifier.aspectRatio(SHEET_RATIO).background(Color.White).clickable { viewModel.remove(photo) }
    val shown = image
    if (shown == null) {
        Box(modifier)
    } else {
        Image(
            shown,
            stringResource(R.string.queue_remove),
            modifier,
            contentScale = if (fill) ContentScale.Crop else ContentScale.Fit,
        )
    }
}

private fun thumbnail(full: Bitmap): ImageBitmap {
    val side = maxOf(full.width, full.height)
    val small = full.scale(full.width * THUMB_SIDE / side, full.height * THUMB_SIDE / side)
    if (small.width <= small.height) return small.asImageBitmap()
    val turn = Matrix().apply { postRotate(QUARTER) }
    return Bitmap.createBitmap(small, 0, 0, small.width, small.height, turn, true).asImageBitmap()
}

@Composable
private fun Settings(
    state: BatchUiState,
    viewModel: BatchViewModel,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(state.fill, { viewModel.setFill(true) }, { Text(stringResource(R.string.print_fill)) })
        FilterChip(!state.fill, { viewModel.setFill(false) }, { Text(stringResource(R.string.print_fit)) })
        Text(stringResource(R.string.print_autocorrect), Modifier.weight(1f))
        Switch(state.autoCorrect, viewModel::setAutoCorrect)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.print_copies))
        OutlinedButton({ viewModel.setCopies(state.copies - 1) }, enabled = state.copies > 1) { Text("−") }
        Text(state.copies.toString())
        OutlinedButton({ viewModel.setCopies(state.copies + 1) }) { Text("+") }
    }
}

@Composable
private fun Submit(
    state: BatchUiState,
    sheetsLeft: Int?,
    hasPrinter: Boolean,
    submit: (start: Boolean) -> Unit,
) {
    val sheets = state.sheets
    if (sheetsLeft != null) {
        // A warning, not a block: the count is the user's own and may be off.
        Text(
            pluralStringResource(R.plurals.paper_left, sheetsLeft, sheetsLeft),
            color =
                if (sheetsLeft < sheets) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
        )
    }
    val ready = sheets > 0 && !state.busy && hasPrinter
    if (!hasPrinter) Text(stringResource(R.string.print_no_printer))
    Button({ submit(true) }, Modifier.fillMaxWidth(), enabled = ready) {
        Text(pluralStringResource(R.plurals.batch_print_sheets, sheets, sheets))
    }
    OutlinedButton({ submit(false) }, Modifier.fillMaxWidth().padding(bottom = 8.dp), enabled = ready) {
        Text(stringResource(R.string.queue_add))
    }
}
