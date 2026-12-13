package net.waffelo.koboldpress.document.raster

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

    @Test
    fun `default lifts the shadows`() {
        val dark = Raster(8, 8, IntArray(64) { 0xFF303030.toInt() })
        assertTrue((ZinkProfile.Default.apply(dark)[4, 4] and 0xFF) > 0x30)
    }
}
