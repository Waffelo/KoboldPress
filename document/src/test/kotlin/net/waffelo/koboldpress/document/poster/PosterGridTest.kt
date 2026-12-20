package net.waffelo.koboldpress.document.poster

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PosterGridTest {
    @Test
    fun gridsHoldAtMostTenSheets() {
        assertEquals(10, PosterGrid.ALL.maxOf { it.sheets })
        assertEquals(PosterGrid.ALL.size, PosterGrid.ALL.toSet().size)
    }

    @Test
    fun rejectsMoreThanTenSheets() {
        assertFailsWith<IllegalArgumentException> { PosterGrid(3, 4) }
        assertFailsWith<IllegalArgumentException> { PosterGrid(0, 2) }
    }

    @Test
    fun orNullRefusesBadGrids() {
        assertEquals(PosterGrid(3, 3), PosterGrid.orNull(3, 3))
        assertEquals(null, PosterGrid.orNull(4, 3))
        assertEquals(null, PosterGrid.orNull(0, 3))
    }

    @Test
    fun canvasIsOnePageTimesTheGrid() {
        val grid = PosterGrid(2, 3)
        assertEquals(2560, grid.canvasWidth)
        assertEquals(5760, grid.canvasHeight)
    }

    @Test
    fun tilesGoRowByRowAndCoverTheCanvasExactly() {
        val grid = PosterGrid(3, 2)
        val tiles = grid.tiles()
        assertEquals(6, tiles.size)
        assertEquals(TileRect(0, 0), tiles[0].let { TileRect(it.x, it.y) })
        assertEquals(TileRect(1280, 0), tiles[1].let { TileRect(it.x, it.y) })
        assertEquals(TileRect(0, 1920), tiles[3].let { TileRect(it.x, it.y) })
        assertEquals(listOf(1, 2, 3, 4, 5, 6), tiles.map { it.number })
        assertEquals(grid.canvasWidth, tiles.maxOf { it.x + 1280 })
        assertEquals(grid.canvasHeight, tiles.maxOf { it.y + 1920 })
    }

    @Test
    fun suggestsTheGridClosestToTheImageShape() {
        assertEquals(PosterGrid(1, 1), PosterGrid.suggest(2, 3, maxSheets = 1))
        assertEquals(PosterGrid(2, 1), PosterGrid.suggest(4000, 3000, maxSheets = 4))
        // Wide image prefers more columns, tall image more rows.
        val wide = PosterGrid.suggest(3000, 1000)
        val tall = PosterGrid.suggest(1000, 3000)
        assert(wide.columns > wide.rows)
        assert(tall.rows > tall.columns)
    }
}

private data class TileRect(
    val x: Int,
    val y: Int,
)
