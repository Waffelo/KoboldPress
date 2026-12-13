package net.waffelo.koboldpress.bluetooth.pairing

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PrinterNamesTest {
    @Test
    fun matchesCanonNames() {
        assertTrue(PrinterNames.isPrinterName("Canon (AB:CD) Mini Printer"))
        assertTrue(PrinterNames.isPrinterName("Canon iNSPiC Instant Camera"))
    }

    @Test
    fun rejectsOthers() {
        assertFalse(PrinterNames.isPrinterName("Canon (AB:CD) Scanner"))
        assertFalse(PrinterNames.isPrinterName("HP Mini Printer"))
        assertFalse(PrinterNames.isPrinterName(null))
    }
}
