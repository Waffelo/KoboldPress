package net.waffelo.koboldpress.document.collage

import net.waffelo.koboldpress.document.PageSize

/** A row of equal slots; [weight] is its height relative to the other rows. */
data class Row(
    val cells: Int,
    val weight: Int = 1,
)

/** Rows from top to bottom. */
typealias Layout = List<Row>

/** A slot on the page, in millimetres. */
data class Slot(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
) {
    fun contains(
        px: Float,
        py: Float,
    ): Boolean = px >= x && px < x + width && py >= y && py < y + height
}

/** The slots in reading order, [gap] millimetres apart and from the edge. */
fun Layout.slots(gap: Float): List<Slot> {
    val pageWidth = PageSize.WIDTH_MM.toFloat()
    val unit = (PageSize.HEIGHT_MM.toFloat() - gap * (size + 1)) / sumOf { it.weight }
    var y = gap
    return flatMap { row ->
        val height = unit * row.weight
        val width = (pageWidth - gap * (row.cells + 1)) / row.cells
        val top = y
        y += height + gap
        List(row.cells) { Slot(gap + it * (width + gap), top, width, height) }
    }
}

private fun rows(vararg cells: Int): Layout = cells.map { Row(it) }

/** One double-height photo above the rows of [rest]. */
private fun hero(vararg rest: Int): Layout = listOf(Row(1, weight = 2)) + rows(*rest)

private val LAYOUTS: Map<Int, List<Layout>> =
    mapOf(
        2 to listOf(rows(1, 1), rows(2), hero(1)),
        3 to listOf(hero(2), rows(1, 1, 1), rows(2, 1), rows(1, 2)),
        4 to listOf(rows(2, 2), hero(3), rows(1, 1, 1, 1), rows(1, 2, 1)),
        5 to listOf(rows(2, 1, 2), hero(2, 2), rows(1, 2, 2), rows(2, 3)),
        6 to listOf(rows(2, 2, 2), rows(3, 3), rows(1, 2, 3), hero(2, 3)),
        7 to listOf(rows(2, 3, 2), hero(3, 3), rows(3, 1, 3), rows(1, 2, 2, 2)),
        8 to listOf(rows(2, 2, 2, 2), rows(3, 2, 3), rows(1, 3, 4), hero(2, 3, 2)),
        9 to listOf(rows(3, 3, 3), rows(2, 3, 4), hero(4, 4), rows(2, 2, 1, 2, 2)),
        10 to listOf(rows(2, 2, 2, 2, 2), rows(3, 4, 3), hero(3, 3, 3), rows(2, 3, 3, 2)),
    )

/** The layouts for [count] photos, between [Collage.MIN] and [Collage.MAX]. */
fun layouts(count: Int): List<Layout> = LAYOUTS.getValue(count)
