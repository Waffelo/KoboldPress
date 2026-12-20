package net.waffelo.koboldpress.render

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import net.waffelo.koboldpress.document.PageSize
import net.waffelo.koboldpress.document.collage.fitPhoto
import net.waffelo.koboldpress.document.raster.PrinterRaster
import net.waffelo.koboldpress.document.raster.Raster
import net.waffelo.koboldpress.document.sticker.Arc
import net.waffelo.koboldpress.document.sticker.Circle
import net.waffelo.koboldpress.document.sticker.Face
import net.waffelo.koboldpress.document.sticker.Sticker
import net.waffelo.koboldpress.document.sticker.StickerSheet
import kotlin.math.PI

private const val QUARTER_DEGREES = 90f
private const val HALF_TURN = 180f
private const val MARGIN_MM = 1.8f
private const val MAX_TEXT_MM = 5f
private const val ARC_SHARE = 0.9f
private const val CAP_SHARE = 0.72f
private const val OUTLINE_SHARE = 0.18f
private const val LINE_MM = 0.2f
private const val CROSS_MM = 5f
private const val DARK = 0xFF111111.toInt()
private const val LIGHT = 0xFFFFFFFF.toInt()

/**
 * Draws both circles' artwork on [canvas], at [scale] pixels per millimetre, each clipped to its circle plus the
 * bleed. [offsetX] and [offsetY] are the printer's saved shift in millimetres. The preview and the print share this.
 */
fun <P> drawSticker(
    canvas: Canvas,
    sticker: Sticker<P>,
    scale: Float,
    offsetX: Float,
    offsetY: Float,
    typeface: Typeface,
    bitmapOf: (P) -> Bitmap,
) {
    StickerSheet.circles(offsetX, offsetY).zip(sticker.faces).forEach { (circle, face) ->
        val reach = (circle.radius + StickerSheet.BLEED_MM) * scale
        canvas.withSave {
            clipPath(Path().apply { addCircle(circle.cx * scale, circle.cy * scale, reach, Path.Direction.CW) })
            face.photo?.let { drawFacePhoto(canvas, bitmapOf(it), face, circle, scale) }
            if (face.text.isNotBlank()) drawArcText(canvas, face, circle, scale, typeface)
        }
    }
}

private fun drawFacePhoto(
    canvas: Canvas,
    bitmap: Bitmap,
    face: Face<*>,
    circle: Circle,
    scale: Float,
) {
    val side = 2 * (circle.radius + StickerSheet.BLEED_MM) * scale
    val fit = fitPhoto(bitmap.width, bitmap.height, side, side, face.quarterTurns, face.zoom)
    val matrix = Matrix()
    matrix.postTranslate(-bitmap.width / 2f, -bitmap.height / 2f)
    matrix.postRotate(QUARTER_DEGREES * face.quarterTurns)
    matrix.postScale(fit.scale, fit.scale)
    matrix.postTranslate(circle.cx * scale + face.panX * fit.maxX, circle.cy * scale + face.panY * fit.maxY)
    val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    shader.setLocalMatrix(matrix)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    paint.shader = shader
    canvas.drawRect(
        RectF(
            circle.cx * scale - side / 2,
            circle.cy * scale - side / 2,
            circle.cx * scale + side / 2,
            circle.cy * scale + side / 2,
        ),
        paint,
    )
}

/** Text along the rim, inside the cut line, shrunk until it fits on half the circle. */
private fun drawArcText(
    canvas: Canvas,
    face: Face<*>,
    circle: Circle,
    scale: Float,
    typeface: Typeface,
) {
    val paint =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.typeface = typeface
            strokeJoin = Paint.Join.ROUND
            textSize = 1f
        }
    val rim = (circle.radius - MARGIN_MM) * scale
    val top = face.arc == Arc.Top
    // Top letters stand on the path with their tops outward; bottom letters hang from it, tops toward the centre.
    val roomed = if (top) rim - MAX_TEXT_MM * CAP_SHARE * scale else rim
    val fitted = (PI.toFloat() * roomed * ARC_SHARE) / paint.measureText(face.text)
    paint.textSize = minOf(fitted, MAX_TEXT_MM * scale)
    val radius = if (top) rim - paint.textSize * CAP_SHARE else rim
    val box =
        RectF(
            circle.cx * scale - radius,
            circle.cy * scale - radius,
            circle.cx * scale + radius,
            circle.cy * scale + radius,
        )
    val path = Path().apply { addArc(box, HALF_TURN, if (top) HALF_TURN else -HALF_TURN) }
    // Start so the text is centred on the arc; drawTextOnPath does not centre a text that is wider than a point.
    val along = (PI.toFloat() * radius - paint.measureText(face.text)) / 2
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = paint.textSize * OUTLINE_SHARE
    paint.color = if (face.light) DARK else LIGHT
    canvas.drawTextOnPath(face.text, path, along, 0f, paint)
    paint.style = Paint.Style.FILL
    paint.color = if (face.light) LIGHT else DARK
    canvas.drawTextOnPath(face.text, path, along, 0f, paint)
}

/** The artwork on a white 1280x1920 page. */
fun <P> composeSticker(
    sticker: Sticker<P>,
    offsetX: Float,
    offsetY: Float,
    typeface: Typeface,
    bitmapOf: (P) -> Bitmap,
): Raster = page { canvas, scale -> drawSticker(canvas, sticker, scale, offsetX, offsetY, typeface, bitmapOf) }

/**
 * Thin outlines and crosshairs where the circles should be, with no offset applied. Measure how far the real
 * cut circles sit from the lines to find the offset.
 */
fun composeCalibrationSheet(): Raster =
    page { canvas, scale ->
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = LINE_MM * scale
                color = Color.BLACK
            }
        StickerSheet.circles().forEach {
            canvas.drawCircle(it.cx * scale, it.cy * scale, it.radius * scale, paint)
            canvas.drawLine((it.cx - CROSS_MM) * scale, it.cy * scale, (it.cx + CROSS_MM) * scale, it.cy * scale, paint)
            canvas.drawLine(it.cx * scale, (it.cy - CROSS_MM) * scale, it.cx * scale, (it.cy + CROSS_MM) * scale, paint)
        }
    }

private fun page(draw: (Canvas, Float) -> Unit): Raster {
    val width = PrinterRaster.PAGE_WIDTH
    val height = PrinterRaster.PAGE_HEIGHT
    val page = createBitmap(width, height)
    val canvas = Canvas(page)
    canvas.drawColor(Color.WHITE)
    draw(canvas, width / PageSize.WIDTH_MM.toFloat())
    val pixels = IntArray(width * height)
    page.getPixels(pixels, 0, width, 0, 0, width, height)
    page.recycle()
    return Raster(width, height, pixels)
}
