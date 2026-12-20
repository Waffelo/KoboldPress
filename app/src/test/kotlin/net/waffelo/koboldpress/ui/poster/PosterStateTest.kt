package net.waffelo.koboldpress.ui.poster

import net.waffelo.koboldpress.document.PageSize
import net.waffelo.koboldpress.document.editor.Photo
import net.waffelo.koboldpress.document.poster.PosterGrid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PosterStateTest {
    @Test
    fun `the mode text round trips and other modes are not posters`() {
        assertEquals(3 to 6, parsePosterMode(posterMode(3, 6)))
        assertNull(parsePosterMode("Poster"))
        assertNull(parsePosterMode("Batch"))
    }

    @Test
    fun `a new grid keeps the zoom and keeps the photo on the poster`() {
        val wide = PosterUiState(Photo("p", 2000, 1000), PosterGrid(2, 2), zoom = 2f, panX = 1000f, panY = 0f)
        val next = wide.withGrid(PosterGrid(1, 1))
        assertEquals(2f, next.zoom)
        val at = next.placement()!!.transform(next.grid)
        // The left edge of the photo may not pass the poster's left edge.
        assertTrue(at.cx - at.width / 2 <= 0.001f && at.cx + at.width / 2 >= PageSize.WIDTH_MM.toFloat() - 0.001f)
    }
}
