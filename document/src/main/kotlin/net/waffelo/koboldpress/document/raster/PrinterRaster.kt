// The literals are the codec and colour formulas themselves.
@file:Suppress("MagicNumber")

package net.waffelo.koboldpress.document.raster

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Turns a composed 1280x1920 page into the raster the printer expects: resampled to the non-square content
 * area, placed on a white sheet, rotated 180 degrees and bled over the top and bottom edges.
 * Port of `zoemini/image.py` in m4mmon/canon_zoemini2 (MIT); see protocol.md for the format.
 */
object PrinterRaster {
    const val PAGE_WIDTH = 1280
    const val PAGE_HEIGHT = 1920
    const val SHEET_WIDTH = 640
    const val SHEET_HEIGHT = 1608
    private const val CONTENT_WIDTH = 634
    private const val CONTENT_HEIGHT = 1596
    private const val LEFT = (SHEET_WIDTH - CONTENT_WIDTH) / 2
    private const val TOP = (SHEET_HEIGHT - CONTENT_HEIGHT) / 2
    private const val SHIFT = 4
    private const val BLEED_TOP_ROWS = SHEET_WIDTH - CONTENT_WIDTH + SHIFT
    private const val LANCZOS_RADIUS = 3.0
    private const val WHITE = -1

    fun prepare(page: Raster): Raster {
        require(page.width == PAGE_WIDTH && page.height == PAGE_HEIGHT) { "page must be 1280x1920" }
        val content = resize(page, CONTENT_WIDTH, CONTENT_HEIGHT)
        val rotated = Raster(SHEET_WIDTH, SHEET_HEIGHT, IntArray(SHEET_WIDTH * SHEET_HEIGHT) { WHITE })
        for (y in 0 until CONTENT_HEIGHT) {
            for (x in 0 until CONTENT_WIDTH) {
                rotated[SHEET_WIDTH - 1 - (x + LEFT), SHEET_HEIGHT - 1 - (y + TOP)] = content[x, y]
            }
        }
        return bleed(rotated)
    }

    private fun bleed(source: Raster): Raster {
        val out = Raster(SHEET_WIDTH, SHEET_HEIGHT, source.argb.copyOf())

        fun copyRow(
            from: Int,
            to: Int,
        ) = source.argb.copyInto(out.argb, to * SHEET_WIDTH, from * SHEET_WIDTH, (from + 1) * SHEET_WIDTH)

        for (y in SHIFT until SHEET_HEIGHT) copyRow(y - SHIFT, y)
        for (y in 0 until BLEED_TOP_ROWS) copyRow(TOP, y)
        for (y in SHEET_HEIGHT - SHIFT until SHEET_HEIGHT) copyRow(TOP + CONTENT_HEIGHT - 1, y)
        return out
    }

    /** Separable Lanczos-3, the filter Pillow uses in the reference implementation. */
    private fun resize(
        source: Raster,
        width: Int,
        height: Int,
    ): Raster {
        val horizontal = Raster(width, source.height)
        val columns = weights(source.width, width)
        for (y in 0 until source.height) {
            for (x in 0 until width) horizontal[x, y] = blend(columns[x]) { source[it, y] }
        }
        val out = Raster(width, height)
        val rows = weights(source.height, height)
        for (y in 0 until height) {
            for (x in 0 until width) out[x, y] = blend(rows[y]) { horizontal[x, it] }
        }
        return out
    }

    private class Taps(
        val first: Int,
        val weights: FloatArray,
    )

    private fun weights(
        from: Int,
        to: Int,
    ): Array<Taps> {
        val scale = from.toDouble() / to
        val filterScale = maxOf(scale, 1.0)
        val support = LANCZOS_RADIUS * filterScale
        return Array(to) { i ->
            val center = (i + 0.5) * scale
            val first = maxOf(floor(center - support).toInt(), 0)
            val last = minOf(ceil(center + support).toInt(), from)
            val raw = DoubleArray(last - first) { lanczos((first + it + 0.5 - center) / filterScale) }
            val sum = raw.sum()
            Taps(first, FloatArray(raw.size) { (raw[it] / sum).toFloat() })
        }
    }

    @Suppress("ReturnCount")
    private fun lanczos(x: Double): Double {
        if (x == 0.0) return 1.0
        if (abs(x) >= LANCZOS_RADIUS) return 0.0
        val px = PI * x
        return LANCZOS_RADIUS * sin(px) * sin(px / LANCZOS_RADIUS) / (px * px)
    }

    private inline fun blend(
        taps: Taps,
        pixel: (Int) -> Int,
    ): Int {
        var r = 0f
        var g = 0f
        var b = 0f
        for (i in taps.weights.indices) {
            val argb = pixel(taps.first + i)
            val w = taps.weights[i]
            r += w * (argb shr 16 and 0xFF)
            g += w * (argb shr 8 and 0xFF)
            b += w * (argb and 0xFF)
        }
        return rgb(r.roundToInt(), g.roundToInt(), b.roundToInt())
    }
}

internal fun rgb(
    r: Int,
    g: Int,
    b: Int,
): Int = (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
