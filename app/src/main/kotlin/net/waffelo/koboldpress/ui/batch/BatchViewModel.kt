package net.waffelo.koboldpress.ui.batch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.waffelo.koboldpress.document.editor.Document
import net.waffelo.koboldpress.document.editor.Photo
import net.waffelo.koboldpress.document.jpeg.JpegEncoder
import net.waffelo.koboldpress.document.raster.PrinterRaster
import net.waffelo.koboldpress.document.raster.ZinkProfile
import net.waffelo.koboldpress.printer.PrintQueue
import net.waffelo.koboldpress.ui.editor.EditorPhotos

private const val MAX_COPIES = 10

/** The most photos one batch takes. */
const val MAX_PHOTOS = 20

data class BatchUiState(
    val photos: List<Photo> = emptyList(),
    val fill: Boolean = true,
    val autoCorrect: Boolean = true,
    val copies: Int = 1,
    /** Picked photos are still being read. */
    val busy: Boolean = false,
    val loadFailed: Boolean = false,
) {
    val sheets: Int get() = photos.size * copies
}

/** Several photos, each on its own sheet, with one set of settings. */
class BatchViewModel(
    private val queue: PrintQueue,
    private val images: EditorPhotos,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val local = MutableStateFlow(BatchUiState())
    val state: StateFlow<BatchUiState> = local.asStateFlow()

    /** One load at a time, so photos arrive in the order they were picked. */
    private val loading = Mutex()
    private var pending = 0

    fun bitmap(photo: Photo) = images.bitmap(photo.source)

    fun add(uris: List<String>) {
        if (uris.isEmpty()) return
        pending++
        local.update { it.copy(busy = true, loadFailed = false) }
        viewModelScope.launch {
            loading.withLock {
                val room = uris.take((MAX_PHOTOS - local.value.photos.size).coerceAtLeast(0))
                val loaded = withContext(worker) { room.mapNotNull { runCatching { images.load(it) }.getOrNull() } }
                pending--
                local.update {
                    it.copy(
                        photos = it.photos + loaded,
                        busy = pending > 0,
                        loadFailed = it.loadFailed || loaded.size < room.size,
                    )
                }
            }
        }
    }

    fun remove(photo: Photo) = local.update { it.copy(photos = it.photos - photo) }

    fun setFill(fill: Boolean) = local.update { it.copy(fill = fill) }

    fun setAutoCorrect(on: Boolean) = local.update { it.copy(autoCorrect = on) }

    fun setCopies(copies: Int) = local.update { it.copy(copies = copies.coerceIn(1, MAX_COPIES)) }

    /** Queues a sheet per photo and, with [start], prints them. The screen is emptied, so a double tap adds once. */
    fun submit(start: Boolean) {
        val own = local.value
        if (own.busy || own.photos.isEmpty()) return
        local.update { it.copy(photos = emptyList()) }
        queue.addAll(
            own.copies,
            "Batch",
            own.photos.map { photo ->
                {
                    val sheet = Document().addPhoto(photo.source, photo.width, photo.height)
                    val page = images.page(if (own.fill) sheet else sheet.fit(sheet.layers.first().id, false))
                    val corrected = if (own.autoCorrect) ZinkProfile.Default.apply(page) else page
                    JpegEncoder.encode(PrinterRaster.prepare(corrected))
                }
            },
            start,
        )
    }
}
