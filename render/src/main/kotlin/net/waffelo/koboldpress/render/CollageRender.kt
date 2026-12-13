package net.waffelo.koboldpress.render

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import net.waffelo.koboldpress.document.PageSize
import net.waffelo.koboldpress.document.collage.Cell
import net.waffelo.koboldpress.document.collage.Collage
import net.waffelo.koboldpress.document.collage.fitPhoto
import net.waffelo.koboldpress.document.raster.PrinterRaster
import net.waffelo.koboldpress.document.raster.Raster

private const val QUARTER_DEGREES = 90f
private const val HALF = 0.5f

/** Draws the filled slots on [canvas], at [scale] pixels per millimetre. The preview and the print share this. */
fun <P> drawCollage(
    canvas: Canvas,
    collage: Collage<P>,
    scale: Float,
    smooth: Boolean = false,
    bitmapOf: (P) -> Bitmap,
) {
    val corner = collage.corner * scale
    collage.slots.zip(collage.shown).forEach { (slot, cell) ->
        val target =
            RectF(slot.x * scale, slot.y * scale, (slot.x + slot.width) * scale, (slot.y + slot.height) * scale)
        cell.photo?.let {
            val bitmap = if (smooth) shrink(bitmapOf(it), cell, target) else bitmapOf(it)
            drawCell(canvas, bitmap, cell, target, corner)
        }
    }
}

/** Bilinear filtering aliases below half size, so halve the photo until it is drawn above that. */
private fun shrink(
    bitmap: Bitmap,
    cell: Cell<*>,
    target: RectF,
): Bitmap {
    var small = bitmap
    while (
        fitPhoto(
            small.width,
            small.height,
            target.width(),
            target.height(),
            cell.quarterTurns,
            cell.zoom,
        ).scale < HALF &&
        small.width > 1 &&
        small.height > 1
    ) {
        small = small.scale(small.width / 2, small.height / 2)
    }
    return small
}

private fun drawCell(
    canvas: Canvas,
    bitmap: Bitmap,
    cell: Cell<*>,
    target: RectF,
    corner: Float,
) {
    val fit = fitPhoto(bitmap.width, bitmap.height, target.width(), target.height(), cell.quarterTurns, cell.zoom)
    val matrix = Matrix()
    matrix.postTranslate(-bitmap.width / 2f, -bitmap.height / 2f)
    matrix.postRotate(QUARTER_DEGREES * cell.quarterTurns)
    matrix.postScale(fit.scale, fit.scale)
    matrix.postTranslate(target.centerX() + cell.panX * fit.maxX, target.centerY() + cell.panY * fit.maxY)
    val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    shader.setLocalMatrix(matrix)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    paint.shader = shader
    canvas.drawRoundRect(target, corner, corner, paint)
}

/** The collage on a white 1280x1920 page. */
fun <P> composeCollage(
    collage: Collage<P>,
    bitmapOf: (P) -> Bitmap,
): Raster {
    val width = PrinterRaster.PAGE_WIDTH
    val height = PrinterRaster.PAGE_HEIGHT
    val page = createBitmap(width, height)
    val canvas = Canvas(page)
    canvas.drawColor(Color.WHITE)
    drawCollage(canvas, collage, width / PageSize.WIDTH_MM.toFloat(), smooth = true, bitmapOf)
    val pixels = IntArray(width * height)
    page.getPixels(pixels, 0, width, 0, 0, width, height)
    page.recycle()
    return Raster(width, height, pixels)
}
