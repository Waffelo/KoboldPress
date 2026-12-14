package net.waffelo.koboldpress.document.editor

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DocumentTest {
    private val two = Document().addPhoto("a", 1000, 1500).addPhoto("b", 800, 800)

    private fun Document.ids() = layers.map { it.id }

    @Test
    fun `the first photo fills the page and later ones sit on top of it`() {
        val (first, second) = two.layers
        assertEquals(Transform(25.4f, 38.1f, 50.8f, 76.2f), first.transform)
        assertEquals(listOf(1, 2), two.ids())
        assertTrue(second.transform.width < PAGE_WIDTH)
        assertEquals(second.transform.width, second.transform.height, 0.01f)
    }

    @Test
    fun `a landscape photo is turned to fill the portrait page`() {
        val layer = Document().addPhoto("a", 1500, 1000).layers.single()
        assertEquals(90f, layer.transform.rotation)
        assertEquals(76.2f, layer.transform.width, 0.01f)
        assertEquals(50.8f, layer.transform.height, 0.01f)
    }

    @Test
    fun `fit shows the whole photo and fill covers the page`() {
        val square = Document().addPhoto("a", 100, 100)
        assertEquals(76.2f, square.layers[0].transform.width, 0.01f)
        val fitted = square.fit(1, fill = false)
        assertEquals(50.8f, fitted.layers[0].transform.width, 0.01f)
    }

    @Test
    fun `delete, duplicate, reorder, lock and hide`() {
        assertEquals(listOf(2), two.delete(1).ids())
        val copied = two.duplicate(1)
        assertEquals(listOf(1, 3, 2), copied.ids())
        assertEquals("a", (copied.layers[1] as ImageLayer).source)
        assertEquals(listOf(2, 1), two.move(1, 1).ids())
        assertEquals(two, two.move(2, 1))
        assertTrue(two.setLocked(1, true).layers[0].locked)
        assertTrue(two.setHidden(1, true).layers[0].hidden)
    }

    @Test
    fun `a locked layer does not change, but can be unlocked`() {
        val locked = two.setLocked(1, true)
        assertEquals(locked, locked.rotate90(1, clockwise = true))
        assertEquals(locked, locked.flip(1, horizontal = true))
        assertEquals(locked, locked.delete(1))
        assertFalse(locked.setLocked(1, false).layers[0].locked)
    }

    @Test
    fun `quarter turns wrap around`() {
        assertEquals(
            270f,
            two
                .rotate90(1, clockwise = false)
                .layers[0]
                .transform.rotation,
        )
        assertEquals(
            0f,
            two
                .rotate90(1, false)
                .rotate90(1, true)
                .layers[0]
                .transform.rotation,
        )
    }

    @Test
    fun `flipping mirrors what is on screen`() {
        val turned =
            two
                .setRotation(1, 30f)
                .flip(1, horizontal = true)
                .layers[0]
                .transform
        assertTrue(turned.flipH)
        assertEquals(330f, turned.rotation)
    }

    @Test
    fun `neutral adjustments give the identity matrix`() {
        val identity = FloatArray(20).also { m -> for (i in 0..3) m[i * 6] = 1f }
        assertEquals(identity.toList(), Adjustments().colorMatrix().toList())
    }

    @Test
    fun `no saturation makes the color channels equal and contrast keeps middle grey`() {
        val grey = Adjustments(saturation = -1f).colorMatrix()
        assertEquals(grey.slice(0..4), grey.slice(5..9))
        assertEquals(1f, grey[0] + grey[1] + grey[2], 0.001f)
        val contrast = Adjustments(contrast = 0.5f).colorMatrix()
        assertEquals(128f, contrast[0] * 128f + contrast[4], 0.001f)
    }

    @Test
    fun `a document survives JSON`() {
        val json = Json.encodeToString(Document.serializer(), two)
        assertEquals(two, Json.decodeFromString(Document.serializer(), json))
    }

    @Test
    fun `undo and redo walk the history and a new edit drops the redo`() {
        var history = History(Document())
        history = history.commit(two).commit(two.delete(1))
        assertEquals(two, history.undo().present)
        assertEquals(two.delete(1), history.undo().redo().present)
        assertFalse(history.undo().commit(two.delete(2)).canRedo)
        assertEquals(history, history.commit(history.present))
        assertFalse(History(two).canUndo)
        assertEquals(History(two), History(two).undo())
    }

    @Test
    fun `history keeps at most 100 past documents`() {
        var history = History(0)
        repeat(150) { history = history.commit(it + 1) }
        var steps = 0
        while (history.canUndo) {
            history = history.undo()
            steps++
        }
        assertEquals(100, steps)
        assertNull(history.past.lastOrNull())
    }
}
