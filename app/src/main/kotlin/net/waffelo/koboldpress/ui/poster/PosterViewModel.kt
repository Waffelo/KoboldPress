package net.waffelo.koboldpress.ui.poster

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.waffelo.koboldpress.document.PageSize
import net.waffelo.koboldpress.document.editor.Photo
import net.waffelo.koboldpress.document.jpeg.JpegEncoder
import net.waffelo.koboldpress.document.poster.PosterGrid
import net.waffelo.koboldpress.document.poster.PosterPlacement
import net.waffelo.koboldpress.document.raster.PrinterRaster
import net.waffelo.koboldpress.document.raster.ZinkProfile
import net.waffelo.koboldpress.printer.PrintQueue
import net.waffelo.koboldpress.ui.editor.EditorPhotos

private const val MAX_ZOOM = 8f
private const val NANOS_PER_MS = 1_000_000

data class PosterUiState(
    val photo: Photo? = null,
    val grid: PosterGrid = PosterGrid(1, 1),
    val fill: Boolean = true,
    val zoom: Float = 1f,
    /** Photo centre minus poster centre, in millimetres. */
    val panX: Float = 0f,
    val panY: Float = 0f,
    val autoCorrect: Boolean = true,
    val busy: Boolean = false,
    val loadFailed: Boolean = false,
) {
    val sheets: Int get() = if (photo == null) 0 else grid.sheets

    /** A new grid keeps the zoom and moves the photo only as far as the new poster needs. */
    fun withGrid(next: PosterGrid): PosterUiState {
        val at = copy(grid = next).placement()?.transform(next) ?: return copy(grid = next)
        return copy(
            grid = next,
            panX = at.cx - next.columns * PageSize.WIDTH_MM.toFloat() / 2,
            panY = at.cy - next.rows * PageSize.HEIGHT_MM.toFloat() / 2,
        )
    }

    fun placement(): PosterPlacement? = photo?.let { PosterPlacement(it.width, it.height, fill, zoom, panX, panY) }
}

/** One photo spread over a grid of sheets; each sheet is a queue job. */
class PosterViewModel(
    private val queue: PrintQueue,
    private val images: EditorPhotos,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val local = MutableStateFlow(PosterUiState())
    val state: StateFlow<PosterUiState> = local.asStateFlow()

    fun bitmap(photo: Photo) = images.bitmap(photo.source)

    /** Photos shared from another app: the first one becomes the poster. */
    fun add(uris: List<String>) = uris.firstOrNull()?.let(::pick)

    fun pick(uri: String) {
        if (local.value.busy) return
        local.update { it.copy(busy = true, loadFailed = false) }
        viewModelScope.launch {
            val photo = withContext(worker) { runCatching { images.load(uri) }.getOrNull() }
            local.update {
                if (photo == null) {
                    it.copy(busy = false, loadFailed = true)
                } else {
                    PosterUiState(
                        photo = photo,
                        grid = PosterGrid.suggest(photo.width, photo.height),
                        fill = it.fill,
                        autoCorrect = it.autoCorrect,
                    )
                }
            }
        }
    }

    /** Adds or removes whole columns and rows. False, and nothing changes, when the grid would be too big or empty. */
    fun resize(
        columns: Int,
        rows: Int,
    ): Boolean {
        val now = local.value.grid
        val next = resized(now, columns, rows)
        if (next == null || next == now) return false
        local.update { it.withGrid(next) }
        return true
    }

    /** Double tap: the photo back in its starting place. */
    fun resetFraming() = local.update { it.copy(zoom = 1f, panX = 0f, panY = 0f) }

    fun setFill(fill: Boolean) = local.update { it.copy(fill = fill, zoom = 1f, panX = 0f, panY = 0f) }

    fun setAutoCorrect(on: Boolean) = local.update { it.copy(autoCorrect = on) }

    /**
     * Moves the photo by ([dx], [dy]) millimetres and scales it by [zoomBy] about the point ([aboutX], [aboutY]),
     * in millimetres from the poster's centre. The result stays on the poster.
     */
    fun transform(
        dx: Float,
        dy: Float,
        zoomBy: Float,
        aboutX: Float = 0f,
        aboutY: Float = 0f,
    ) = local.update {
        val photo = it.photo ?: return@update it
        val zoom = (it.zoom * zoomBy).coerceIn(1f, MAX_ZOOM)
        val ratio = zoom / it.zoom
        val x = it.panX + dx
        val y = it.panY + dy
        val wanted =
            PosterPlacement(
                photo.width,
                photo.height,
                it.fill,
                zoom,
                aboutX + (x - aboutX) * ratio,
                aboutY + (y - aboutY) * ratio,
            )
        val at = wanted.transform(it.grid)
        it.copy(
            zoom = zoom,
            panX = at.cx - it.grid.columns * PageSize.WIDTH_MM.toFloat() / 2,
            panY = at.cy - it.grid.rows * PageSize.HEIGHT_MM.toFloat() / 2,
        )
    }

    /** Queues a sheet per tile and, with [start], prints them. The photo is cleared, so a double tap adds once. */
    fun submit(start: Boolean) {
        val own = local.value
        val photo = own.photo
        val placement = own.placement()
        if (photo == null || placement == null || own.busy) return
        local.update { PosterUiState(fill = it.fill, autoCorrect = it.autoCorrect) }
        queue.addAll(
            1,
            "Poster",
            own.grid.tiles().map { tile ->
                {
                    val began = System.nanoTime()
                    val page = images.page(placement.tileDocument(own.grid, tile, photo.source))
                    val corrected = if (own.autoCorrect) ZinkProfile.Default.apply(page) else page
                    JpegEncoder.encode(PrinterRaster.prepare(corrected)).also {
                        Log.d("Poster", "sheet ${tile.number} took ${(System.nanoTime() - began) / NANOS_PER_MS} ms")
                    }
                }
            },
            start,
        ) { posterMode(it + 1, own.grid.sheets) }
    }
}

// shortcut: the part is parsed back from the mode text; give jobs their own field if another mode needs one.

/** The mode stored with a poster sheet, e.g. "Poster 3/6". */
fun posterMode(
    number: Int,
    total: Int,
) = "Poster $number/$total"

private val POSTER_MODE = Regex("""Poster (\d+)/(\d+)""")

/** (number, total) from a [posterMode] text, or null for any other mode. */
fun parsePosterMode(mode: String): Pair<Int, Int>? =
    POSTER_MODE.matchEntire(mode)?.destructured?.let { (number, total) -> number.toInt() to total.toInt() }

/** [grid] plus [columns] and [rows]. A diagonal step that is too big still adds the one side that fits. */
private fun resized(
    grid: PosterGrid,
    columns: Int,
    rows: Int,
): PosterGrid? =
    PosterGrid.orNull(grid.columns + columns, grid.rows + rows)
        ?: PosterGrid.orNull(grid.columns + columns, grid.rows)?.takeIf { columns != 0 }
        ?: PosterGrid.orNull(grid.columns, grid.rows + rows)?.takeIf { rows != 0 }
