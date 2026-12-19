package net.waffelo.koboldpress.document.sticker

import net.waffelo.koboldpress.document.PageSize
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StickerTest {
    @Test
    fun `two circles fit on the sheet without touching`() {
        val (a, b) = StickerSheet.circles()
        listOf(a, b).forEach {
            assertEquals(StickerSheet.DIAMETER_MM / 2, it.radius)
            assertTrue(it.cx - it.radius >= 0 && it.cx + it.radius <= PageSize.WIDTH_MM)
            assertTrue(it.cy - it.radius >= 0 && it.cy + it.radius <= PageSize.HEIGHT_MM)
        }
        assertTrue(hypot(a.cx - b.cx, a.cy - b.cy) > StickerSheet.DIAMETER_MM)
    }

    @Test
    fun `the offset moves both circles together`() {
        val plain = StickerSheet.circles()
        val moved = StickerSheet.circles(offsetX = 0.3f, offsetY = -0.4f)
        plain.zip(moved).forEach { (p, m) ->
            assertEquals(p.cx + 0.3f, m.cx, 1e-5f)
            assertEquals(p.cy - 0.4f, m.cy, 1e-5f)
        }
    }

    @Test
    fun `an offset steps by a tenth of a millimetre and stays in range`() {
        assertEquals(0.1f, StickerSheet.nudge(0f, 1))
        assertEquals(0.3f, StickerSheet.nudge(0.2f, 1))
        assertEquals(-0.1f, StickerSheet.nudge(0f, -1))
        assertEquals(StickerSheet.MAX_OFFSET_MM, StickerSheet.nudge(StickerSheet.MAX_OFFSET_MM, 1))
        assertEquals(-StickerSheet.MAX_OFFSET_MM, StickerSheet.nudge(-StickerSheet.MAX_OFFSET_MM, -1))
    }

    @Test
    fun `a face can be copied to the other circle`() {
        val sticker = Sticker<String>().withFace(0) { it.copy(photo = "a", text = "Hi", zoom = 2f) }
        val both = sticker.copyToOther(0)
        assertEquals(sticker.faces[0], both.faces[1])
        assertEquals(sticker.faces[0], both.faces[0])
    }

    @Test
    fun `a sticker with no photo and no text is empty`() {
        assertTrue(Sticker<String>().isEmpty)
        assertTrue(!Sticker<String>().withFace(1) { it.copy(text = "x") }.isEmpty)
        assertTrue(!Sticker<String>().withFace(1) { it.copy(photo = "p") }.isEmpty)
    }
}
