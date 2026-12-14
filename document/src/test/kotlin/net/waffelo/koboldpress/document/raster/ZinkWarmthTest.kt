package net.waffelo.koboldpress.document.raster

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ZinkWarmthTest {
    private fun corrected(argb: Int) = ZinkProfile.Default.apply(Raster(1, 1, intArrayOf(argb))).argb[0]

    @Test
    fun `greys come out warm, white and black stay neutral`() {
        val grey = corrected(0xFF808080.toInt())

        assertTrue((grey shr 16 and 0xFF) > (grey shr 8 and 0xFF))
        assertTrue((grey and 0xFF) < (grey shr 8 and 0xFF))
        assertEquals(0xFFFFFFFF.toInt(), corrected(0xFFFFFFFF.toInt()))
        assertEquals(0xFF000000.toInt(), corrected(0xFF000000.toInt()))
    }
}
