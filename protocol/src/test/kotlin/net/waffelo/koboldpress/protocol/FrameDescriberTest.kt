package net.waffelo.koboldpress.protocol

import kotlin.test.Test
import kotlin.test.assertEquals

class FrameDescriberTest {
    private fun golden(
        group: String,
        name: String,
    ) = Golden.cases(group).single { it.str("name") == name }.frame()

    private fun received(frame: Frame) = FrameDescriber.describe(frame, Direction.RECEIVED)

    private fun sent(frame: Frame) = FrameDescriber.describe(frame, Direction.SENT)

    @Test
    fun describesSentCommands() {
        assertEquals("START_SESSION →", sent(CommandFrames.startSession()))
        assertEquals("STATUS →", sent(CommandFrames.status()))
        assertEquals("GET_INFO →", sent(CommandFrames.getInfo()))
        assertEquals("SETTING → read", sent(CommandFrames.readSettings()))
        assertEquals("SETTING → write auto-off 5 min", sent(CommandFrames.writeAutoOff(5)))
        assertEquals("PRINT_READY → JPEG 1157644 bytes", sent(CommandFrames.printReady(1_157_644u)))
        assertEquals("REBOOT →", sent(CommandFrames.reboot()))
    }

    @Test
    fun describesStatus() {
        assertEquals(
            "STATUS ← READY, battery 100 % (charging), flags none, progress 0 %",
            received(golden("status", "typicalReadyMains")),
        )
        assertEquals(
            "STATUS ← PRINT_PRINTING, battery 100 % (charging), flags none, progress 50 %",
            received(golden("status", "printing50")),
        )
        assertEquals(
            "STATUS ← READY, battery 55 %, flags none, progress 0 %",
            received(golden("status", "batteryOnly55")),
        )
    }

    @Test
    fun statusShowsFlagsAndErrors() {
        assertEquals(
            "STATUS ← READY, battery 100 % (charging), flags COVER_OPEN|NO_PAPER, progress 0 %",
            received(golden("status", "coverOpenAndNoPaper")),
        )
        assertEquals(
            "STATUS ← READY, battery 100 % (charging), flags COVER_OPEN|0x8000, progress 0 %",
            received(Frame.parse(golden("status", "unknownFlagBits").toBytes().also { it[13] = 0x01 })),
        )
        assertEquals(
            "STATUS ← TRANSIENT_ERROR, battery 100 % (charging), error HIGH_TEMPERATURE, flags none, progress 0 %",
            received(golden("status", "transientError")),
        )
    }

    @Test
    fun responseErrorByteIsShownFirst() {
        val frame = Frame(FrameKind.RESPONSE, 1, 0x21, Command.Setting.code, 0x11)
        assertEquals(true, received(frame).startsWith("SETTING ← refused BUSY, "), received(frame))
    }

    @Test
    fun describesSessionInfoAndSettings() {
        assertEquals("START_SESSION ← battery 100 %, MTU 65535", received(golden("session", "typical")))
        assertEquals(
            "GET_INFO ← PV223, serial EMFEMUL00001, address 00:1B:DC:0F:A1:B2, product 0x21",
            received(golden("deviceInfo", "navyWhite")),
        )
        assertEquals(
            "SETTING ← auto-off 3 min, firmware 1.4.13, TMD 0.0.24, 11 photos printed",
            received(golden("settings", "typical")),
        )
    }

    @Test
    fun describesPrintAcks() {
        assertEquals(
            "PRINT_RECEIVE_DATA_ACK ← READY, battery 100 % (charging), flags none, progress 0 %",
            received(golden("status", "printReceiveDataAck")),
        )
    }

    @Test
    fun unknownCommandsShowHex() {
        val frame = Frame(FrameKind.RESPONSE, 1, 0x21, 0x0201, 0x11)
        assertEquals("0x0201 ← refused BUSY, payload all zero", received(frame))
        val withData = Frame(FrameKind.RESPONSE, 1, 0x21, 0x0abc, 0, byteArrayOf(1, 0, 0x7f))
        assertEquals("0x0ABC ← payload 01 00 7f", received(withData))
    }
}
