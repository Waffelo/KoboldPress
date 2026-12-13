package net.waffelo.koboldpress.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import net.waffelo.koboldpress.document.raster.PrinterRaster
import net.waffelo.koboldpress.document.raster.Raster

private const val QUARTER_DEGREES = 90f

/** Draws [photo] on a white 1280x1920 page. */
fun composePage(
    photo: Bitmap,
    mode: FitMode,
    quarterTurns: Int,
): Raster {
    val width = PrinterRaster.PAGE_WIDTH
    val height = PrinterRaster.PAGE_HEIGHT
    val place = placement(photo.width, photo.height, mode, quarterTurns)
    val page = createBitmap(width, height)
    val canvas = Canvas(page)
    canvas.drawColor(Color.WHITE)
    canvas.translate(width / 2f, height / 2f)
    canvas.rotate(QUARTER_DEGREES * place.quarterTurns)
    val sideways = place.quarterTurns % 2 == 1
    val halfWidth = (if (sideways) place.height else place.width) / 2f
    val halfHeight = (if (sideways) place.width else place.height) / 2f
    val target = RectF(-halfWidth, -halfHeight, halfWidth, halfHeight)
    canvas.drawBitmap(photo, null, target, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    val pixels = IntArray(width * height)
    page.getPixels(pixels, 0, width, 0, 0, width, height)
    page.recycle()
    return Raster(width, height, pixels)
}
