// The literals are the codec and colour formulas themselves.
@file:Suppress("MagicNumber")

package net.waffelo.koboldpress.document.raster

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Correction for ZINK paper, which crushes shadows and washes out colour. [gamma] below 1 lifts the shadows,
 * [saturation] and [contrast] are factors, [sharpen] is the unsharp mask amount. All tunable in one place.
 */
data class ZinkProfile(
    val gamma: Float,
    val saturation: Float,
    val contrast: Float,
    val sharpen: Float,
) {
    fun apply(source: Raster): Raster {
        val curve =
            IntArray(256) {
                val lifted = 255f * (it / 255f).pow(gamma)
                ((lifted - MID) * contrast + MID).roundToInt().coerceIn(0, 255)
            }
        val toned = Raster(source.width, source.height, IntArray(source.argb.size) { tone(source.argb[it], curve) })
        return if (sharpen > 0f) unsharp(toned) else toned
    }

    private fun tone(
        argb: Int,
        curve: IntArray,
    ): Int {
        val r = curve[argb shr 16 and 0xFF]
        val g = curve[argb shr 8 and 0xFF]
        val b = curve[argb and 0xFF]
        val grey = 0.299f * r + 0.587f * g + 0.114f * b

        fun saturate(channel: Int) = (grey + (channel - grey) * saturation).roundToInt()
        return rgb(saturate(r), saturate(g), saturate(b))
    }

    /** Adds back the difference to a box blur of [RADIUS], skipping differences below [THRESHOLD] (noise). */
    private fun unsharp(source: Raster): Raster {
        val blurred = blur(blur(source, 1, 0), 0, 1)
        return Raster(
            source.width,
            source.height,
            IntArray(source.argb.size) { i ->
                val argb = source.argb[i]
                val soft = blurred.argb[i]

                fun channel(shift: Int): Int {
                    val value = argb shr shift and 0xFF
                    val difference = value - (soft shr shift and 0xFF)
                    return if (abs(difference) < THRESHOLD) value else value + (difference * sharpen).roundToInt()
                }
                rgb(channel(16), channel(8), channel(0))
            },
        )
    }

    private fun blur(
        source: Raster,
        dx: Int,
        dy: Int,
    ): Raster {
        val out = Raster(source.width, source.height)
        for (y in 0 until source.height) {
            for (x in 0 until source.width) {
                var r = 0
                var g = 0
                var b = 0
                for (k in -RADIUS..RADIUS) {
                    val argb =
                        source[(x + k * dx).coerceIn(0, source.width - 1), (y + k * dy).coerceIn(0, source.height - 1)]
                    r += argb shr 16 and 0xFF
                    g += argb shr 8 and 0xFF
                    b += argb and 0xFF
                }
                out[x, y] = rgb(r / TAPS, g / TAPS, b / TAPS)
            }
        }
        return out
    }

    companion object {
        /** Tone and sharpening from m4mmon's tool, plus the slight saturation and contrast the spec asks for. */
        val Default = ZinkProfile(gamma = 0.85f, saturation = 1.08f, contrast = 1.03f, sharpen = 0.5f)

        private const val MID = 127.5f
        private const val RADIUS = 3
        private const val TAPS = RADIUS * 2 + 1
        private const val THRESHOLD = 2
    }
}
