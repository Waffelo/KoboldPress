package net.waffelo.koboldpress.ui.sticker

import android.content.Context
import android.graphics.Typeface
import androidx.core.net.toUri
import net.waffelo.koboldpress.document.raster.Raster
import net.waffelo.koboldpress.document.sticker.Sticker
import net.waffelo.koboldpress.render.Fonts
import net.waffelo.koboldpress.render.composeCalibrationSheet
import net.waffelo.koboldpress.render.composeSticker
import net.waffelo.koboldpress.render.decodePhoto
import net.waffelo.koboldpress.ui.collage.BitmapPhoto
import net.waffelo.koboldpress.ui.collage.CollagePhoto
import net.waffelo.koboldpress.ui.collage.bitmap

/** The pixels behind a sticker sheet. [load] and the page calls block: keep them off the main thread. */
interface StickerPhotos {
    fun load(uri: String): CollagePhoto

    fun typeface(): Typeface

    fun page(
        sticker: Sticker<CollagePhoto>,
        offsetX: Float,
        offsetY: Float,
    ): Raster

    fun calibrationPage(): Raster
}

// shortcut: a photo zoomed far into a 33 mm circle gets upscaled; decode larger if prints look soft.
private const val MAX_SIDE = 2048
private const val FONT = "NotoSans"

class AndroidStickerPhotos(
    private val context: Context,
) : StickerPhotos {
    private val fonts = Fonts(context)

    override fun load(uri: String): CollagePhoto = BitmapPhoto(decodePhoto(context, uri.toUri(), MAX_SIDE))

    override fun typeface(): Typeface = fonts.typeface(FONT)

    override fun page(
        sticker: Sticker<CollagePhoto>,
        offsetX: Float,
        offsetY: Float,
    ): Raster = composeSticker(sticker, offsetX, offsetY, typeface()) { it.bitmap }

    override fun calibrationPage(): Raster = composeCalibrationSheet()
}
