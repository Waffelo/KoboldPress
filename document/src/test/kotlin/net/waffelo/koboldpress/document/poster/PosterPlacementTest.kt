package net.waffelo.koboldpress.document.poster

import net.waffelo.koboldpress.document.PageSize
import net.waffelo.koboldpress.document.editor.ImageLayer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PosterPlacementTest {
    private val w = PageSize.WIDTH_MM.toFloat()
    private val h = PageSize.HEIGHT_MM.toFloat()

    @Test
    fun fillCoversTheWholePoster() {
        val grid = PosterGrid(2, 2)
        val t = PosterPlacement(1000, 500).transform(grid)
        assertTrue(t.width >= 2 * w - 0.001f && t.height >= 2 * h - 0.001f)
        assertEquals(h * 2, t.height, 0.001f) // wide photo: height decides
        assertEquals(w, t.cx, 0.001f)
        assertEquals(h, t.cy, 0.001f)
    }

    @Test
    fun fitKeepsTheWholePhotoInside() {
        val t = PosterPlacement(1000, 500, fill = false).transform(PosterGrid(2, 2))
        assertEquals(2 * w, t.width, 0.001f)
        assertTrue(t.height <= 2 * h)
    }

    @Test
    fun panIsClampedSoFillNeverShowsAGap() {
        val grid = PosterGrid(2, 2)
        val t = PosterPlacement(1000, 500, panX = 9999f).transform(grid)
        assertEquals(w + (t.width - 2 * w) / 2, t.cx, 0.001f)
    }

    @Test
    fun zoomEnlargesAndNeverShrinksBelowFill() {
        val grid = PosterGrid(1, 2)
        val one = PosterPlacement(500, 500).transform(grid)
        assertEquals(one.width * 2, PosterPlacement(500, 500, zoom = 2f).transform(grid).width, 0.001f)
        assertEquals(one.width, PosterPlacement(500, 500, zoom = 0.1f).transform(grid).width, 0.001f)
    }

    @Test
    fun tileDocumentsShiftTheSamePhotoByWholePages() {
        val grid = PosterGrid(2, 3)
        val placement = PosterPlacement(800, 1200)
        val whole = placement.transform(grid)
        grid.tiles().forEach { tile ->
            val layer = placement.tileDocument(grid, tile, "src").layers.single() as ImageLayer
            assertEquals("src", layer.source)
            assertEquals(whole.cx - (tile.number - 1) % 2 * w, layer.transform.cx, 0.001f)
            assertEquals(whole.cy - (tile.number - 1) / 2 * h, layer.transform.cy, 0.001f)
            assertEquals(whole.width, layer.transform.width)
        }
    }
}
