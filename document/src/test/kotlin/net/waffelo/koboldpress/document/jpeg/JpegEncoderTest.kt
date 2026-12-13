package net.waffelo.koboldpress.document.jpeg

import net.waffelo.koboldpress.document.raster.Raster
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class JpegEncoderTest {
    private fun gradient(
        width: Int,
        height: Int,
    ) = Raster(width, height).also { r ->
        for (y in 0 until height) {
            for (x in 0 until width) {
                val red = x * 255 / width
                val green = y * 255 / height
                r[x, y] = (0xFF shl 24) or (red shl 16) or (green shl 8) or (255 - red)
            }
        }
    }

    /** Marker code to segment body, up to the start of scan. */
    private fun segments(jpeg: ByteArray): Map<Int, ByteArray> {
        val out = mutableMapOf<Int, ByteArray>()
        var i = 2
        while (i < jpeg.size) {
            val marker = jpeg[i + 1].toInt() and 0xFF
            val length = (jpeg[i + 2].toInt() and 0xFF shl 8) or (jpeg[i + 3].toInt() and 0xFF)
            out[marker] = jpeg.copyOfRange(i + 4, i + 2 + length)
            if (marker == 0xDA) break
            i += 2 + length
        }
        return out
    }

    private fun meanError(
        source: Raster,
        jpeg: ByteArray,
    ): Double {
        val decoded = ImageIO.read(ByteArrayInputStream(jpeg))
        assertEquals(source.width, decoded.width)
        assertEquals(source.height, decoded.height)
        var sum = 0L
        for (y in 0 until source.height) {
            for (x in 0 until source.width) {
                val a = source[x, y]
                val b = decoded.getRGB(x, y)
                for (shift in intArrayOf(16, 8, 0)) sum += abs((a shr shift and 0xFF) - (b shr shift and 0xFF))
            }
        }
        return sum.toDouble() / (source.width * source.height * 3)
    }

    @Test
    fun `is a baseline JFIF with 4-4-4 sampling and no Exif or ICC`() {
        val jpeg = JpegEncoder.encode(gradient(32, 32))
        assertContentEquals(byteArrayOf(-1, -40, -1, -32), jpeg.copyOf(4))
        assertEquals("JFIF", jpeg.copyOfRange(6, 10).decodeToString())
        assertContentEquals(byteArrayOf(-1, -39), jpeg.copyOfRange(jpeg.size - 2, jpeg.size))
        val segments = segments(jpeg)
        assertTrue(0xC0 in segments)
        assertTrue(listOf(0xC2, 0xE1, 0xE2).none { it in segments })
        val sof = segments.getValue(0xC0)
        assertEquals(3, sof[5].toInt())
        assertEquals(listOf(0x11, 0x11, 0x11), listOf(7, 10, 13).map { sof[it].toInt() })
    }

    @Test
    fun `decodes close to the source at print size`() {
        val source = gradient(640, 1608)
        assertTrue(meanError(source, JpegEncoder.encode(source)) < 3.0)
    }

    @Test
    fun `handles sizes that are not multiples of 8`() {
        val source = gradient(17, 9)
        assertTrue(meanError(source, JpegEncoder.encode(source)) < 6.0)
    }
}
