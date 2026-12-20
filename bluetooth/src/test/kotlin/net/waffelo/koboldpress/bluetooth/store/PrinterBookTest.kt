package net.waffelo.koboldpress.bluetooth.store

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PrinterBookTest {
    private fun p(
        a: String,
        n: String = "Canon (AB:CD) Mini Printer",
    ) = SavedPrinter(address = a, name = n)

    @Test
    fun firstPrinterBecomesDefault() {
        val b = PrinterBook().upsert(p("AA:AA")).upsert(p("BB:BB"))
        assertEquals("AA:AA", b.defaultPrinter?.address)
        assertEquals(2, b.printers.size)
    }

    @Test
    fun upsertReplacesByAddressCaseInsensitiveKeepingPosition() {
        val b = PrinterBook().upsert(p("AA:AA")).upsert(p("BB:BB")).upsert(p("aa:aa").copy(nickname = "Desk"))
        assertEquals(listOf("AA:AA", "BB:BB"), b.printers.map { it.address })
        assertEquals("Desk", b.printers[0].displayName)
    }

    @Test
    fun removeDefaultPromotesFirstRemaining() {
        val b = PrinterBook().upsert(p("AA:AA")).upsert(p("BB:BB")).remove("AA:AA")
        assertEquals("BB:BB", b.defaultPrinter?.address)
        assertNull(b.remove("BB:BB").defaultAddress)
    }

    @Test
    fun removeNonDefaultKeepsDefault() {
        val b =
            PrinterBook()
                .upsert(p("AA:AA"))
                .upsert(p("BB:BB"))
                .setDefault("BB:BB")
                .remove("AA:AA")
        assertEquals("BB:BB", b.defaultAddress)
    }

    @Test
    fun setDefaultIgnoresUnknown() {
        val b = PrinterBook().upsert(p("AA:AA")).setDefault("ZZ:ZZ")
        assertEquals("AA:AA", b.defaultAddress)
    }

    @Test
    fun updateLastSeenKeepsOldValuesOnNull() {
        val b =
            PrinterBook()
                .upsert(p("AA:AA"))
                .updateLastSeen("AA:AA", 80, "1.2", 10L)
                .updateLastSeen("AA:AA", null, null, 20L)
        val x = b.printers.single()
        assertEquals(80, x.lastBatteryPercent)
        assertEquals("1.2", x.lastFirmware)
        assertEquals(20L, x.lastSeenEpochMs)
    }

    @Test
    fun jsonRoundTripAndTolerance() {
        val list = listOf(p("AA:AA").copy(stickerOffsetXmm = 0.3f, lastBatteryPercent = 5))
        assertEquals(list, PrinterBook.decodePrinters(PrinterBook.encodePrinters(list)))
        assertEquals(emptyList<SavedPrinter>(), PrinterBook.decodePrinters("{garbage"))
        assertEquals(emptyList<SavedPrinter>(), PrinterBook.decodePrinters(null))
        assertEquals(
            "x",
            PrinterBook.decodePrinters("""[{"address":"A","name":"x","future":1}]""").single().name,
        )
    }

    @Test
    fun danglingDefaultIsRepairedOnUpsert() {
        val b = PrinterBook(listOf(p("AA:AA")), "ZZ:ZZ").upsert(p("BB:BB"))
        assertEquals("AA:AA", b.defaultAddress)
    }

    @Test
    fun lowerCaseAddressesNormalisedInRemoveAndSetDefault() {
        val b = PrinterBook().upsert(p("AA:AA")).upsert(p("BB:BB")).setDefault("bb:bb")
        assertEquals("BB:BB", b.defaultAddress)
        assertEquals(listOf("BB:BB"), b.remove("aa:aa").printers.map { it.address })
    }

    @Test
    fun corruptElementIsSkippedNotFatal() {
        val text =
            """[{"address":"A","name":"ok"},{"name":"no address"},""" +
                """{"address":"B","name":"b","stickerOffsetXmm":"x"}]"""
        val list = PrinterBook.decodePrinters(text)
        assertEquals(listOf("A"), list.map { it.address })
    }

    @Test
    fun parsePrintersNullWhenNotAnArray() {
        assertNull(PrinterBook.parsePrinters("{garbage"))
        assertNull(PrinterBook.parsePrinters("""{"a":1}"""))
        assertEquals(emptyList<SavedPrinter>(), PrinterBook.parsePrinters(""))
    }

    @Test
    fun renameSetsAndClearsNickname() {
        val b = PrinterBook().upsert(p("AA:AA")).upsert(p("BB:BB"))
        val named = b.rename("bb:bb", "  Kitchen ")
        assertEquals("Kitchen", named.printers[1].displayName)
        assertEquals("Canon (AB:CD) Mini Printer", named.printers[0].displayName)
        assertNull(named.rename("BB:BB", "   ").printers[1].nickname)
    }
}
