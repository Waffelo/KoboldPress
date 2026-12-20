package net.waffelo.koboldpress.document.raster

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TestPatternTest {
    private val page = TestPattern.page()

    @Test
    fun isAFullPage() {
        assertEquals(PrinterRaster.PAGE_WIDTH, page.width)
        assertEquals(PrinterRaster.PAGE_HEIGHT, page.height)
        PrinterRaster.prepare(page)
    }

    @Test
    fun grayRampGetsDarkerStepByStep() {
        val y = TestPattern.RAMP_TOP + 10
        val steps = TestPattern.RAMP_STEPS
        val stepWidth = page.width / steps
        val levels = (0 until steps).map { page[it * stepWidth + stepWidth / 2, y] and 0xFF }
        assertEquals(levels.sortedDescending(), levels)
        assertEquals(steps, levels.toSet().size)
    }

    @Test
    fun hasABlackFrameOnAWhitePage() {
        assertEquals(0xFF000000.toInt(), page[0, 0])
        assertTrue(page[page.width / 2, TestPattern.FRAME + 2] == -1)
    }
}
