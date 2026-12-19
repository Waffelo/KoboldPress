package net.waffelo.koboldpress.document.poster

import kotlin.math.abs
import kotlin.math.ln

/** One sheet of a poster: [x], [y] are its top-left corner on the poster canvas; [number] counts from 1, row by row. */
data class PosterTile(
    val number: Int,
    val x: Int,
    val y: Int,
)

/** A poster of [columns] x [rows] portrait sheets, at most [MAX_SHEETS], in the 1280x1920 square pixels of §6. */
data class PosterGrid(
    val columns: Int,
    val rows: Int,
) {
    init {
        require(columns >= 1 && rows >= 1) { "Grid needs at least one sheet" }
        require(columns * rows <= MAX_SHEETS) { "At most $MAX_SHEETS sheets" }
    }

    val sheets: Int get() = columns * rows
    val canvasWidth: Int get() = columns * PAGE_WIDTH
    val canvasHeight: Int get() = rows * PAGE_HEIGHT

    fun tiles(): List<PosterTile> =
        List(sheets) { i -> PosterTile(i + 1, i % columns * PAGE_WIDTH, i / columns * PAGE_HEIGHT) }

    companion object {
        const val MAX_SHEETS = 10

        /** The grid, or null when it is empty or holds more than [MAX_SHEETS]. */
        fun orNull(
            columns: Int,
            rows: Int,
        ): PosterGrid? =
            if (columns >= 1 && rows >= 1 &&
                columns * rows <= MAX_SHEETS
            ) {
                PosterGrid(columns, rows)
            } else {
                null
            }

        const val PAGE_WIDTH = 1280
        const val PAGE_HEIGHT = 1920

        val ALL: List<PosterGrid> =
            (1..MAX_SHEETS).flatMap { c -> (1..MAX_SHEETS / c).map { r -> PosterGrid(c, r) } }

        /** The grid whose shape is closest to the image, using at most [maxSheets] sheets; bigger wins a tie. */
        fun suggest(
            imageWidth: Int,
            imageHeight: Int,
            maxSheets: Int = MAX_SHEETS,
        ): PosterGrid {
            val target = ln(imageWidth.toDouble() / imageHeight)
            return ALL
                .filter { it.sheets <= maxSheets }
                .minWith(
                    compareBy<PosterGrid> { abs(ln(it.canvasWidth.toDouble() / it.canvasHeight) - target) }
                        .thenByDescending { it.sheets },
                )
        }
    }
}
