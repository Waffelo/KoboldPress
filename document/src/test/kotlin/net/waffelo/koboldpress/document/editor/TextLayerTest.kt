package net.waffelo.koboldpress.document.editor

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class TextLayerTest {
    private val document = Document().addText(TextStyle("Kobold"), 30f, 8f)

    @Test
    fun `text is added in the middle of the page`() {
        val t = document.layers.single().transform
        assertEquals(Transform(PAGE_WIDTH / 2, PAGE_HEIGHT / 2, 30f, 8f), t)
    }

    @Test
    fun `changing the text keeps its place`() {
        val turned = document.setRotation(1, 30f)
        val changed = turned.setText(1, TextStyle("Press"), 40f, 9f).layers.single() as TextLayer
        assertEquals("Press", changed.style.text)
        assertEquals(
            turned.layers
                .single()
                .transform
                .copy(width = 40f, height = 9f),
            changed.transform,
        )
    }

    @Test
    fun `photo commands leave text alone`() {
        assertEquals(document, document.crop(1, Crop(0f, 0f, 0.5f, 0.5f)))
        assertEquals(document, document.adjust(1, Adjustments(brightness = 0.5f)))
    }

    @Test
    fun `a locked text is not changed`() {
        val locked = document.setLocked(1, true)
        assertEquals(locked, locked.setText(1, TextStyle("Press"), 40f, 9f))
    }

    @Test
    fun `text and photos serialize together`() {
        val mixed = document.addPhoto("a", 100, 150).duplicate(1)
        assertEquals(mixed, Json.decodeFromString<Document>(Json.encodeToString(mixed)))
    }
}
