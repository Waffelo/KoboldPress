package net.waffelo.koboldpress.document.raster

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue

class ZinkProfileTest {
    private val source = Raster(16, 16, IntArray(256) { (0xFF shl 24) or (it * 0x000100 + 0x40) })

    @Test
    fun `neutral values leave the image unchanged`() {
        val neutral = ZinkProfile(gamma = 1f, saturation = 1f, contrast = 1f, sharpen = 0f)
        assertContentEquals(source.argb, neutral.apply(source).argb)
    }

    /** The straightforward definition of the mask, to check the fast one against. */
    private fun naiveUnsharp(
        src: Raster,
        amount: Float,
    ): IntArray {
        fun blur(
            from: Raster,
            dx: Int,
            dy: Int,
        ) = Raster(from.width, from.height).also { out ->
            for (y in 0 until from.height) {
                for (x in 0 until from.width) {
                    var pixel = 0xFF shl 24
                    for (shift in intArrayOf(16, 8, 0)) {
                        val sum =
                            (-3..3).sumOf {
                                val sx = (x + it * dx).coerceIn(0, from.width - 1)
                                val sy = (y + it * dy).coerceIn(0, from.height - 1)
                                from[sx, sy] shr shift and 0xFF
                            }
                        pixel = pixel or (sum / 7 shl shift)
                    }
                    out[x, y] = pixel
                }
            }
        }
        val soft = blur(blur(src, 1, 0), 0, 1)
        return IntArray(src.argb.size) { i ->
            var pixel = 0xFF shl 24
            for (shift in intArrayOf(16, 8, 0)) {
                val value = src.argb[i] shr shift and 0xFF
                val difference = value - (soft.argb[i] shr shift and 0xFF)
                val sharp = if (abs(difference) < 2) value else value + (difference * amount).roundToInt()
                pixel = pixel or (sharp.coerceIn(0, 255) shl shift)
            }
            pixel
        }
    }

    @Test
    fun `sharpening matches its definition, edges included`() {
        val random = Random(1)
        for ((width, height) in listOf(23 to 17, 3 to 2, 1 to 9)) {
            val noise = Raster(width, height, IntArray(width * height) { random.nextInt() or (0xFF shl 24) })
            val profile = ZinkProfile(gamma = 1f, saturation = 1f, contrast = 1f, sharpen = 0.5f)
            assertContentEquals(naiveUnsharp(noise, 0.5f), profile.apply(noise).argb, "${width}x$height")
        }
    }

    @Test
    fun `default lifts the shadows`() {
        val dark = Raster(8, 8, IntArray(64) { 0xFF303030.toInt() })
        assertTrue((ZinkProfile.Default.apply(dark)[4, 4] and 0xFF) > 0x30)
    }
}
