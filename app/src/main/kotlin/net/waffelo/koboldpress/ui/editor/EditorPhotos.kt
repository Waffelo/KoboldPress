package net.waffelo.koboldpress.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import androidx.core.net.toUri
import net.waffelo.koboldpress.document.editor.Document
import net.waffelo.koboldpress.document.editor.Photo
import net.waffelo.koboldpress.document.editor.TextStyle
import net.waffelo.koboldpress.document.raster.Raster
import net.waffelo.koboldpress.render.Fonts
import net.waffelo.koboldpress.render.composeDocument
import net.waffelo.koboldpress.render.decodePhoto
import net.waffelo.koboldpress.render.textAspect
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** The pixels behind one document. [load] and [page] block: keep them off the main thread. */
interface EditorPhotos {
    fun load(uri: String): Photo

    fun page(document: Document): Raster

    fun bitmap(source: String): Bitmap

    fun typeface(font: String): Typeface

    /** Width over height of the box for this text. */
    fun textAspect(style: TextStyle): Float
}

// shortcut: a photo cropped or enlarged a lot gets upscaled; decode larger if prints look soft.
private const val MAX_SIDE = 2560

/** Photos are read once, into memory, because the source URI may stop working. */
class AndroidEditorPhotos(
    private val context: Context,
    loaded: Map<String, Bitmap> = emptyMap(),
    private val maxSide: Int = MAX_SIDE,
) : EditorPhotos {
    private val fonts = Fonts(context)
    private val bitmaps = ConcurrentHashMap(loaded)

    init {
        loaded.values.forEach { it.setHasMipMap(true) }
    }

    override fun load(uri: String): Photo {
        val bitmap = decodePhoto(context, uri.toUri(), maxSide)
        // The editor shows the photo far below full size; mipmaps keep that from shimmering.
        bitmap.setHasMipMap(true)
        val source = UUID.randomUUID().toString()
        bitmaps[source] = bitmap
        return Photo(source, bitmap.width, bitmap.height)
    }

    override fun page(document: Document): Raster = composeDocument(document, ::typeface, ::bitmap)

    override fun bitmap(source: String): Bitmap = bitmaps.getValue(source)

    override fun typeface(font: String): Typeface = fonts.typeface(font)

    override fun textAspect(style: TextStyle): Float = textAspect(style, typeface(style.font))
}
