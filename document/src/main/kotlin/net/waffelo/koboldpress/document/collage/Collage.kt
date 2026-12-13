package net.waffelo.koboldpress.document.collage

/** What sits in one slot. [panX] and [panY] run from -1 to 1 across the part of the photo that is cut off. */
data class Cell<P>(
    val photo: P? = null,
    val quarterTurns: Int = 0,
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
)

/**
 * A slot collage. Immutable: every edit returns a new one. There are always [MAX] cells and only
 * the first [count] are shown, so lowering the count loses nothing.
 */
data class Collage<P>(
    val count: Int = MIN,
    val layoutIndex: Int = 0,
    val gap: Float = 1.5f,
    val corner: Float = 0f,
    val cells: List<Cell<P>> = List(MAX) { Cell() },
) {
    val layout: Layout get() = layouts(count)[layoutIndex]
    val slots: List<Slot> get() = layout.slots(gap)
    val shown: List<Cell<P>> get() = cells.take(count)

    fun withCount(value: Int): Collage<P> =
        value.coerceIn(MIN, MAX).let { if (it == count) this else copy(count = it, layoutIndex = 0) }

    fun withLayout(index: Int): Collage<P> = copy(layoutIndex = index.coerceIn(layouts(count).indices))

    /** Fills empty slots in order. The first photos set the count; later ones can only raise it. */
    fun add(photos: List<P>): Collage<P> {
        val blank = cells.all { it.photo == null }
        val next = cells.toMutableList()
        val free = next.indices.filter { next[it].photo == null }
        free.zip(photos).forEach { (index, photo) -> next[index] = Cell(photo) }
        val needed = next.indexOfLast { it.photo != null } + 1
        val filled = copy(cells = next)
        return if (photos.isEmpty()) this else filled.withCount(if (blank) needed else maxOf(count, needed))
    }

    fun replace(
        index: Int,
        photo: P,
    ): Collage<P> = edit(index) { Cell(photo) }

    fun remove(index: Int): Collage<P> = edit(index) { Cell() }

    fun rotate(index: Int): Collage<P> =
        edit(index) { it.copy(quarterTurns = (it.quarterTurns + 1) % TURNS, panX = 0f, panY = 0f) }

    /** [zoom] multiplies the current zoom; [panX] and [panY] add to the current pan. */
    fun transform(
        index: Int,
        zoom: Float,
        panX: Float,
        panY: Float,
    ): Collage<P> =
        edit(index) {
            it.copy(
                zoom = (it.zoom * zoom).coerceIn(1f, MAX_ZOOM),
                panX = (it.panX + panX).coerceIn(-1f, 1f),
                panY = (it.panY + panY).coerceIn(-1f, 1f),
            )
        }

    fun swap(
        first: Int,
        second: Int,
    ): Collage<P> {
        val next = cells.toMutableList()
        next[first] = cells[second]
        next[second] = cells[first]
        return copy(cells = next)
    }

    private fun edit(
        index: Int,
        change: (Cell<P>) -> Cell<P>,
    ): Collage<P> = copy(cells = cells.mapIndexed { i, cell -> if (i == index) change(cell) else cell })

    companion object {
        const val MIN = 2
        const val MAX = 10
        const val MAX_ZOOM = 5f
        private const val TURNS = 4
    }
}
