package net.waffelo.koboldpress.document.editor

private const val LIMIT = 100

/** Undo and redo as past and future values. Immutable. */
data class History<T>(
    val present: T,
    val past: List<T> = emptyList(),
    val future: List<T> = emptyList(),
) {
    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()

    /** Records one edit. An unchanged value records nothing. */
    fun commit(next: T): History<T> =
        if (next == present) this else History(next, (past + present).takeLast(LIMIT))

    fun undo(): History<T> =
        if (canUndo) History(past.last(), past.dropLast(1), listOf(present) + future) else this

    fun redo(): History<T> =
        if (canRedo) History(future.first(), past + present, future.drop(1)) else this
}
