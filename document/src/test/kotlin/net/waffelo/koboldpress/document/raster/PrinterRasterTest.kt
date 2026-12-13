package net.waffelo.koboldpress.document.raster

import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private const val WHITE = -1
private const val BLACK = -0x1000000
private const val RED = -0x10000

class PrinterRasterTest {
    private fun page(color: Int) = Raster(1280, 1920, IntArray(1280 * 1920) { color })

    private fun Raster.row(y: Int) = argb.copyOfRange(y * width, (y + 1) * width)

    @Test
    fun `places the content with white side columns and bled top and bottom rows`() {
        val out = PrinterRaster.prepare(page(BLACK))
        assertEquals(640 to 1608, out.width to out.height)
        for (y in listOf(0, 9, 10, 804, 1603, 1604, 1607)) {
            assertEquals(WHITE, out[0, y])
            assertEquals(WHITE, out[2, y])
            assertEquals(BLACK, out[3, y], "row $y")
            assertEquals(BLACK, out[636, y], "row $y")
            assertEquals(WHITE, out[637, y])
        }
    }

    @Test
    fun `rotates by 180 degrees`() {
        val source = page(WHITE)
        for (y in 0 until 200) for (x in 0 until 200) source[x, y] = RED
        val out = PrinterRaster.prepare(source)
        assertEquals(RED, out[600, 1560])
        assertEquals(WHITE, out[40, 40])
    }

    @Test
    fun `repeats the edge rows`() {
        val source = page(WHITE)
        for (x in 0 until 1280) for (y in 0 until 3) source[x, y] = RED
        val out = PrinterRaster.prepare(source)
        assertContentEquals(out.row(1604), out.row(1607))
    }

    @Test
    fun `rejects a page of the wrong size`() {
        assertFailsWith<IllegalArgumentException> { PrinterRaster.prepare(Raster(640, 1608)) }
    }

    @Test
    fun `matches the m4mmon reference`() {
        fun load(name: String): Raster {
            val image = ImageIO.read(javaClass.getResourceAsStream("/golden/$name"))
            return Raster(
                image.width,
                image.height,
                image.getRGB(0, 0, image.width, image.height, null, 0, image.width),
            )
        }
        val actual = PrinterRaster.prepare(load("raster_input.png"))
        val expected = load("raster_expected.png")
        var sum = 0L
        for (i in actual.argb.indices) {
            for (shift in intArrayOf(16, 8, 0)) {
                sum += abs((actual.argb[i] shr shift and 0xFF) - (expected.argb[i] shr shift and 0xFF))
            }
        }
        assertTrue(
            sum.toDouble() / (actual.argb.size * 3) < 4.0,
            "mean error ${sum.toDouble() / (actual.argb.size * 3)}",
        )
    }
}
