package net.waffelo.koboldpress.ui.collage

import android.content.Context
import android.graphics.Bitmap
import androidx.core.net.toUri
import net.waffelo.koboldpress.document.collage.Collage
import net.waffelo.koboldpress.document.raster.Raster
import net.waffelo.koboldpress.render.composeCollage
import net.waffelo.koboldpress.render.decodePhoto

/** A decoded photo, opaque to the view model. */
interface CollagePhoto

class BitmapPhoto(
    val bitmap: Bitmap,
) : CollagePhoto

val CollagePhoto.bitmap: Bitmap get() = (this as BitmapPhoto).bitmap

/** Both calls block: keep them off the main thread. */
interface CollagePhotos {
    fun load(uri: String): CollagePhoto

    fun page(collage: Collage<CollagePhoto>): Raster
}

// shortcut: a slot zoomed far in gets upscaled; decode larger if prints look soft.
private const val MAX_SIDE = 2048

class AndroidCollagePhotos(
    private val context: Context,
) : CollagePhotos {
    override fun load(uri: String): CollagePhoto = BitmapPhoto(decodePhoto(context, uri.toUri(), MAX_SIDE))

    override fun page(collage: Collage<CollagePhoto>): Raster = composeCollage(collage) { it.bitmap }
}
