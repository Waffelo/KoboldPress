package net.waffelo.koboldpress.ui.print

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.waffelo.koboldpress.bluetooth.store.SavedPrinter
import net.waffelo.koboldpress.document.jpeg.JpegEncoder
import net.waffelo.koboldpress.document.raster.PrinterRaster
import net.waffelo.koboldpress.document.raster.Raster
import net.waffelo.koboldpress.document.raster.ZinkProfile
import net.waffelo.koboldpress.printer.Connection
import net.waffelo.koboldpress.printer.PrinterRepository
import net.waffelo.koboldpress.protocol.PrintState
import net.waffelo.koboldpress.render.FitMode

data class PrintUiState(
    val photo: String? = null,
    val mode: FitMode = FitMode.Fill,
    val quarterTurns: Int = 0,
    val autoCorrect: Boolean = true,
    /** The page as it will print. */
    val preview: Raster? = null,
    /** The preview is being redrawn. */
    val busy: Boolean = false,
    val loadFailed: Boolean = false,
    val printer: SavedPrinter? = null,
    val connection: Connection = Connection.Disconnected,
    val print: PrintState? = null,
) {
    val printing: Boolean get() = print.isRunning()
    val canPrint: Boolean get() = preview != null && printer != null && !busy && !printing
}

internal fun PrintState?.isRunning() =
    this is PrintState.Checking || this is PrintState.Sending || this is PrintState.Printing

class PrintViewModel(
    private val repo: PrinterRepository,
    private val photos: PageSource,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val local = MutableStateFlow(PrintUiState())
    private var renderJob: Job? = null

    /** One render at a time: cancelling cannot stop one that is running, and they are memory hungry. */
    private val rendering = Mutex()

    val state: StateFlow<PrintUiState> =
        combine(local, repo.printer, repo.connection, repo.printState) { own, printer, connection, print ->
            own.copy(printer = printer, connection = connection, print = print)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, PrintUiState())

    fun onStart() {
        viewModelScope.launch { repo.connect() }
    }

    /** A running print keeps the link; it closes afterwards. */
    fun onStop() {
        repo.disconnect()
    }

    fun pick(uri: String) = change { it.copy(photo = uri, quarterTurns = 0, preview = null) }

    fun setMode(mode: FitMode) = change { it.copy(mode = mode) }

    fun rotate() = change { it.copy(quarterTurns = (it.quarterTurns + 1) % TURNS) }

    fun setAutoCorrect(on: Boolean) = change { it.copy(autoCorrect = on) }

    private fun change(edit: (PrintUiState) -> PrintUiState) {
        // Read from the repository: the combined state may not have caught up with a tap on Print yet.
        if (repo.printState.value.isRunning()) return
        repo.clearPrint()
        local.update {
            val next = edit(it)
            next.copy(busy = next.photo != null, loadFailed = false)
        }
        val wanted = local.value
        val photo = wanted.photo ?: return
        renderJob?.cancel()
        renderJob =
            viewModelScope.launch {
                val preview =
                    rendering.withLock {
                        withContext(worker) {
                            runCatching {
                                val page = photos.page(photo, wanted.mode, wanted.quarterTurns)
                                ensureActive()
                                // Shown at once; printing stays disabled until the correction is done.
                                local.update { it.copy(preview = page) }
                                if (wanted.autoCorrect) ZinkProfile.Default.apply(page) else page
                            }
                        }
                    }
                ensureActive()
                local.update {
                    it.copy(preview = preview.getOrNull(), busy = false, loadFailed = preview.isFailure)
                }
            }
    }

    /** Sends the previewed page. The repository refuses a second job, so a double tap prints once. */
    fun print() {
        val page = local.value.preview ?: return
        if (local.value.busy || state.value.printer == null) return
        repo.startPrint { JpegEncoder.encode(PrinterRaster.prepare(page)) }
    }

    companion object {
        private const val TURNS = 4

        fun factory(
            repo: PrinterRepository,
            photos: PageSource,
        ): ViewModelProvider.Factory = viewModelFactory { initializer { PrintViewModel(repo, photos) } }
    }
}
