package net.waffelo.koboldpress.document.label

import net.waffelo.koboldpress.document.editor.ImageLayer
import net.waffelo.koboldpress.document.editor.PAGE_HEIGHT
import net.waffelo.koboldpress.document.editor.TextLayer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LabelSheetTest {
    @Test
    fun `each label is a strip, with cut lines between`() {
        val sheet = labelSheet(List(4) { LabelContent("a") }) { 4f }

        val texts = sheet.document.layers.filterIsInstance<TextLayer>()
        assertEquals(4, texts.size)
        assertEquals(PAGE_HEIGHT / 8, texts[0].transform.cy, 0.01f)
        assertEquals(
            3,
            sheet.document.layers
                .filterIsInstance<ImageLayer>()
                .count { it.source == CUT_SOURCE },
        )
        assertEquals(
            sheet.document.layers.indices
                .map { it + 1 },
            sheet.document.layers.map { it.id },
        )
    }

    @Test
    fun `a qr code is square and too many labels make it too small`() {
        val one = labelSheet(listOf(LabelContent("a", "https://example.org"))) { 4f }
        val code =
            one.document.layers
                .filterIsInstance<ImageLayer>()
                .single()
        assertEquals(code.transform.width, code.transform.height)
        assertFalse(one.smallCode)

        val eight = labelSheet(List(8) { LabelContent("a", "https://example.org") }) { 4f }
        assertTrue(eight.smallCode)
    }

    @Test
    fun `a value a barcode cannot hold is reported`() {
        val sheet = labelSheet(listOf(LabelContent(code = "щ", kind = CodeKind.Code128))) { 1f }

        assertTrue(sheet.badCode)
        assertNull(encodeCode(CodeKind.Code128, "щ"))
        assertNotNull(encodeCode(CodeKind.Qr, "щ"))
    }

    @Test
    fun `wifi values are escaped`() {
        assertEquals("""WIFI:T:WPA;P:a\;b;S:my\:net;;""", wifiPayload("my:net", "a;b"))
        assertEquals("WIFI:T:nopass;S:open;;", wifiPayload("open", ""))
    }

    @Test
    fun `text can sit above or below the code`() {
        val label = listOf(LabelContent("a", "x"))

        fun gap(place: TextPlace): Float {
            val layers = labelSheet(label, LabelLook(place = place)) { 4f }.document.layers
            return layers
                .filterIsInstance<TextLayer>()
                .single()
                .transform.cy -
                layers
                    .filterIsInstance<ImageLayer>()
                    .single()
                    .transform.cy
        }

        assertTrue(gap(TextPlace.Above) < 0)
        assertTrue(gap(TextPlace.Below) > 0)
    }

    @Test
    fun `a long line is broken so that the letters grow`() {
        val sheet =
            labelSheet(List(2) { LabelContent("spare screws and washers") }) {
                it.text.lines().maxOf(String::length) /
                    2f /
                    it.text.lines().size
            }

        assertTrue(
            '\n' in
                sheet.document.layers
                    .filterIsInstance<TextLayer>()
                    .first()
                    .style.text,
        )
    }

    @Test
    fun `a pasted paragraph is not tried in every wrapping`() {
        var measured = 0
        labelSheet(listOf(LabelContent(List(200) { "word" }.joinToString(" ")))) {
            measured++
            4f
        }
        assertTrue(measured < 10, "measured $measured times")
    }
}
