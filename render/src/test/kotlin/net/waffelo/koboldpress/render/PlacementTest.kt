package net.waffelo.koboldpress.render

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlacementTest {
    @Test
    fun `fill covers the page and fit stays inside it`() {
        val fill = placement(1000, 1000, FitMode.Fill, 0)
        assertEquals(1920f to 1920f, fill.width to fill.height)
        val fit = placement(1000, 1000, FitMode.Fit, 0)
        assertEquals(1280f to 1280f, fit.width to fit.height)
    }

    @Test
    fun `a landscape photo is turned once`() {
        val place = placement(3000, 2000, FitMode.Fill, 0)
        assertEquals(1, place.quarterTurns)
        assertEquals(1280f to 1920f, place.width to place.height)
    }

    @Test
    fun `four turns equal none`() {
        assertEquals(placement(20, 30, FitMode.Fit, 0), placement(20, 30, FitMode.Fit, 4))
    }

    @Test
    fun `an extreme photo still has a size`() {
        val place = placement(1, 10_000, FitMode.Fit, 0)
        assertTrue(place.width > 0f && place.height > 0f)
    }
}
