package net.waffelo.koboldpress.ui.editor

import android.graphics.Bitmap
import net.waffelo.koboldpress.document.collage.Collage
import net.waffelo.koboldpress.document.editor.Document
import net.waffelo.koboldpress.document.editor.Photo
import net.waffelo.koboldpress.document.editor.toDocument
import net.waffelo.koboldpress.ui.collage.CollagePhoto
import net.waffelo.koboldpress.ui.collage.bitmap

/** A document and its pixels, on their way from the collage or label screen to the editor. */
class HandOff(
    val document: Document,
    val bitmaps: Map<String, Bitmap>,
    /** Labels print without it: the shadow lift turns black text grey. */
    val autoCorrect: Boolean = true,
)

fun handOff(collage: Collage<CollagePhoto>): HandOff {
    val bitmaps = mutableMapOf<String, Bitmap>()
    val document =
        collage.toDocument {
            val source = "collage-${bitmaps.size}"
            bitmaps[source] = it.bitmap
            Photo(source, it.bitmap.width, it.bitmap.height)
        }
    return HandOff(document, bitmaps)
}
