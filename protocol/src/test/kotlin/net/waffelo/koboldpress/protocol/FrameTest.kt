package net.waffelo.koboldpress.protocol

import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

class FrameTest {
    @Test
    fun parsesResponseHeaderAndPayload() {
        val frame = Frame.parse("43f000012101010081e4000000000000000000000000000000000000000000000000".hexToBytes())
        assertEquals(FrameKind.RESPONSE, frame.kind)
        assertEquals(0x0001, frame.deviceType)
        assertEquals(0x21, frame.deviceCode)
        assertEquals(0x0101, frame.command)
        assertEquals(0, frame.status)
        assertEquals(Frame.PAYLOAD_LENGTH, frame.payload().size)
        assertEquals(0x81, frame.payloadByte(0))
        assertEquals(0xE4, frame.payloadByte(1))
    }

    @Test
    fun readsBigEndianMultiByteValues() {
        val frame = CommandFrames.printReady(UInt.MAX_VALUE)
        assertEquals(0xFFFF, frame.payloadUShort(0))
        assertEquals(0xFFFF_FFFFL, frame.payloadUInt(0))
        assertEquals(1_157_644L, CommandFrames.printReady(1_157_644u).payloadUInt(0))
    }

    @Test
    fun parseRoundTripsThroughToBytes() {
        val bytes = "43f0000121010300" + "0301040d0518000b000002" + "00".repeat(15)
        assertContentEquals(bytes.hexToBytes(), Frame.parse(bytes.hexToBytes()).toBytes())
    }

    @ParameterizedTest
    @ValueSource(ints = [0, 1, 33, 35, 68])
    fun parseRejectsWrongLength(length: Int) {
        val bytes = ByteArray(length).also { if (length >= 2) it[0] = 0x43 }
        assertFailsWith<FrameFormatException> { Frame.parse(bytes) }
    }

    @Test
    fun parseRejectsUnknownStartCode() {
        val bytes = ByteArray(Frame.LENGTH).also { it[0] = 0x43 }
        assertFailsWith<FrameFormatException> { Frame.parse(bytes) }
    }

    @Test
    fun shortPayloadIsZeroPadded() {
        val frame = Frame(FrameKind.COMMAND, 1, 0x20, 0x0103, 1, byteArrayOf(5))
        assertEquals(Frame.PAYLOAD_LENGTH, frame.payload().size)
        assertEquals(5, frame.payloadByte(0))
        assertEquals(0, frame.payloadByte(25))
    }

    @Test
    fun rejectsOversizedPayloadAndOutOfRangeFields() {
        assertFailsWith<IllegalArgumentException> { Frame(FrameKind.COMMAND, 1, 0x20, 0x0101, 0, ByteArray(27)) }
        assertFailsWith<IllegalArgumentException> { Frame(FrameKind.COMMAND, 0x10000, 0x20, 0x0101, 0) }
        assertFailsWith<IllegalArgumentException> { Frame(FrameKind.COMMAND, 1, 0x100, 0x0101, 0) }
        assertFailsWith<IllegalArgumentException> { Frame(FrameKind.COMMAND, 1, 0x20, -1, 0) }
        assertFailsWith<IllegalArgumentException> { Frame(FrameKind.COMMAND, 1, 0x20, 0x0101, 256) }
    }

    @ParameterizedTest
    @ValueSource(ints = [0x0201, 0x0202, 0x0203])
    fun firmwareUpdateCommandFramesCannotBeBuilt(code: Int) {
        assertFailsWith<IllegalArgumentException> { Frame(FrameKind.COMMAND, 1, 0x20, code, 0) }
        val raw = Frame(FrameKind.COMMAND, 1, 0x20, 0x0101, 0).toBytes()
        raw[5] = (code shr 8).toByte()
        raw[6] = code.toByte()
        assertFailsWith<IllegalArgumentException> { Frame.parse(raw) }
    }

    @Test
    fun firmwareCodeIsAcceptedInResponses() {
        // The emulator answers a refused firmware command with BUSY; such a reply must still be readable.
        val frame = Frame(FrameKind.RESPONSE, 1, 0x21, 0x0201, 0x11)
        assertEquals(0x0201, frame.command)
    }

    @Test
    fun payloadIsDefensivelyCopied() {
        val source = byteArrayOf(1, 2, 3)
        val frame = Frame(FrameKind.COMMAND, 1, 0x20, 0x0103, 1, source)
        source[0] = 9
        frame.payload()[1] = 9
        assertEquals(1, frame.payloadByte(0))
        assertEquals(2, frame.payloadByte(1))
    }

    @Test
    fun equalityIsByContent() {
        val a = Frame(FrameKind.COMMAND, 1, 0x20, 0x0103, 1, byteArrayOf(3))
        val b = Frame(FrameKind.COMMAND, 1, 0x20, 0x0103, 1, byteArrayOf(3))
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, Frame(FrameKind.COMMAND, 1, 0x20, 0x0103, 1, byteArrayOf(5)))
    }

    @Test
    fun toStringShowsHex() {
        val text = CommandFrames.status().toString()
        assertEquals(true, text.contains("43 0f 00 01 20 01 01 00"), text)
    }
}
