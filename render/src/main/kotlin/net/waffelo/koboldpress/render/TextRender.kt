package net.waffelo.koboldpress.render

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.graphics.withScale
import net.waffelo.koboldpress.document.editor.TextAlignment
import net.waffelo.koboldpress.document.editor.TextStyle

// Text is laid out at this size and then scaled into the layer's box.
private const val SIZE = 100f
private const val PAD = 15f
private const val OUTLINE = 12f
private const val SHADOW_OFFSET = 5f
private const val SHADOW_BLUR = 6f

// Bold and italic are drawn by the renderer, so that they work with every font, imported ones too.
private const val SLANT = -0.22f
private const val SHADOW_COLOR = 0x80000000.toInt()

private class TextLayout(
    style: TextStyle,
    typeface: Typeface,
) {
    val paint =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.typeface = typeface
            textSize = SIZE
            isFakeBoldText = style.bold
            textSkewX = if (style.italic) SLANT else 0f
            strokeJoin = Paint.Join.ROUND
            textAlign =
                when (style.align) {
                    TextAlignment.Left -> Paint.Align.LEFT
                    TextAlignment.Center -> Paint.Align.CENTER
                    TextAlignment.Right -> Paint.Align.RIGHT
                }
        }
    val lines = style.text.split('\n')

    // Slanted letters lean out of their measured width.
    private val lean = if (style.italic) -SLANT * SIZE else 0f
    val pad = PAD + lean / 2
    val width = lines.maxOf { paint.measureText(it) } + 2 * pad
    val height = lines.size * paint.fontSpacing + 2 * PAD
}

/** Width over height of the box that holds the text. */
fun textAspect(
    style: TextStyle,
    typeface: Typeface,
): Float = TextLayout(style, typeface).run { width / height }

/** Draws the text centred on the origin, as large as fits [width] x [height] px: outline under fill. */
internal fun drawText(
    canvas: Canvas,
    style: TextStyle,
    typeface: Typeface,
    width: Float,
    height: Float,
) {
    val layout = TextLayout(style, typeface)
    val paint = layout.paint
    val scale = minOf(width / layout.width, height / layout.height)
    val x =
        when (style.align) {
            TextAlignment.Left -> layout.pad - layout.width / 2
            TextAlignment.Center -> 0f
            TextAlignment.Right -> layout.width / 2 - layout.pad
        }
    val first = PAD - layout.height / 2 - paint.fontMetrics.ascent

    fun pass(shadow: Boolean) {
        if (shadow) paint.setShadowLayer(SHADOW_BLUR, SHADOW_OFFSET, SHADOW_OFFSET, SHADOW_COLOR)
        layout.lines.forEachIndexed { i, line -> canvas.drawText(line, x, first + i * paint.fontSpacing, paint) }
        paint.clearShadowLayer()
    }

    canvas.withScale(scale, scale) {
        style.outline?.let {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = OUTLINE
            paint.color = it
            pass(style.shadow)
        }
        paint.style = Paint.Style.FILL
        paint.color = style.color
        pass(style.shadow && style.outline == null)
    }
}
