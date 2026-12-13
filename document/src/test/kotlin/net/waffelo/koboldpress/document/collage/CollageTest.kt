package net.waffelo.koboldpress.document.collage

import net.waffelo.koboldpress.document.PageSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CollageTest {
    private fun collage(vararg photos: String) = Collage<String>().add(photos.toList())

    @Test
    fun `every count has layouts with exactly that many slots on the page`() {
        for (count in Collage.MIN..Collage.MAX) {
            val layouts = layouts(count)
            assertTrue(layouts.size >= 2, "$count")
            assertEquals(layouts.size, layouts.distinct().size, "$count")
            for (layout in layouts) {
                val slots = layout.slots(gap = 2f)
                assertEquals(count, slots.size, "$layout")
                for (slot in slots) {
                    assertTrue(slot.width > 0 && slot.height > 0)
                    assertTrue(slot.x >= 2f && slot.x + slot.width <= PageSize.WIDTH_MM.toFloat() - 2f + 0.001f)
                    assertTrue(slot.y >= 2f && slot.y + slot.height <= PageSize.HEIGHT_MM.toFloat() - 2f + 0.001f)
                }
            }
        }
    }

    @Test
    fun `without a gap the slots cover the page`() {
        val area = layouts(7).first().slots(gap = 0f).sumOf { (it.width * it.height).toDouble() }
        assertEquals(PageSize.WIDTH_MM * PageSize.HEIGHT_MM, area, 0.01)
    }

    @Test
    fun `the first photos set the count`() {
        assertEquals(5, collage("a", "b", "c", "d", "e").count)
        assertEquals(2, collage("a").count)
    }

    @Test
    fun `more photos fill empty slots, then add slots, up to ten`() {
        val grown = collage("a", "b").remove(0).add(listOf("c", "d"))
        assertEquals(listOf("c", "b", "d"), grown.shown.map { it.photo })
        assertEquals(Collage.MAX, grown.add(List(20) { "x" }).count)
    }

    @Test
    fun `adding after lowering the count does not bring hidden photos back`() {
        val grown = collage("a", "b", "c", "d", "e", "f").withCount(4).add(listOf("g"))
        assertEquals(listOf("a", "b", "c", "d", "g"), grown.shown.map { it.photo })
        val refilled = collage("a", "b", "c", "d", "e", "f").withCount(4).remove(1).add(listOf("g"))
        assertEquals(listOf("a", "g", "c", "d"), refilled.shown.map { it.photo })
    }

    @Test
    fun `a chosen count survives picking fewer photos`() {
        assertEquals(6, Collage<String>().withCount(6).add(listOf("a", "b", "c")).count)
    }

    @Test
    fun `a photo picked for a slot that is gone is added instead`() {
        val restored = Collage<String>().replace(5, "a")
        assertEquals(listOf("a", null), restored.shown.map { it.photo })
    }

    @Test
    fun `lowering the count hides photos and raising it brings them back`() {
        val all = collage("a", "b", "c", "d")
        assertEquals(listOf("a", "b"), all.withCount(2).shown.map { it.photo })
        assertEquals(all.shown, all.withCount(2).withCount(4).shown)
    }

    @Test
    fun `swap, rotate, replace and remove change one slot`() {
        val edited =
            collage("a", "b", "c")
                .swap(0, 2)
                .rotate(1)
                .replace(0, "z")
                .remove(2)
        assertEquals(listOf("z", "b", null), edited.shown.map { it.photo })
        assertEquals(1, edited.shown[1].quarterTurns)
        assertNull(edited.shown[2].photo)
    }

    @Test
    fun `zoom and pan stay inside their limits`() {
        val cell = collage("a", "b").transform(0, zoom = 100f, panX = 5f, panY = -5f).shown[0]
        assertEquals(Collage.MAX_ZOOM, cell.zoom)
        assertEquals(1f, cell.panX)
        assertEquals(-1f, cell.panY)
        assertEquals(1f, collage("a", "b").transform(0, zoom = 0.1f, panX = 0f, panY = 0f).shown[0].zoom)
    }

    @Test
    fun `a photo covers its slot and pans only along the overflow`() {
        val fit = fitPhoto(400, 100, 100f, 100f, quarterTurns = 0, zoom = 1f)
        assertEquals(1f, fit.scale)
        assertEquals(150f, fit.maxX)
        assertEquals(0f, fit.maxY)

        val turned = fitPhoto(400, 100, 100f, 100f, quarterTurns = 1, zoom = 2f)
        assertEquals(2f, turned.scale)
        assertEquals(50f, turned.maxX)
        assertEquals(350f, turned.maxY)
    }
}
