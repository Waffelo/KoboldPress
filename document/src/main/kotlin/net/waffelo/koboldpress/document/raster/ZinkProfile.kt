// The literals are the codec and colour formulas themselves.
@file:Suppress("MagicNumber")

package net.waffelo.koboldpress.document.raster

import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Correction for ZINK paper, which crushes shadows and washes out colour. [gamma] below 1 lifts the shadows,
 * [saturation] and [contrast] are factors, [sharpen] is the unsharp mask amount. [warmth] lifts the red
 * midtones and lowers the blue ones; black and white stay as they are. All tunable in one place.
 */
data class ZinkProfile(
    val gamma: Float,
    val saturation: Float,
    val contrast: Float,
    val sharpen: Float,
    val warmth: Float = 0f,
) {
    fun apply(source: Raster): Raster {
        val red = curve(gamma / (1f + warmth))
        val green = curve(gamma)
        val blue = curve(gamma * (1f + warmth))
        val pixels = IntArray(source.argb.size) { tone(source.argb[it], red, green, blue) }
        val toned = Raster(source.width, source.height, pixels)
        return if (sharpen > 0f) unsharp(toned) else toned
    }

    private fun curve(power: Float) =
        IntArray(256) {
            val lifted = 255f * (it / 255f).pow(power)
            ((lifted - MID) * contrast + MID).roundToInt().coerceIn(0, 255)
        }

    private fun tone(
        argb: Int,
        red: IntArray,
        green: IntArray,
        blue: IntArray,
    ): Int {
        val r = red[argb shr 16 and 0xFF]
        val g = green[argb shr 8 and 0xFF]
        val b = blue[argb and 0xFF]
        val grey = 0.299f * r + 0.587f * g + 0.114f * b
        return rgb(
            (grey + (r - grey) * saturation).roundToInt(),
            (grey + (g - grey) * saturation).roundToInt(),
            (grey + (b - grey) * saturation).roundToInt(),
        )
    }

    /**
     * Adds back the difference to a box blur of [RADIUS], skipping differences below [THRESHOLD] (noise).
     * Running sums over plain arrays: a debuggable app does not inline calls, and a call per sample took
     * half a minute on the phone.
     */
    private fun unsharp(source: Raster): Raster {
        val width = source.width
        val height = source.height
        val pixels = source.argb
        val rows = blurRows(source)
        val out = IntArray(pixels.size)
        // Per column, the sum of the row-blurred samples in the window around the current row.
        val sums = IntArray(width * CHANNELS)
        for (k in -RADIUS..RADIUS) addRow(sums, rows, k.coerceIn(0, height - 1) * width, 1)
        for (y in 0 until height) {
            val offset = y * width
            for (x in 0 until width) {
                val argb = pixels[offset + x]
                val c = x * CHANNELS
                out[offset + x] =
                    OPAQUE or
                    (sharpened(argb shr 16 and 0xFF, sums[c] / TAPS) shl 16) or
                    (sharpened(argb shr 8 and 0xFF, sums[c + 1] / TAPS) shl 8) or
                    sharpened(argb and 0xFF, sums[c + 2] / TAPS)
            }
            addRow(sums, rows, minOf(y + RADIUS + 1, height - 1) * width, 1)
            addRow(sums, rows, maxOf(y - RADIUS, 0) * width, -1)
        }
        return Raster(width, height, out)
    }

    private fun sharpened(
        value: Int,
        soft: Int,
    ): Int {
        val difference = value - soft
        if (difference < THRESHOLD && difference > -THRESHOLD) return value
        val sharp = value + (difference * sharpen).roundToInt()
        return if (sharp < 0) {
            0
        } else if (sharp > 0xFF) {
            0xFF
        } else {
            sharp
        }
    }

    private fun addRow(
        sums: IntArray,
        rows: IntArray,
        offset: Int,
        sign: Int,
    ) {
        for (x in 0 until sums.size / CHANNELS) {
            val argb = rows[offset + x]
            val c = x * CHANNELS
            sums[c] += sign * (argb shr 16 and 0xFF)
            sums[c + 1] += sign * (argb shr 8 and 0xFF)
            sums[c + 2] += sign * (argb and 0xFF)
        }
    }

    /** The horizontal half of the box blur, edge pixels repeating past the border. */
    private fun blurRows(source: Raster): IntArray {
        val width = source.width
        val pixels = source.argb
        val out = IntArray(pixels.size)
        for (y in 0 until source.height) {
            val offset = y * width
            var r = 0
            var g = 0
            var b = 0
            for (k in -RADIUS..RADIUS) {
                val argb = pixels[offset + k.coerceIn(0, width - 1)]
                r += argb shr 16 and 0xFF
                g += argb shr 8 and 0xFF
                b += argb and 0xFF
            }
            for (x in 0 until width) {
                out[offset + x] = ((r / TAPS) shl 16) or ((g / TAPS) shl 8) or (b / TAPS)
                val enter = x + RADIUS + 1
                val leave = x - RADIUS
                val added = pixels[offset + if (enter < width) enter else width - 1]
                val removed = pixels[offset + if (leave > 0) leave else 0]
                r += (added shr 16 and 0xFF) - (removed shr 16 and 0xFF)
                g += (added shr 8 and 0xFF) - (removed shr 8 and 0xFF)
                b += (added and 0xFF) - (removed and 0xFF)
            }
        }
        return out
    }

    companion object {
        /**
         * Tone and sharpening from m4mmon's tool, plus the slight saturation and contrast the spec asks for.
         * The warmth counters the cold look of the first real prints.
         */
        val Default =
            ZinkProfile(gamma = 0.85f, saturation = 1.08f, contrast = 1.03f, sharpen = 0.5f, warmth = 0.08f)

        private const val MID = 127.5f
        private const val RADIUS = 3
        private const val TAPS = RADIUS * 2 + 1
        private const val THRESHOLD = 2
        private const val CHANNELS = 3
        private const val OPAQUE = -0x1000000
    }
}
