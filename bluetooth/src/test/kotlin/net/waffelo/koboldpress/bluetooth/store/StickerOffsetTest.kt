package net.waffelo.koboldpress.bluetooth.store

import kotlin.test.Test
import kotlin.test.assertEquals

class StickerOffsetTest {
    private val one = SavedPrinter("AA:AA", "One")
    private val two = SavedPrinter("BB:BB", "Two")

    @Test
    fun `the offset is kept for one printer only`() {
        val book = PrinterBook(listOf(one, two), "AA:AA").setStickerOffset("AA:AA", 0.4f, -0.2f)
        val saved = book.printers.first { it.address == "AA:AA" }
        assertEquals(0.4f, saved.stickerOffsetXmm)
        assertEquals(-0.2f, saved.stickerOffsetYmm)
        assertEquals(0f, book.printers.first { it.address == "BB:BB" }.stickerOffsetXmm)
    }
}
