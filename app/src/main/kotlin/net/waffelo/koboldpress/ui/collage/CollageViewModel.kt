package net.waffelo.koboldpress.ui.collage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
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
import net.waffelo.koboldpress.document.collage.Collage
import net.waffelo.koboldpress.document.jpeg.JpegEncoder
import net.waffelo.koboldpress.document.raster.PrinterRaster
import net.waffelo.koboldpress.document.raster.Raster
import net.waffelo.koboldpress.document.raster.ZinkProfile
import net.waffelo.koboldpress.printer.Connection
import net.waffelo.koboldpress.printer.CopyProgress
import net.waffelo.koboldpress.printer.PrinterRepository
import net.waffelo.koboldpress.protocol.PrintState
import net.waffelo.koboldpress.ui.print.isRunning

data class CollageUiState(
    val collage: Collage<CollagePhoto> = Collage(),
    val selected: Int? = null,
    val autoCorrect: Boolean = true,
    /** Picked photos are still being read. */
    val busy: Boolean = false,
    val loadFailed: Boolean = false,
    val printer: SavedPrinter? = null,
    val connection: Connection = Connection.Disconnected,
    val print: PrintState? = null,
    val copy: CopyProgress? = null,
) {
    val printing: Boolean get() = print.isRunning()
    val complete: Boolean get() = collage.shown.all { it.photo != null }
    val canPrint: Boolean get() = complete && printer != null && !busy && !printing
}

class CollageViewModel(
    private val repo: PrinterRepository,
    private val photos: CollagePhotos,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val local = MutableStateFlow(CollageUiState())

    /** One load at a time, so photos arrive in the order they were picked. */
    private val loading = Mutex()

    private var pending = 0

    val state: StateFlow<CollageUiState> =
        combine(
            local,
            repo.printer,
            repo.connection,
            repo.printState,
            repo.printCopy,
        ) { own, printer, connection, print, copy ->
            own.copy(printer = printer, connection = connection, print = print, copy = copy)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, CollageUiState())

    init {
        repo.clearPrint()
    }

    fun onStart() {
        viewModelScope.launch { repo.connect() }
    }

    fun add(uris: List<String>) = load(uris.take(Collage.MAX)) { collage, loaded -> collage.add(loaded) }

    fun replace(
        index: Int,
        uri: String,
    ) = load(listOf(uri)) { collage, loaded -> loaded.firstOrNull()?.let { collage.replace(index, it) } ?: collage }

    fun select(index: Int?) = local.update { it.copy(selected = index) }

    /** Every change to the collage goes through here: it is locked while printing. */
    fun edit(change: (Collage<CollagePhoto>) -> Collage<CollagePhoto>) {
        if (repo.printState.value.isRunning()) return
        repo.clearPrint()
        local.update {
            val next = change(it.collage)
            val keep = next.count == it.collage.count && next.layoutIndex == it.collage.layoutIndex
            it.copy(collage = next, selected = it.selected.takeIf { keep })
        }
    }

    fun setAutoCorrect(on: Boolean) {
        if (!repo.printState.value.isRunning()) local.update { it.copy(autoCorrect = on) }
    }

    private fun load(
        uris: List<String>,
        place: (Collage<CollagePhoto>, List<CollagePhoto>) -> Collage<CollagePhoto>,
    ) {
        if (uris.isEmpty() || repo.printState.value.isRunning()) return
        val first = pending++ == 0
        local.update { it.copy(busy = true, loadFailed = !first && it.loadFailed) }
        viewModelScope.launch {
            loading.withLock {
                val loaded = withContext(worker) { uris.mapNotNull { runCatching { photos.load(it) }.getOrNull() } }
                edit { place(it, loaded) }
                pending--
                val failed = loaded.size < uris.size
                local.update { it.copy(busy = pending > 0, loadFailed = failed || it.loadFailed) }
            }
        }
    }

    /** The repository refuses a second job, so a double tap prints once. */
    fun print(copies: Int = 1) {
        val own = local.value
        if (own.busy || !own.complete || state.value.printer == null) return
        repo.startPrint(copies, "Collage") { JpegEncoder.encode(PrinterRaster.prepare(page(own))) }
    }

    fun addToQueue(copies: Int) {
        val own = local.value
        if (own.busy || !own.complete) return
        repo.addToQueue(copies, "Collage") { JpegEncoder.encode(PrinterRaster.prepare(page(own))) }
    }

    fun stopCopies() = repo.stopCopies()

    /** The page as it will print. Blocking. */
    fun page(own: CollageUiState = local.value): Raster {
        val page = photos.page(own.collage)
        return if (own.autoCorrect) ZinkProfile.Default.apply(page) else page
    }

    companion object {
        fun factory(
            repo: PrinterRepository,
            photos: CollagePhotos,
        ): ViewModelProvider.Factory = viewModelFactory { initializer { CollageViewModel(repo, photos) } }
    }
}
