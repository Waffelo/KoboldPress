package net.waffelo.koboldpress.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CodesTest {
    @Test
    fun errorCodesMatchProtocolTable() {
        val expected =
            mapOf(
                0x00 to "NO_ERROR",
                0x11 to "BUSY",
                0x12 to "HIGH_TEMPERATURE",
                0x13 to "LOW_TEMPERATURE",
                0x14 to "BATTERY_TOO_LOW",
                0x15 to "OPEN_COVER",
                0x16 to "PAPER_EMPTY",
                0x17 to "WRONG_SMART_SHEET",
                0x21 to "PRINT_DATA_ERROR",
                0x22 to "PRINT_OPEN_COVER",
                0x23 to "PRINT_PAPER_EMPTY",
                0x24 to "PRINT_WRONG_SMART_SHEET",
                0x25 to "CAMERA_WRITE_ERROR",
            )
        for ((code, name) in expected) {
            val error = ErrorCode.of(code)
            assertEquals(code, error.code)
            assertEquals(name, error.protocolName)
            assertFalse(error is ErrorCode.Unknown, name)
        }
    }

    @Test
    fun errorCodePhases() {
        assertEquals(ErrorPhase.NONE, ErrorCode.NoError.phase)
        assertEquals(ErrorPhase.BEFORE_PRINT, ErrorCode.Busy.phase)
        assertEquals(ErrorPhase.BEFORE_PRINT, ErrorCode.WrongSmartSheet.phase)
        assertEquals(ErrorPhase.DURING_PRINT, ErrorCode.PrintDataError.phase)
        assertEquals(ErrorPhase.DURING_PRINT, ErrorCode.CameraWriteError.phase)
        assertEquals(ErrorPhase.UNKNOWN, ErrorCode.of(0x3C).phase)
    }

    @Test
    fun unknownErrorCodeDoesNotCrash() {
        val error = ErrorCode.of(0x3C)
        assertEquals(ErrorCode.Unknown(0x3C), error)
        assertEquals("UNKNOWN_0x3C", error.protocolName)
    }

    @Test
    fun queueStatusesMatchProtocolTable() {
        assertEquals(QueueStatus.Ready, QueueStatus.of(0x00))
        assertEquals(QueueStatus.PrintPreparation, QueueStatus.of(0x01))
        assertEquals(QueueStatus.PrintPrinting, QueueStatus.of(0x04))
        assertEquals(QueueStatus.PaperJam, QueueStatus.of(0x10))
        assertEquals(QueueStatus.TransientError, QueueStatus.of(0xF0))
        assertEquals(QueueStatus.RecoverableError, QueueStatus.of(0xF1))
        assertEquals(QueueStatus.Unknown(0x42), QueueStatus.of(0x42))
        assertEquals("PRINT_PRINTING", QueueStatus.PrintPrinting.protocolName)
        assertEquals("UNKNOWN_0x42", QueueStatus.of(0x42).protocolName)
    }

    @Test
    fun queueFlagsDecodeEachBit() {
        assertTrue(QueueFlags(0).isEmpty)
        assertTrue(QueueFlags(0x01).coverOpen)
        assertTrue(QueueFlags(0x02).noPaper)
        assertTrue(QueueFlags(0x04).wrongPaper)
        assertTrue(QueueFlags(0x08).scanningSmartSheet)
        assertTrue(QueueFlags(0x10).smartSheetError)
        assertFalse(QueueFlags(0x10).coverOpen)
        assertEquals(setOf(QueueFlag.COVER_OPEN, QueueFlag.NO_PAPER), QueueFlags(0x03).known)
        assertEquals(0, QueueFlags(0x1F).unknownBits)
    }

    @Test
    fun queueFlagsKeepUnknownBits() {
        val flags = QueueFlags(0x8021)
        assertEquals(setOf(QueueFlag.COVER_OPEN), flags.known)
        assertEquals(0x8020, flags.unknownBits)
        assertFalse(flags.isEmpty)
    }
}
