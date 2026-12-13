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

    /** Fills empty slots, then adds slots, overwriting hidden photos. The count only rises. */
    fun add(photos: List<P>): Collage<P> {
        val free = (0 until count).filter { cells[it].photo == null } + (count until MAX)
        val placed = free.zip(photos).toMap()
        val last = placed.keys.maxOrNull() ?: return this
        val next = cells.mapIndexed { i, cell -> if (i in placed) Cell(placed[i]) else cell }
        return copy(cells = next).withCount(maxOf(count, last + 1))
    }

    fun replace(
        index: Int,
        photo: P,
    ): Collage<P> = if (index < count) edit(index) { Cell(photo) } else add(listOf(photo))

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
