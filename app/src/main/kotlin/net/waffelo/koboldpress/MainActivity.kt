package net.waffelo.koboldpress

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import net.waffelo.koboldpress.bluetooth.store.SavedPrinter
import net.waffelo.koboldpress.di.AppContainer
import net.waffelo.koboldpress.document.editor.Document
import net.waffelo.koboldpress.navigation.KoboldPressNavDisplay
import net.waffelo.koboldpress.printer.Connection
import net.waffelo.koboldpress.printer.JobStatus
import net.waffelo.koboldpress.printer.PrintQueue
import net.waffelo.koboldpress.printer.PrinterRepository
import net.waffelo.koboldpress.ui.batch.BatchScreen
import net.waffelo.koboldpress.ui.batch.BatchViewModel
import net.waffelo.koboldpress.ui.collage.CollageScreen
import net.waffelo.koboldpress.ui.collage.CollageViewModel
import net.waffelo.koboldpress.ui.editor.AndroidEditorPhotos
import net.waffelo.koboldpress.ui.editor.EditorScreen
import net.waffelo.koboldpress.ui.editor.EditorViewModel
import net.waffelo.koboldpress.ui.editor.handOff
import net.waffelo.koboldpress.ui.home.HomeUiState
import net.waffelo.koboldpress.ui.home.PrinterChipState
import net.waffelo.koboldpress.ui.jobs.HistoryScreen
import net.waffelo.koboldpress.ui.jobs.QueueScreen
import net.waffelo.koboldpress.ui.label.LabelScreen
import net.waffelo.koboldpress.ui.poster.PosterScreen
import net.waffelo.koboldpress.ui.poster.PosterViewModel
import net.waffelo.koboldpress.ui.print.isRunning
import net.waffelo.koboldpress.ui.printer.LocalPrinterChoice
import net.waffelo.koboldpress.ui.printer.PrinterChoice
import net.waffelo.koboldpress.ui.printer.PrinterScreen
import net.waffelo.koboldpress.ui.printer.PrinterViewModel
import net.waffelo.koboldpress.ui.printer.ProtocolScreen
import net.waffelo.koboldpress.ui.printer.messageRes
import net.waffelo.koboldpress.ui.sticker.AndroidStickerPhotos
import net.waffelo.koboldpress.ui.sticker.StickerScreen
import net.waffelo.koboldpress.ui.sticker.StickerViewModel
import net.waffelo.koboldpress.ui.theme.KoboldPressTheme

/** A batch holds many photos at once, so each is read no larger than the sheet is high. */
private const val BATCH_SIDE = 1920

/** A poster is one photo, so it is read large: up to 10 sheets across it. */
private const val POSTER_SIDE = 4096

class MainActivity : ComponentActivity() {
    /** The printer takes one connection at a time, so it is given up when the app is left. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) (application as KoboldPressApp).container.printers.disconnect()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent) {
        val photos = intent.sharedPhotos()
        if (photos.isNotEmpty()) (application as KoboldPressApp).container.shared.value = photos
    }

    @Suppress("LongMethod") // wires every screen of the app
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as KoboldPressApp).container
        val printers = container.printers
        // A recreated activity, or one reopened from Recents, still carries the intent it was started with.
        if (savedInstanceState == null && !intent.fromRecents()) receive(intent)
        setContent {
            KoboldPressTheme {
                val saved by printers.printer.collectAsStateWithLifecycle(initialValue = null)
                val connection by printers.connection.collectAsStateWithLifecycle()
                val shared by container.shared.collectAsStateWithLifecycle()
                val resources = LocalResources.current
                val chip =
                    chipState(saved, connection) { resources.getString(it.messageRes()) }
                AskForNotifications(container.queue)
                val choice = rememberPrinterChoice(printers, saved)
                CompositionLocalProvider(LocalPrinterChoice provides choice) {
                    KoboldPressNavDisplay(
                        homeState = homeState(container.queue, chip),
                        batchContent = { onBack, onOpenQueue -> Batch(container, saved, onBack, onOpenQueue) },
                        stickerContent = { onBack, onOpenPrinter -> Sticker(container, onBack, onOpenPrinter) },
                        posterContent = { onBack, onOpenQueue -> Poster(container, saved, onBack, onOpenQueue) },
                        queueContent = { onBack ->
                            QueueScreen(container.queue, connection, onBack, saved?.printSeconds)
                        },
                        historyContent = { onBack -> HistoryScreen(container.queue, connection, onBack) },
                        sharePending = shared.isNotEmpty(),
                        onDropShare = { container.shared.value = emptyList() },
                        printContent = { onBack, onOpenPrinter ->
                            val editor = viewModel { application.editorViewModel(container) }
                            TakeShared(container, editor::add)
                            EditorScreen(editor, onBack, onOpenPrinter, sharePending = shared.isNotEmpty())
                        },
                        collageContent = { onBack, onOpenPrinter, onOpenEditor ->
                            val collage: CollageViewModel =
                                viewModel(factory = CollageViewModel.factory(printers, container.collagePhotos))
                            TakeShared(container, collage::add)
                            CollageScreen(
                                collage,
                                onBack,
                                onOpenPrinter,
                                onEdit = {
                                    container.handOff = handOff(it)
                                    onOpenEditor()
                                },
                            )
                        },
                        labelContent = { onBack, onOpenEditor ->
                            LabelScreen(onBack) {
                                container.handOff = it
                                onOpenEditor()
                            }
                        },
                        printerContent = { onBack, onOpenLog ->
                            PrinterScreen(viewModel(factory = PrinterViewModel.factory(printers)), onBack, onOpenLog)
                        },
                        protocolContent = { onBack -> ProtocolScreen(container.protocolLog, onBack) },
                    )
                }
            }
        }
    }
}

@Composable
private fun homeState(
    queue: PrintQueue,
    chip: PrinterChipState,
): HomeUiState {
    val index by queue.store.index.collectAsStateWithLifecycle()
    val print by queue.state.collectAsStateWithLifecycle()
    val saving by queue.saving.collectAsStateWithLifecycle()
    // The sheet in the printer no longer waits.
    val waiting = index.jobs.count { it.queued && (it.status == JobStatus.Waiting || it.status == JobStatus.Failed) }
    return HomeUiState(chip, waiting, print, saving > 0)
}

/** The progress notification needs a permission from Android 13; asked at the first print. */
@Composable
private fun AskForNotifications(queue: PrintQueue) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val ask = rememberLauncherForActivityResult(RequestPermission()) {}
    val running by queue.running.collectAsStateWithLifecycle()
    LaunchedEffect(running) {
        if (running) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

@Composable
private fun Batch(
    container: AppContainer,
    printer: SavedPrinter?,
    onBack: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val batch = viewModel { BatchViewModel(container.queue, AndroidEditorPhotos(context, maxSide = BATCH_SIDE)) }
    TakeShared(container, batch::add)
    BatchScreen(batch, printer?.sheetsLeft, printer != null, onBack, onOpenQueue)
}

@Composable
private fun Sticker(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenPrinter: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val sticker: StickerViewModel =
        viewModel(factory = StickerViewModel.factory(container.printers, AndroidStickerPhotos(context)))
    StickerScreen(sticker, onBack, onOpenPrinter)
}

@Composable
private fun Poster(
    container: AppContainer,
    printer: SavedPrinter?,
    onBack: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val poster = viewModel { PosterViewModel(container.queue, AndroidEditorPhotos(context, maxSide = POSTER_SIDE)) }
    TakeShared(container, poster::add)
    PosterScreen(poster, printer?.sheetsLeft, printer != null, onBack, onOpenQueue)
}

private fun Intent.fromRecents() = flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0

/** Hands shared photos to the screen on top. */
@Composable
private fun TakeShared(
    container: AppContainer,
    add: (List<String>) -> Unit,
) {
    val shared by container.shared.collectAsStateWithLifecycle()
    val print by container.printers.printState.collectAsStateWithLifecycle()
    // Both screens refuse photos while printing, so they wait until the job ends.
    val printing = print.isRunning()
    LaunchedEffect(shared, printing) {
        if (shared.isNotEmpty() && !printing) {
            add(shared)
            container.shared.value = emptyList()
        }
    }
}

/** A blank page, or the collage that was just handed over. */
private fun Context.editorViewModel(container: AppContainer): EditorViewModel {
    val handOff = container.handOff.also { container.handOff = null }
    return EditorViewModel(
        container.printers,
        AndroidEditorPhotos(applicationContext, handOff?.bitmaps.orEmpty()),
        initial = handOff?.document ?: Document(),
        autoCorrect = handOff?.autoCorrect ?: true,
    )
}

@Composable
private fun rememberPrinterChoice(
    printers: PrinterRepository,
    saved: SavedPrinter?,
): PrinterChoice {
    val all by printers.printers.collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    return remember(all, saved) {
        PrinterChoice(all, saved?.address) { scope.launch { printers.setDefault(it) } }
    }
}

/** Home chip from the saved printer and the live link; falls back to the last battery level the store knows. */
private fun chipState(
    saved: SavedPrinter?,
    connection: Connection,
    message: (net.waffelo.koboldpress.printer.PrinterError) -> String,
): PrinterChipState {
    saved ?: return PrinterChipState.NoPrinter
    val name = saved.displayName
    return when (connection) {
        Connection.Connecting -> {
            PrinterChipState.Connecting(name)
        }

        is Connection.Connected -> {
            connection.snapshot.status.power
                .let { PrinterChipState.Connected(name, it.batteryPercent, it.charging) }
        }

        is Connection.Failed -> {
            PrinterChipState.Error(name, message(connection.error))
        }

        Connection.Disconnected -> {
            PrinterChipState.Disconnected(name)
        }
    }
}
