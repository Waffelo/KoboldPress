package net.waffelo.koboldpress.ui.sticker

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
import kotlinx.coroutines.withContext
import net.waffelo.koboldpress.bluetooth.store.SavedPrinter
import net.waffelo.koboldpress.document.jpeg.JpegEncoder
import net.waffelo.koboldpress.document.raster.PrinterRaster
import net.waffelo.koboldpress.document.raster.Raster
import net.waffelo.koboldpress.document.raster.ZinkProfile
import net.waffelo.koboldpress.document.sticker.Face
import net.waffelo.koboldpress.document.sticker.Sticker
import net.waffelo.koboldpress.document.sticker.StickerSheet
import net.waffelo.koboldpress.printer.Connection
import net.waffelo.koboldpress.printer.CopyProgress
import net.waffelo.koboldpress.printer.PrinterRepository
import net.waffelo.koboldpress.protocol.PrintState
import net.waffelo.koboldpress.ui.collage.CollagePhoto
import net.waffelo.koboldpress.ui.print.isRunning

private const val MAX_ZOOM = 6f

data class StickerUiState(
    val sticker: Sticker<CollagePhoto> = Sticker(),
    /** The circle that photo, text and gestures act on. */
    val selected: Int = 0,
    val autoCorrect: Boolean = true,
    val busy: Boolean = false,
    val loadFailed: Boolean = false,
    val printer: SavedPrinter? = null,
    val connection: Connection = Connection.Disconnected,
    val print: PrintState? = null,
    val copy: CopyProgress? = null,
) {
    val printing: Boolean get() = print.isRunning()
    val offsetX: Float get() = printer?.stickerOffsetXmm ?: 0f
    val offsetY: Float get() = printer?.stickerOffsetYmm ?: 0f
    val face: Face<CollagePhoto> get() = sticker.faces[selected]
    val canPrint: Boolean get() = !sticker.isEmpty && printer != null && !busy && !printing
}

/** Two circles of artwork for the pre-cut sticker paper. */
@Suppress("TooManyFunctions") // one per control on the screen
class StickerViewModel(
    private val repo: PrinterRepository,
    private val photos: StickerPhotos,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val local = MutableStateFlow(StickerUiState())

    val state: StateFlow<StickerUiState> =
        combine(
            local,
            repo.printer,
            repo.connection,
            repo.printState,
            repo.printCopy,
        ) { own, printer, connection, print, copy ->
            own.copy(printer = printer, connection = connection, print = print, copy = copy)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, StickerUiState())

    init {
        repo.clearPrint()
    }

    fun onStart() {
        viewModelScope.launch { repo.connect() }
    }

    fun typeface() = photos.typeface()

    fun select(index: Int) = local.update { it.copy(selected = index.coerceIn(0, 1)) }

    /** Puts the photo on the selected circle. */
    fun pick(uri: String) {
        if (local.value.busy || state.value.printing) return
        local.update { it.copy(busy = true, loadFailed = false) }
        viewModelScope.launch {
            val photo = withContext(worker) { runCatching { photos.load(uri) }.getOrNull() }
            local.update { own ->
                if (photo == null) {
                    own.copy(busy = false, loadFailed = true)
                } else {
                    own.copy(
                        busy = false,
                        sticker =
                            own.sticker.withFace(
                                own.selected,
                            ) { it.copy(photo = photo, zoom = 1f, panX = 0f, panY = 0f) },
                    )
                }
            }
        }
    }

    fun edit(change: (Face<CollagePhoto>) -> Face<CollagePhoto>) {
        if (state.value.printing) return
        repo.clearPrint()
        local.update { it.copy(sticker = it.sticker.withFace(it.selected, change)) }
    }

    /** Moves the photo by ([dx], [dy]) of its spare room and zooms it by [zoomBy]. */
    fun transform(
        dx: Float,
        dy: Float,
        zoomBy: Float,
    ) = edit {
        it.copy(
            zoom = (it.zoom * zoomBy).coerceIn(1f, MAX_ZOOM),
            panX = (it.panX + dx).coerceIn(-1f, 1f),
            panY = (it.panY + dy).coerceIn(-1f, 1f),
        )
    }

    /** Double tap: the photo back in its starting place. */
    fun resetFraming() = edit { it.copy(zoom = 1f, panX = 0f, panY = 0f) }

    fun turn() = edit { it.copy(quarterTurns = (it.quarterTurns + 1) % 4, panX = 0f, panY = 0f) }

    fun useOnBoth() {
        if (state.value.printing) return
        local.update { it.copy(sticker = it.sticker.copyToOther(it.selected)) }
    }

    fun setAutoCorrect(on: Boolean) {
        if (!state.value.printing) local.update { it.copy(autoCorrect = on) }
    }

    /** Moves both circles by [x] and [y] steps of 0.1 mm; saved for this printer. */
    fun nudge(
        x: Int,
        y: Int,
    ) {
        val own = state.value
        // Taps come faster than the store answers; build on the last value asked for, not on the stored one.
        val (baseX, baseY) = asked ?: (own.offsetX to own.offsetY)
        val next = StickerSheet.nudge(baseX, x) to StickerSheet.nudge(baseY, y)
        asked = next
        viewModelScope.launch { repo.setStickerOffset(next.first, next.second) }
    }

    // shortcut: not cleared when the printer changes; a stale base only lasts until the next nudge after a restart
    private var asked: Pair<Float, Float>? = null

    /** The repository refuses a second job, so a double tap prints once. */
    fun print(copies: Int = 1) {
        val own = state.value
        if (!own.canPrint) return
        repo.startPrint(copies, "Sticker") { JpegEncoder.encode(PrinterRaster.prepare(page(own))) }
    }

    fun addToQueue(copies: Int) {
        val own = state.value
        if (own.busy || own.sticker.isEmpty || own.printer == null) return
        repo.addToQueue(copies, "Sticker") { JpegEncoder.encode(PrinterRaster.prepare(page(own))) }
    }

    /** **Uses a sticker sheet.** The screen asks first. */
    fun printCalibration() {
        if (state.value.printer == null || state.value.printing) return
        repo.startPrint(1, "Sticker") { JpegEncoder.encode(PrinterRaster.prepare(photos.calibrationPage())) }
    }

    fun stopCopies() = repo.stopCopies()

    /** The page as it will print. Blocking. */
    fun page(own: StickerUiState = state.value): Raster {
        val page = photos.page(own.sticker, own.offsetX, own.offsetY)
        return if (own.autoCorrect) ZinkProfile.Default.apply(page) else page
    }

    companion object {
        fun factory(
            repo: PrinterRepository,
            photos: StickerPhotos,
        ): ViewModelProvider.Factory = viewModelFactory { initializer { StickerViewModel(repo, photos) } }
    }
}
