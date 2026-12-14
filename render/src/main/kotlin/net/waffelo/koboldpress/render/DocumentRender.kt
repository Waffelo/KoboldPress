package net.waffelo.koboldpress.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.graphics.withTranslation
import net.waffelo.koboldpress.document.editor.Document
import net.waffelo.koboldpress.document.editor.ImageLayer
import net.waffelo.koboldpress.document.editor.PAGE_HEIGHT
import net.waffelo.koboldpress.document.editor.PAGE_WIDTH
import net.waffelo.koboldpress.document.editor.TextLayer
import net.waffelo.koboldpress.document.raster.PrinterRaster
import net.waffelo.koboldpress.document.raster.Raster
import kotlin.math.roundToInt

private const val HALF = 0.5f

/** Draws the page on [canvas], at [scale] pixels per millimetre. The editor and the print share this. */
fun drawDocument(
    canvas: Canvas,
    document: Document,
    scale: Float,
    smooth: Boolean = false,
    typefaceOf: (String) -> Typeface,
    bitmapOf: (String) -> Bitmap,
) {
    val background = Paint()
    background.color = document.background
    canvas.drawRect(0f, 0f, PAGE_WIDTH * scale, PAGE_HEIGHT * scale, background)
    document.layers.filterNot { it.hidden }.forEach { layer ->
        when (layer) {
            is ImageLayer -> drawLayer(canvas, layer, scale, smooth, bitmapOf(layer.source))
            is TextLayer -> drawTextLayer(canvas, layer, scale, typefaceOf(layer.style.font))
        }
    }
}

private fun drawLayer(
    canvas: Canvas,
    layer: ImageLayer,
    scale: Float,
    smooth: Boolean,
    photo: Bitmap,
) {
    val t = layer.transform
    val width = t.width * scale
    val height = t.height * scale
    val bitmap = if (smooth) shrink(photo, layer, width, height) else photo
    val crop = layer.crop
    val source =
        Rect(
            (crop.left * bitmap.width).roundToInt(),
            (crop.top * bitmap.height).roundToInt(),
            (crop.right * bitmap.width).roundToInt(),
            (crop.bottom * bitmap.height).roundToInt(),
        )
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    paint.colorFilter = ColorMatrixColorFilter(layer.adjustments.colorMatrix())
    canvas.withTranslation(t.cx * scale, t.cy * scale) {
        rotate(t.rotation)
        scale(if (t.flipH) -1f else 1f, if (t.flipV) -1f else 1f)
        drawBitmap(bitmap, source, RectF(-width / 2, -height / 2, width / 2, height / 2), paint)
    }
}

private fun drawTextLayer(
    canvas: Canvas,
    layer: TextLayer,
    scale: Float,
    typeface: Typeface,
) {
    val t = layer.transform
    canvas.withTranslation(t.cx * scale, t.cy * scale) {
        rotate(t.rotation)
        drawText(this, layer.style, typeface, t.width * scale, t.height * scale)
    }
}

/** Bilinear filtering aliases below half size, so halve the photo until it is drawn above that. */
private fun shrink(
    photo: Bitmap,
    layer: ImageLayer,
    width: Float,
    height: Float,
): Bitmap {
    val crop = layer.crop
    var small = photo

    fun tooBig() =
        width < small.width * (crop.right - crop.left) * HALF &&
            height < small.height * (crop.bottom - crop.top) * HALF
    while (tooBig() && minOf(small.width, small.height) > 1) {
        small = small.scale(small.width / 2, small.height / 2)
    }
    return small
}

/** The document on a 1280x1920 page. */
fun composeDocument(
    document: Document,
    typefaceOf: (String) -> Typeface,
    bitmapOf: (String) -> Bitmap,
): Raster {
    val width = PrinterRaster.PAGE_WIDTH
    val height = PrinterRaster.PAGE_HEIGHT
    val page = createBitmap(width, height)
    val canvas = Canvas(page)
    canvas.drawColor(Color.WHITE)
    drawDocument(canvas, document, width / PAGE_WIDTH, smooth = true, typefaceOf, bitmapOf)
    val pixels = IntArray(width * height)
    page.getPixels(pixels, 0, width, 0, 0, width, height)
    page.recycle()
    return Raster(width, height, pixels)
}
