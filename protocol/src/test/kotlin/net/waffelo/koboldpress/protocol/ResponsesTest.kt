package net.waffelo.koboldpress.protocol

import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Decoders checked value for value against m4mmon/canon_zoemini2's Python decoders (golden fixtures). */
class ResponsesTest {
    private fun assertPower(
        expected: JsonObject,
        actual: PowerState,
        name: String,
    ) {
        assertEquals(expected.int("battery"), actual.batteryPercent, name)
        assertEquals(expected.bool("charging"), actual.charging, name)
        assertEquals(expected.int("voltageRaw"), actual.rawVoltage, name)
    }

    @Test
    fun sessionInfoMatchesGolden() {
        val cases = Golden.cases("session")
        assertEquals(2, cases.size)
        for (case in cases) {
            val name = case.str("name")
            val info = SessionInfo.decode(case.frame())
            assertPower(case.obj("power"), info.power, name)
            assertEquals(case.int("mtu"), info.mtu, name)
            assertEquals(case.int("unknown8"), info.unknown0, name)
        }
    }

    @Test
    fun printerStatusMatchesGolden() {
        val cases = Golden.cases("status")
        assertEquals(23, cases.size)
        for (case in cases) {
            val name = case.str("name")
            val status = PrinterStatus.decode(case.frame())
            assertPower(case.obj("power"), status.power, name)
            assertEquals(case.int("error"), status.error.code, name)
            assertEquals(case.str("errorName"), status.error.protocolName, name)
            assertEquals(case.int("queueStatus"), status.queueStatus.code, name)
            assertEquals(case.str("queueStatusName"), status.queueStatus.protocolName, name)
            assertEquals(case.int("queueFlags"), status.flags.raw, name)
            assertEquals(case.int("progress"), status.progress, name)
            assertEquals(case.strOrNull("blockingReason"), status.blockingReason()?.pythonText(), name)
        }
    }

    /** The text m4mmon's `Status.blocking_reason()` returns for the same condition. */
    private fun BlockingReason.pythonText(): String =
        when (this) {
            BlockingReason.CoverOpen -> "cover open"
            BlockingReason.OutOfPaper -> "out of paper"
            BlockingReason.SmartSheetError -> "smart sheet error"
            BlockingReason.WrongPaper -> "wrong paper"
            is BlockingReason.Error -> code.protocolName
            is BlockingReason.Busy -> "printer busy (${queueStatus.protocolName})"
        }

    @Test
    fun deviceInfoMatchesGolden() {
        val cases = Golden.cases("deviceInfo")
        assertEquals(5, cases.size)
        for (case in cases) {
            val name = case.str("name")
            val info = DeviceInfo.decode(case.frame())
            assertEquals(case.int("productCode"), info.productCode, name)
            assertEquals(case.str("btAddress"), info.btAddress, name)
            assertEquals(case.str("serial"), info.serial, name)
            assertEquals(case.str("model"), info.model, name)
        }
    }

    @Test
    fun printerSettingsMatchGolden() {
        val cases = Golden.cases("settings")
        assertEquals(3, cases.size)
        for (case in cases) {
            val name = case.str("name")
            val settings = PrinterSettings.decode(case.frame())
            assertEquals(case.int("autoOffMinutes"), settings.autoOffMinutes, name)
            assertEquals(case.str("firmware"), settings.firmware, name)
            assertEquals(case.str("tmdVersion"), settings.tmdVersion, name)
            assertEquals(case.int("photosPrinted"), settings.photosPrinted, name)
            assertEquals(case.int("colourId"), settings.colourId, name)
            assertEquals(case.int("unknown4"), settings.unknown4, name)
            assertEquals(case.int("unknown9to10"), settings.unknown9to10, name)
        }
    }

    private fun status(name: String) =
        PrinterStatus.decode(
            Golden
                .cases("status")
                .single {
                    it.str("name") == name
                }.frame(),
        )

    @Test
    fun readyToPrintOnlyWhenIdleClearAndNotCalibrating() {
        assertTrue(status("typicalReadyMains").isReadyToPrint)
        assertTrue(status("doneReady100").isReadyToPrint)
        assertTrue(status("unknownFlagBits").isReadyToPrint)
        // Python leaves calibration to its wait loop; here it is part of the readiness check.
        assertFalse(status("calibrating").isReadyToPrint)
        for (name in listOf("printing50", "paperJam", "coverOpen", "noPaper", "busyError", "unknownQueueStatus")) {
            assertFalse(status(name).isReadyToPrint, name)
        }
    }

    @Test
    fun paperState() {
        assertEquals(PaperState.OK, status("typicalReadyMains").paperState)
        assertEquals(PaperState.EMPTY, status("noPaper").paperState)
        assertEquals(PaperState.EMPTY, status("recoverableError").paperState)
        assertEquals(PaperState.WRONG, status("wrongPaper").paperState)
        assertEquals(PaperState.JAMMED, status("paperJam").paperState)
        assertEquals(PaperState.CALIBRATING, status("calibrating").paperState)
        assertEquals(PaperState.SMART_SHEET_ERROR, status("smartSheetError").paperState)
        assertEquals(PaperState.OK, status("coverOpen").paperState)
    }

    @Test
    fun bodyColourFromThirdSerialCharacter() {
        val colours =
            Golden
                .cases(
                    "deviceInfo",
                ).associate { it.str("name") to DeviceInfo.decode(it.frame()).bodyColour }
        assertEquals(BodyColour.NavyAndWhite, colours["navyWhite"])
        assertEquals(BodyColour.PearlWhite, colours["pearlWhite"])
        assertEquals(BodyColour.BlackPinkRoseGold, colours["productCode22"])
        assertEquals(BodyColour.Unknown(null), colours["emptyStrings"])
        assertEquals(BodyColour.Blue, BodyColour.ofSerial("XXC"))
        assertEquals(BodyColour.RoseGoldAndWhite, BodyColour.ofSerial("XXD"))
        assertEquals(BodyColour.PearlWhiteAndSilver, BodyColour.ofSerial("XXE"))
        assertEquals(BodyColour.Unknown('Z'), BodyColour.ofSerial("XXZ"))
    }

    private fun goldenBytes(kind: String): ByteArray {
        val case = Golden.cases(kind).first()
        return case.frame().toBytes()
    }

    @Test
    fun headerErrorByteIsExposed() {
        val ok = status("typicalReadyMains")
        assertEquals(ErrorCode.NoError, ok.headerError)
        val bytes = goldenBytes("status").also { it[7] = 0x11 }
        val refused = PrinterStatus.decode(Frame.parse(bytes))
        assertEquals(ErrorCode.Busy, refused.headerError)
        assertEquals(QueueStatus.Ready, refused.queueStatus)
        val info = goldenBytes("deviceInfo").also { it[7] = 0x99.toByte() }
        assertEquals(ErrorCode.Unknown(0x99), DeviceInfo.decode(Frame.parse(info)).headerError)
        val session = goldenBytes("session").also { it[7] = 0x14 }
        assertEquals(ErrorCode.BatteryTooLow, SessionInfo.decode(Frame.parse(session)).headerError)
        val settings = goldenBytes("settings").also { it[7] = 0x11 }
        assertEquals(ErrorCode.Busy, PrinterSettings.decode(Frame.parse(settings)).headerError)
    }

    @Test
    fun powerWordBits() {
        val power = PowerState.fromWord(0x81E4)
        assertEquals(100, power.batteryPercent)
        assertTrue(power.charging)
        assertEquals(0x81, power.rawVoltage)
        assertEquals(PowerState(42, charging = false, rawVoltage = 0x7A), PowerState.fromWord(0x7A2A))
        assertFalse(PowerState.fromWord(0x7A2A).charging)
    }

    @Test
    fun decodersNeverThrowOnArbitraryPayloads() {
        val random = java.util.Random(42)
        repeat(500) {
            val payload = ByteArray(Frame.PAYLOAD_LENGTH).also { random.nextBytes(it) }
            val frame = Frame(FrameKind.RESPONSE, 1, 0x21, 0x0102, random.nextInt(256), payload)
            SessionInfo.decode(frame)
            PrinterStatus.decode(frame).paperState
            DeviceInfo.decode(frame).bodyColour
            PrinterSettings.decode(frame)
        }
    }
}
