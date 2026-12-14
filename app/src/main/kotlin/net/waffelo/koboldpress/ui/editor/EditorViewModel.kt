package net.waffelo.koboldpress.ui.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import net.waffelo.koboldpress.document.editor.Adjustments
import net.waffelo.koboldpress.document.editor.Corner
import net.waffelo.koboldpress.document.editor.Crop
import net.waffelo.koboldpress.document.editor.Document
import net.waffelo.koboldpress.document.editor.History
import net.waffelo.koboldpress.document.editor.ImageLayer
import net.waffelo.koboldpress.document.editor.Layer
import net.waffelo.koboldpress.document.editor.PAGE_WIDTH
import net.waffelo.koboldpress.document.editor.Point
import net.waffelo.koboldpress.document.editor.Snapped
import net.waffelo.koboldpress.document.editor.TextLayer
import net.waffelo.koboldpress.document.editor.TextStyle
import net.waffelo.koboldpress.document.editor.Transform
import net.waffelo.koboldpress.document.editor.aspectCrop
import net.waffelo.koboldpress.document.editor.drag
import net.waffelo.koboldpress.document.editor.moved
import net.waffelo.koboldpress.document.editor.oriented
import net.waffelo.koboldpress.document.editor.pinch
import net.waffelo.koboldpress.document.editor.resize
import net.waffelo.koboldpress.document.editor.snap
import net.waffelo.koboldpress.document.editor.unoriented
import net.waffelo.koboldpress.document.jpeg.JpegEncoder
import net.waffelo.koboldpress.document.raster.PrinterRaster
import net.waffelo.koboldpress.document.raster.Raster
import net.waffelo.koboldpress.document.raster.ZinkProfile
import net.waffelo.koboldpress.printer.Connection
import net.waffelo.koboldpress.printer.CopyProgress
import net.waffelo.koboldpress.printer.PrinterRepository
import net.waffelo.koboldpress.protocol.PrintState
import net.waffelo.koboldpress.ui.print.isRunning
import kotlin.math.atan2

/**
 * A crop being chosen, in the orientation seen on the page: [crop] and the [width]x[height] of the
 * photo are after its flips and [turns]. [ratio] is width over height in pixels, or null for free.
 */
data class CropDraft(
    val layer: Int,
    val crop: Crop,
    val width: Int,
    val height: Int,
    val turns: Int = 0,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val ratio: Float? = null,
)

data class EditorUiState(
    val history: History<Document> = History(Document()),
    /** What a gesture or slider shows before it is committed. */
    val draft: Document? = null,
    val selected: Int? = null,
    val crop: CropDraft? = null,
    val snapping: Boolean = true,
    val keepAspect: Boolean = true,
    /** The guides the dragged layer sits on. */
    val snapped: Snapped? = null,
    /** Picked photos are still being read. */
    val busy: Boolean = false,
    val loadFailed: Boolean = false,
    val autoCorrect: Boolean = true,
    /** The page as it will print. */
    val preview: Raster? = null,
    val rendering: Boolean = false,
    val printer: SavedPrinter? = null,
    val connection: Connection = Connection.Disconnected,
    val print: PrintState? = null,
    val copy: CopyProgress? = null,
) {
    val document: Document get() = draft ?: history.present
    val layer: Layer? get() = selected?.let(document::layer)
    val printing: Boolean get() = print.isRunning()
    val canPrint: Boolean get() = preview != null && printer != null && !busy && !rendering && !printing
}

// One method per thing the user can do on the screen; splitting it would only spread the shared state.
@Suppress("TooManyFunctions")
class EditorViewModel(
    private val repo: PrinterRepository,
    val photos: EditorPhotos,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
    initial: Document = Document(),
    autoCorrect: Boolean = true,
) : ViewModel() {
    private val local = MutableStateFlow(EditorUiState(history = History(initial), autoCorrect = autoCorrect))
    private var renderJob: Job? = null

    /** One render or load at a time: they are memory hungry and cannot be cancelled halfway. */
    private val working = Mutex()
    private var loading = 0

    /** Where the dragged layer would be without snapping, so that it can leave a guide again. */
    private var raw: Transform? = null

    val state: StateFlow<EditorUiState> =
        combine(
            local,
            repo.printer,
            repo.connection,
            repo.printState,
            repo.printCopy,
        ) { own, printer, connection, print, copy ->
            own.copy(printer = printer, connection = connection, print = print, copy = copy)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, local.value)

    init {
        repo.clearPrint()
    }

    fun onStart() {
        viewModelScope.launch { repo.connect() }
    }

    /** Read from the repository: the combined state may not have caught up with a tap on Print yet. */
    private val locked: Boolean get() = repo.printState.value.isRunning()

    fun add(uris: List<String>) {
        if (uris.isEmpty() || locked) return
        loading++
        local.update { it.copy(busy = true, loadFailed = false) }
        viewModelScope.launch {
            val loaded =
                working.withLock {
                    withContext(worker) { uris.mapNotNull { runCatching { photos.load(it) }.getOrNull() } }
                }
            if (loaded.isNotEmpty()) {
                edit { document ->
                    loaded.fold(document) { next, photo -> next.addPhoto(photo.source, photo.width, photo.height) }
                }
                local.update {
                    it.copy(
                        selected =
                            it.history.present.layers
                                .lastOrNull()
                                ?.id,
                    )
                }
            }
            loading--
            val failed = loaded.size < uris.size
            local.update { it.copy(busy = loading > 0, loadFailed = failed || it.loadFailed) }
        }
    }

    /**
     * [document] with the text layer [id] restyled, or with a new text when [id] is null. A restyled
     * text keeps its line height, so that more words make the box wider, not the letters smaller.
     */
    fun withText(
        document: Document,
        id: Int?,
        style: TextStyle,
    ): Document {
        val layer = id?.let(document::layer) as? TextLayer
        return when {
            style.text.isBlank() || style == layer?.style -> {
                document
            }

            id == null -> {
                val aspect = photos.textAspect(style)
                val natural = LINE_MM * style.lines
                val height = natural * minOf(1f, PAGE_WIDTH * MAX_TEXT_SHARE / (natural * aspect))
                document.addText(style, height * aspect, height)
            }

            layer == null -> {
                document
            }

            else -> {
                val height = layer.transform.height / layer.style.lines * style.lines
                document.setText(id, style, height * photos.textAspect(style), height)
            }
        }
    }

    fun addText(style: TextStyle) {
        if (style.text.isBlank() || locked) return
        edit { withText(it, null, style) }
        local.update {
            it.copy(
                selected =
                    it.history.present.layers
                        .lastOrNull()
                        ?.id,
            )
        }
    }

    fun setText(
        id: Int,
        style: TextStyle,
    ) {
        val present = local.value.history.present
        if (withText(present, id, style) != present) edit { withText(it, id, style) }
    }

    private val TextStyle.lines: Int get() = text.count { it == '\n' } + 1

    fun select(id: Int?) = local.update { it.copy(selected = id) }

    /** One finished edit, one undo step. */
    fun edit(change: (Document) -> Document) {
        if (locked) return
        commit { it.commit(change(it.present)) }
    }

    fun undo() {
        if (!locked) commit { it.undo() }
    }

    fun redo() {
        if (!locked) commit { it.redo() }
    }

    private fun commit(step: (History<Document>) -> History<Document>) {
        repo.clearPrint()
        raw = null
        local.update {
            val history = step(it.history)
            it.copy(
                history = history,
                draft = null,
                snapped = null,
                crop = null,
                preview = null,
                selected = it.selected?.takeIf { id -> history.present.layer(id) != null },
            )
        }
    }

    /** Shows a change without recording it; [endGesture] records the result. */
    private fun show(
        document: Document,
        snapped: Snapped? = null,
    ) = local.update { it.copy(draft = document, snapped = snapped) }

    /** The layer a gesture may change. */
    private fun movable(): Layer? =
        local.value.run { selected?.let(history.present::layer) }?.takeUnless { it.locked || locked }

    /** One step of a move, pinch or twist, in millimetres and degrees. */
    fun pinch(
        panX: Float,
        panY: Float,
        zoom: Float,
        degrees: Float,
    ) {
        val layer = movable() ?: return
        // Carries on from a handle drag that the second finger interrupted.
        val shown = local.value.document.layer(layer.id) ?: return
        val next = (raw ?: shown.transform).pinch(zoom, degrees, panX, panY)
        raw = next
        val state = local.value
        val others =
            state.history.present.layers
                .filter { it.id != layer.id && !it.hidden }
        val turning = next.rotation != layer.transform.rotation
        val snapped = if (state.snapping) snap(next, others.map { it.transform }, turning) else Snapped(next)
        show(state.history.present.setTransform(layer.id, snapped.transform), snapped)
    }

    // shortcut: resizing does not snap to guides, only moving and turning do.
    fun dragCorner(
        corner: Corner,
        x: Float,
        y: Float,
    ) {
        val layer = movable() ?: return
        raw = null
        // Text keeps its proportions: the letters are never stretched.
        val keep = local.value.keepAspect || layer is TextLayer
        val next = layer.transform.resize(corner, Point(x, y), keep)
        show(
            local.value.history.present
                .setTransform(layer.id, next),
        )
    }

    /** Turns the layer so that its top faces the point. */
    fun rotateTo(
        x: Float,
        y: Float,
    ) {
        val layer = movable() ?: return
        raw = null
        val t = layer.transform
        val degrees = Math.toDegrees(atan2((x - t.cx).toDouble(), (t.cy - y).toDouble())).toFloat()
        val free = t.copy(rotation = degrees.mod(FULL_TURN))
        val rotation = if (local.value.snapping) snap(free, emptyList()).transform.rotation else free.rotation
        show(
            local.value.history.present
                .setRotation(layer.id, rotation),
        )
    }

    fun endGesture() {
        val draft = local.value.draft ?: return
        edit { draft }
    }

    fun adjust(adjustments: Adjustments) {
        val layer = movable() ?: return
        show(
            local.value.history.present
                .adjust(layer.id, adjustments),
        )
    }

    /** The fine rotation slider: [degrees] away from the nearest quarter turn. */
    fun straighten(degrees: Float) {
        val layer = movable() ?: return
        val quarter = Math.round(layer.transform.rotation / QUARTER) * QUARTER
        show(
            local.value.history.present
                .setRotation(layer.id, quarter + degrees),
        )
    }

    fun toggleSnapping() = local.update { it.copy(snapping = !it.snapping) }

    fun toggleKeepAspect() = local.update { it.copy(keepAspect = !it.keepAspect) }

    fun startCrop() {
        val layer = movable() as? ImageLayer ?: return
        val t = layer.transform
        val turns = Math.round(t.rotation / QUARTER).mod(QUARTERS)
        val sideways = turns % 2 == 1
        val draft =
            CropDraft(
                layer = layer.id,
                crop = layer.crop.oriented(turns, t.flipH, t.flipV),
                width = if (sideways) layer.sourceHeight else layer.sourceWidth,
                height = if (sideways) layer.sourceWidth else layer.sourceHeight,
                turns = turns,
                flipH = t.flipH,
                flipV = t.flipV,
            )
        local.update { it.copy(crop = draft) }
    }

    fun cancelCrop() = local.update { it.copy(crop = null) }

    fun applyCrop() {
        val draft = local.value.crop ?: return
        edit { it.crop(draft.layer, draft.crop.unoriented(draft.turns, draft.flipH, draft.flipV)) }
        cancelCrop()
    }

    fun setCropRatio(ratio: Float?) =
        changeCrop { draft ->
            val crop = ratio?.let { aspectCrop(draft.width, draft.height, it) } ?: draft.crop
            draft.copy(ratio = ratio, crop = crop)
        }

    fun dragCrop(
        corner: Corner,
        u: Float,
        v: Float,
    ) = changeCrop { draft ->
        val ratio = draft.ratio?.let { draft.width.toFloat() / draft.height / it }
        draft.copy(crop = draft.crop.drag(corner, u, v, ratio))
    }

    fun moveCrop(
        du: Float,
        dv: Float,
    ) = changeCrop { draft -> draft.copy(crop = draft.crop.moved(du, dv)) }

    private fun changeCrop(change: (CropDraft) -> CropDraft) =
        local.update { state -> state.copy(crop = state.crop?.let(change)) }

    fun setAutoCorrect(on: Boolean) {
        if (locked) return
        local.update { it.copy(autoCorrect = on) }
        preparePrint()
    }

    /** Draws the page that [print] will send. */
    fun preparePrint() {
        if (locked) return
        repo.clearPrint()
        local.update { it.copy(rendering = true, preview = null, loadFailed = false) }
        val wanted = local.value
        renderJob?.cancel()
        renderJob =
            viewModelScope.launch {
                val page =
                    working.withLock {
                        withContext(worker) {
                            runCatching { draw(wanted.history.present, wanted.autoCorrect) }
                        }
                    }
                ensureActive()
                local.update { it.copy(preview = page.getOrNull(), rendering = false, loadFailed = page.isFailure) }
            }
    }

    /** The page as it would print, drawn now. Blocking. */
    fun exportPage(): Raster = local.value.let { draw(it.history.present, it.autoCorrect) }

    private fun draw(
        document: Document,
        autoCorrect: Boolean,
    ): Raster {
        val drawn = photos.page(document)
        return if (autoCorrect) ZinkProfile.Default.apply(drawn) else drawn
    }

    fun stopCopies() = repo.stopCopies()

    /** Sends the previewed page. The repository refuses a second job, so a double tap prints once. */
    fun print(copies: Int = 1) {
        val page = local.value.preview ?: return
        if (local.value.busy || local.value.rendering || state.value.printer == null) return
        repo.startPrint(copies) { JpegEncoder.encode(PrinterRaster.prepare(page)) }
    }

    fun addToQueue(copies: Int) {
        val page = local.value.preview ?: return
        if (local.value.busy || local.value.rendering) return
        repo.addToQueue(copies) { JpegEncoder.encode(PrinterRaster.prepare(page)) }
    }

    private companion object {
        const val LINE_MM = 8f
        const val MAX_TEXT_SHARE = 0.9f
        const val FULL_TURN = 360f
        const val QUARTER = 90f
        const val QUARTERS = 4
    }
}
