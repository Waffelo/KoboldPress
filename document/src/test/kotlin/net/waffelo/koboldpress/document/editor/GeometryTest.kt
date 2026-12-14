package net.waffelo.koboldpress.document.editor

import net.waffelo.koboldpress.document.collage.Collage
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GeometryTest {
    private val box = Transform(20f, 30f, 10f, 20f)

    private fun assertNear(
        expected: Float,
        actual: Float,
    ) = assertTrue(abs(expected - actual) < 0.01f, "expected $expected, was $actual")

    @Test
    fun `hit testing follows the rotation and takes the top layer`() {
        assertTrue(box.contains(24f, 30f))
        assertTrue(!box.contains(28f, 30f))
        assertTrue(box.copy(rotation = 90f).contains(28f, 30f))
        val document = Document().addPhoto("a", 100, 150).addPhoto("b", 100, 100)
        assertEquals(2, document.layerAt(25.4f, 38.1f)?.id)
        assertEquals(1, document.layerAt(1f, 1f)?.id)
        assertEquals(1, document.setHidden(2, true).layerAt(25.4f, 38.1f)?.id)
        assertNull(document.layerAt(-5f, 1f))
    }

    @Test
    fun `corners go clockwise from the top left`() {
        val corners = box.corners()
        assertEquals(Point(15f, 20f), corners[0])
        assertEquals(Point(25f, 40f), corners[2])
    }

    @Test
    fun `dragging a corner keeps the opposite one in place`() {
        val free = box.resize(Corner.BottomRight, Point(35f, 40f), keepAspect = false)
        assertNear(20f, free.width)
        assertNear(20f, free.height)
        assertEquals(Point(15f, 20f), free.corners()[0])
        val kept = box.resize(Corner.BottomRight, Point(35f, 60f), keepAspect = true)
        assertNear(20f, kept.width)
        assertNear(40f, kept.height)
        val turned = box.copy(rotation = 37f)
        val anchor = turned.corners()[2]
        val resized = turned.resize(Corner.TopLeft, Point(0f, 0f), keepAspect = false)
        assertNear(anchor.x, resized.corners()[2].x)
        assertNear(anchor.y, resized.corners()[2].y)
    }

    @Test
    fun `a layer cannot be resized away`() {
        val tiny = box.resize(Corner.BottomRight, Point(0f, 0f), keepAspect = true)
        assertTrue(tiny.width >= MIN_SIZE && tiny.height >= MIN_SIZE)
        assertTrue(box.pinch(0.001f, 0f, 0f, 0f).width >= MIN_SIZE)
    }

    @Test
    fun `a layer snaps to the page center and edges`() {
        val near = Transform(25.9f, 10.6f, 10f, 20f)
        val snapped = snap(near, emptyList())
        assertNear(25.4f, snapped.transform.cx)
        assertNear(10f, snapped.transform.cy)
        assertEquals(listOf(25.4f), snapped.vertical)
        assertEquals(listOf(0f), snapped.horizontal)
        val far = Transform(13f, 20f, 10f, 20f)
        assertEquals(far, snap(far, emptyList()).transform)
    }

    @Test
    fun `a layer snaps to another layer and to right angles`() {
        val other = Transform(15f, 50f, 10f, 10f)
        val snapped = snap(Transform(30.5f, 60f, 20f, 6f, rotation = 2f), listOf(other))
        assertNear(30f, snapped.transform.cx)
        assertEquals(0f, snapped.transform.rotation)
        assertEquals(90f, snap(box.copy(rotation = 87f), emptyList()).transform.rotation)
        assertEquals(80f, snap(box.copy(rotation = 80f), emptyList()).transform.rotation)
    }

    @Test
    fun `moving a straightened layer keeps it straightened`() {
        assertEquals(3f, snap(box.copy(rotation = 3f), emptyList(), turning = false).transform.rotation)
    }

    @Test
    fun `an oriented crop matches the screen and converts back`() {
        val crop = Crop(0.1f, 0.2f, 0.4f, 0.8f)
        val seen = crop.oriented(1, flipH = false, flipV = false)
        assertNear(0.2f, seen.left)
        assertNear(0.1f, seen.top)
        for (turns in 0..3) {
            val back = crop.oriented(turns, true, false).unoriented(turns, true, false)
            assertNear(crop.left, back.left)
            assertNear(crop.bottom, back.bottom)
        }
    }

    @Test
    fun `a layer can hang off a corner of the page but not leave it`() {
        val gone = box.pinch(1f, 0f, -500f, -500f)
        assertNear(MIN_SIZE, gone.corners()[2].x)
        assertNear(MIN_SIZE, gone.corners()[2].y)
    }

    @Test
    fun `cropping keeps the scale and the kept part stays where it was`() {
        val document = Document().addPhoto("a", 100, 150)
        val cropped = document.crop(1, Crop(0f, 0f, 0.5f, 1f)).layers[0] as ImageLayer
        assertNear(25.4f, cropped.transform.width)
        assertNear(12.7f, cropped.transform.cx)
        val flipped = document.flip(1, horizontal = true).crop(1, Crop(0f, 0f, 0.5f, 1f)).layers[0] as ImageLayer
        assertNear(38.1f, flipped.transform.cx)
        val back = document.crop(1, Crop(0f, 0f, 0.5f, 1f)).crop(1, Crop()).layers[0] as ImageLayer
        assertNear(25.4f, back.transform.cx)
        assertNear(50.8f, back.transform.width)
    }

    @Test
    fun `an aspect crop is the largest centred rectangle with that pixel ratio`() {
        val crop = aspectCrop(200, 100, 1f)
        assertEquals(Crop(0.25f, 0f, 0.75f, 1f), crop)
        val tall = aspectCrop(100, 200, 2f / 3f)
        assertNear(1f, tall.right - tall.left)
        assertNear(0.75f, tall.bottom - tall.top)
    }

    @Test
    fun `dragging a crop corner stays on the photo and keeps the ratio`() {
        val free = Crop().drag(Corner.BottomRight, 0.5f, 0.25f, null)
        assertEquals(Crop(0f, 0f, 0.5f, 0.25f), free)
        assertEquals(Crop(), Crop().drag(Corner.TopLeft, -1f, -1f, null))
        val square = Crop().drag(Corner.BottomRight, 0.5f, 0.9f, ratio = 0.5f)
        assertNear(0.5f, (square.bottom - square.top) / (square.right - square.left))
        assertTrue(square.right <= 1f && square.bottom <= 1f)
        assertEquals(Crop(0.5f, 0f, 1f, 0.5f), Crop(0.3f, 0f, 0.8f, 0.5f).moved(0.9f, -1f))
    }

    @Test
    fun `collage slots become layers that look the same`() {
        val collage = Collage<String>().add(listOf("wide", "tall")).transform(0, 1f, 1f, 0f)
        val document = collage.toDocument { if (it == "wide") Photo(it, 200, 100) else Photo(it, 100, 200) }
        val (top, bottom) = document.layers.map { it as ImageLayer }
        val slot = collage.slots[0]
        assertNear(slot.x + slot.width / 2, top.transform.cx)
        assertNear(slot.width, top.transform.width)
        assertNear(slot.height, top.transform.height)
        assertNear(0f, top.crop.left)
        assertTrue(top.crop.right < 1f)
        assertEquals("tall", bottom.source)
        assertNear(0.5f, (bottom.crop.top + bottom.crop.bottom) / 2)
    }

    @Test
    fun `a turned collage photo keeps its pan direction`() {
        val collage = Collage<String>().add(listOf("p")).rotate(0).transform(0, 2f, 1f, 0f)
        val layer = collage.toDocument { Photo(it, 100, 100) }.layers[0] as ImageLayer
        assertEquals(90f, layer.transform.rotation)
        assertNear(collage.slots[0].height, layer.transform.width)
        assertNear(1f, layer.crop.bottom)
    }
}
