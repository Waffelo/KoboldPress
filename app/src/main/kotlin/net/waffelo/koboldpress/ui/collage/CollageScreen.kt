package net.waffelo.koboldpress.ui.collage

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconToggleButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.document.PageSize
import net.waffelo.koboldpress.document.collage.Collage
import net.waffelo.koboldpress.document.collage.Layout
import net.waffelo.koboldpress.document.collage.layouts
import net.waffelo.koboldpress.document.collage.slots
import net.waffelo.koboldpress.protocol.PrintState
import net.waffelo.koboldpress.ui.components.SourceSheet
import net.waffelo.koboldpress.ui.print.ConnectWhileStarted
import net.waffelo.koboldpress.ui.print.ExportButtons
import net.waffelo.koboldpress.ui.print.IMAGE_MIME
import net.waffelo.koboldpress.ui.print.KeepConnected
import net.waffelo.koboldpress.ui.print.KeepScreenOn
import net.waffelo.koboldpress.ui.print.PrintAnimation
import net.waffelo.koboldpress.ui.print.PrintButton
import net.waffelo.koboldpress.ui.print.PrintProgress
import net.waffelo.koboldpress.ui.print.PrinterLine
import net.waffelo.koboldpress.ui.print.animationsOn

private val ANIMATION_HEIGHT = 320.dp
private const val SHEET_RATIO = 2f / 3f
private const val THUMB_GAP = 3f
private const val ADD_PHOTOS = -1
private const val CLOSED = -2

/** Gap choices in millimetres. */
private val GAPS =
    listOf(
        0f to R.string.collage_gap_none,
        0.75f to R.string.collage_gap_thin,
        1.5f to R.string.collage_gap_medium,
        3f to R.string.collage_gap_wide,
    )

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CollageScreen(
    viewModel: CollageViewModel,
    onBack: () -> Unit,
    onOpenPrinter: () -> Unit,
    onEdit: (Collage<CollagePhoto>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pickers = rememberPickers(viewModel)
    // What the source sheet is open for: a slot, ADD_PHOTOS, or CLOSED.
    var choosing by rememberSaveable { mutableIntStateOf(CLOSED) }
    if (choosing != CLOSED) {
        val slot = choosing
        SourceSheet(onDismiss = { choosing = CLOSED }) { fromFiles ->
            if (slot == ADD_PHOTOS) pickers.many(fromFiles) else pickers.one(slot, fromFiles)
        }
    }
    ConnectWhileStarted(state.printer?.address, viewModel::onStart)
    if (state.printer != null) KeepConnected(state.connection, state.printing, viewModel::onStart)
    KeepScreenOn(state.printing)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.feature_collage_title)) },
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
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CountPicker(state, viewModel)
            LayoutPicker(state, viewModel)
            CollagePage(state, viewModel, { choosing = it }, Modifier.height(420.dp).aspectRatio(SHEET_RATIO))
            if (state.busy) LoadingIndicator()
            if (state.loadFailed) {
                Text(stringResource(R.string.collage_load_failed), color = MaterialTheme.colorScheme.error)
            }
            Actions(state, viewModel) { choosing = it }
            Text(stringResource(R.string.collage_hint), style = MaterialTheme.typography.bodySmall)
            OutlinedButton(
                onClick = { onEdit(state.collage) },
                enabled = !state.busy && !state.printing && state.collage.shown.any { it.photo != null },
            ) { Text(stringResource(R.string.collage_edit)) }
            Options(state, viewModel)
            PrintSection(state, viewModel, onOpenPrinter)
        }
    }
}

/** The printer, the progress of a job and the ways to get the sheet out. */
@Composable
private fun ColumnScope.PrintSection(
    state: CollageUiState,
    viewModel: CollageViewModel,
    onOpenPrinter: () -> Unit,
) {
    PrinterLine(state.printer, state.connection, onOpenPrinter)
    PrintPicture(state, viewModel)
    PrintProgress(state.print, state.connection, state.copy, viewModel::stopCopies)
    if (!state.complete) Text(stringResource(R.string.collage_incomplete))
    PrintButton(
        state.canPrint && !state.printing,
        state.print == PrintState.Done,
        state.printer?.sheetsLeft,
        viewModel::print,
        state.complete && !state.busy && state.printer != null,
        viewModel::addToQueue,
    )
    ExportButtons(state.complete && !state.busy) { viewModel.page() }
}

/** The system pickers: [many] adds photos, [one] puts a photo into a slot. */
private class Pickers(
    val many: (fromFiles: Boolean) -> Unit,
    val one: (slot: Int, fromFiles: Boolean) -> Unit,
)

@Composable
private fun rememberPickers(viewModel: CollageViewModel): Pickers {
    // The slot the single picker was opened for; saveable, as the picker may recreate the activity.
    var target by rememberSaveable { mutableIntStateOf(0) }
    val gallery =
        rememberLauncherForActivityResult(PickMultipleVisualMedia(Collage.MAX)) { uris ->
            viewModel.add(uris.map { it.toString() })
        }
    val files =
        rememberLauncherForActivityResult(OpenMultipleDocuments()) { uris ->
            viewModel.add(uris.map { it.toString() })
        }
    val oneFromGallery =
        rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
            uri?.let { viewModel.replace(target, it.toString()) }
        }
    val oneFromFiles =
        rememberLauncherForActivityResult(OpenDocument()) { uri ->
            uri?.let { viewModel.replace(target, it.toString()) }
        }
    val images = PickVisualMediaRequest(PickVisualMedia.ImageOnly)
    return Pickers(
        many = { if (it) files.launch(arrayOf(IMAGE_MIME)) else gallery.launch(images) },
        one = { slot, fromFiles ->
            target = slot
            if (fromFiles) oneFromFiles.launch(arrayOf(IMAGE_MIME)) else oneFromGallery.launch(images)
        },
    )
}

@Composable
private fun CountPicker(
    state: CollageUiState,
    viewModel: CollageViewModel,
) {
    Text(stringResource(R.string.collage_photos), style = MaterialTheme.typography.titleSmall)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (count in Collage.MIN..Collage.MAX) {
            FilterChip(
                selected = state.collage.count == count,
                onClick = { viewModel.edit { it.withCount(count) } },
                label = { Text(count.toString()) },
                enabled = !state.printing,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LayoutPicker(
    state: CollageUiState,
    viewModel: CollageViewModel,
) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        layouts(state.collage.count).forEachIndexed { index, layout ->
            val label = stringResource(R.string.collage_layout, index + 1)
            OutlinedIconToggleButton(
                checked = state.collage.layoutIndex == index,
                onCheckedChange = { viewModel.edit { it.withLayout(index) } },
                enabled = !state.printing,
                modifier = Modifier.size(56.dp, 72.dp).semantics { contentDescription = label },
            ) {
                Thumbnail(layout)
            }
        }
    }
}

@Composable
private fun Thumbnail(layout: Layout) {
    val color = LocalContentColor.current
    Canvas(Modifier.size(32.dp, 48.dp)) {
        val scale = size.width / PageSize.WIDTH_MM.toFloat()
        layout.slots(THUMB_GAP).forEach {
            drawRect(color, Offset(it.x * scale, it.y * scale), Size(it.width * scale, it.height * scale))
        }
    }
}

/** One row under the sheet: adding photos, or what can be done with the selected one. */
@Composable
private fun Actions(
    state: CollageUiState,
    viewModel: CollageViewModel,
    onChoose: (slot: Int) -> Unit,
) {
    val enabled = !state.printing
    val index =
        state.selected?.takeIf {
            state.collage.shown
                .getOrNull(it)
                ?.photo != null
        }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (index == null) {
            val room = !state.complete || state.collage.count < Collage.MAX
            Button(onClick = { onChoose(ADD_PHOTOS) }, enabled = enabled && room) {
                Text(stringResource(R.string.collage_add))
            }
        } else {
            OutlinedButton(onClick = { viewModel.edit { it.rotate(index) } }, enabled = enabled) {
                Text(stringResource(R.string.collage_rotate))
            }
            OutlinedButton(onClick = { onChoose(index) }, enabled = enabled) {
                Text(stringResource(R.string.collage_replace))
            }
            OutlinedButton(onClick = { viewModel.edit { it.remove(index) } }, enabled = enabled) {
                Text(stringResource(R.string.collage_remove))
            }
        }
    }
}

@Composable
private fun Options(
    state: CollageUiState,
    viewModel: CollageViewModel,
) {
    Text(stringResource(R.string.collage_gap), style = MaterialTheme.typography.titleSmall)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GAPS.forEach { (gap, label) ->
            FilterChip(
                selected = state.collage.gap == gap,
                onClick = { viewModel.edit { it.copy(gap = gap) } },
                label = { Text(stringResource(label)) },
                enabled = !state.printing,
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.print_autocorrect))
        Switch(
            checked = state.autoCorrect,
            onCheckedChange = viewModel::setAutoCorrect,
            enabled = !state.printing,
        )
    }
}

/** The print animation, under the print button's screen while a sheet is on its way. */
@Composable
private fun PrintPicture(
    state: CollageUiState,
    viewModel: CollageViewModel,
) {
    val print = state.print ?: return
    if (!animationsOn() || !(state.printing || print == PrintState.Done)) return
    val picture by produceState<ImageBitmap?>(null) {
        value =
            withContext(Dispatchers.Default) {
                val page = viewModel.page()
                Bitmap.createBitmap(page.argb, page.width, page.height, Bitmap.Config.ARGB_8888).asImageBitmap()
            }
    }
    picture?.let {
        key(state.copy?.number) {
            PrintAnimation(it, print, Modifier.height(ANIMATION_HEIGHT), state.printer?.printSeconds)
        }
    }
}
