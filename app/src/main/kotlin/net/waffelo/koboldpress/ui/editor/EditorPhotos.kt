package net.waffelo.koboldpress.ui.editor

import android.content.Context
import android.graphics.Bitmap
import androidx.core.net.toUri
import net.waffelo.koboldpress.document.editor.Document
import net.waffelo.koboldpress.document.editor.Photo
import net.waffelo.koboldpress.document.raster.Raster
import net.waffelo.koboldpress.render.composeDocument
import net.waffelo.koboldpress.render.decodePhoto
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** The pixels behind one document. [load] and [page] block: keep them off the main thread. */
interface EditorPhotos {
    fun load(uri: String): Photo

    fun page(document: Document): Raster

    fun bitmap(source: String): Bitmap
}

// shortcut: a photo cropped or enlarged a lot gets upscaled; decode larger if prints look soft.
private const val MAX_SIDE = 2560

/** Photos are read once, into memory, because the source URI may stop working. */
class AndroidEditorPhotos(
    private val context: Context,
    loaded: Map<String, Bitmap> = emptyMap(),
) : EditorPhotos {
    private val bitmaps = ConcurrentHashMap(loaded)

    init {
        loaded.values.forEach { it.setHasMipMap(true) }
    }

    override fun load(uri: String): Photo {
        val bitmap = decodePhoto(context, uri.toUri(), MAX_SIDE)
        // The editor shows the photo far below full size; mipmaps keep that from shimmering.
        bitmap.setHasMipMap(true)
        val source = UUID.randomUUID().toString()
        bitmaps[source] = bitmap
        return Photo(source, bitmap.width, bitmap.height)
    }

    override fun page(document: Document): Raster = composeDocument(document, ::bitmap)

    override fun bitmap(source: String): Bitmap = bitmaps.getValue(source)
}
