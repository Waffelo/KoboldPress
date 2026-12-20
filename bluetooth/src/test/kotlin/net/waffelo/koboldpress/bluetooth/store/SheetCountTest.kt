package net.waffelo.koboldpress.bluetooth.store

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SheetCountTest {
    private val address = "11:22:33:44:55:66"
    private val book = PrinterBook(listOf(SavedPrinter(address, "Canon")), address)

    private val PrinterBook.left get() = printers.single().sheetsLeft

    @Test
    fun `prints count a loaded pack down and stop at zero`() {
        val one = book.setSheets(address, 1)

        assertEquals(0, one.useSheet(address).left)
        assertEquals(0, one.useSheet(address).useSheet(address).left)
    }

    @Test
    fun `without a pack nothing is counted`() {
        assertNull(book.useSheet(address).left)
        assertNull(book.paperEmpty(address).left)
    }

    @Test
    fun `print times are averaged`() {
        val twice = book.timed(address, 40f).timed(address, 50f)

        assertEquals(43f, twice.printers.single().printSeconds)
    }

    @Test
    fun `an empty printer empties the count`() {
        assertEquals(0, book.setSheets(address, 10).paperEmpty(address).left)
    }
}
