package net.waffelo.koboldpress.protocol

import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CommandFramesTest {
    private fun assertGolden(
        name: String,
        frame: Frame,
    ) = assertContentEquals(Golden.commands.getValue(name), frame.toBytes(), name)

    @Test
    fun startSessionMatchesGolden() = assertGolden("startSession", CommandFrames.startSession())

    @Test
    fun statusMatchesGolden() = assertGolden("status", CommandFrames.status())

    @Test
    fun getInfoMatchesGolden() = assertGolden("getInfo", CommandFrames.getInfo())

    @Test
    fun readSettingsMatchesGolden() = assertGolden("readSettings", CommandFrames.readSettings())

    @Test
    fun writeAutoOffMatchesGolden() {
        assertGolden("writeAutoOff3", CommandFrames.writeAutoOff(3))
        assertGolden("writeAutoOff5", CommandFrames.writeAutoOff(5))
        assertGolden("writeAutoOff10", CommandFrames.writeAutoOff(10))
    }

    @Test
    fun printReadyMatchesGolden() {
        assertGolden("printReady0", CommandFrames.printReady(0u))
        assertGolden("printReady1", CommandFrames.printReady(1u))
        assertGolden("printReady1157644", CommandFrames.printReady(1_157_644u))
        assertGolden("printReadyMax", CommandFrames.printReady(UInt.MAX_VALUE))
    }

    @Test
    fun rebootMatchesGolden() = assertGolden("reboot", CommandFrames.reboot())

    @Test
    fun everyGoldenCommandIsCovered() {
        assertEquals(12, Golden.commands.size)
    }

    @ParameterizedTest
    @ValueSource(ints = [-1, 0, 1, 2, 4, 6, 9, 11, 15, 255, 256])
    fun writeAutoOffRejectsUnsupportedValues(minutes: Int) {
        assertFailsWith<IllegalArgumentException> { CommandFrames.writeAutoOff(minutes) }
    }

    @Test
    fun autoOffChoicesAreThreeFiveTen() {
        assertEquals(listOf(3, 5, 10), CommandFrames.AUTO_OFF_CHOICES)
    }

    @Test
    fun knownCommandCodes() {
        assertEquals(0x0000, Command.StartSession.code)
        assertEquals(0x0101, Command.Status.code)
        assertEquals(0x0102, Command.GetInfo.code)
        assertEquals(0x0103, Command.Setting.code)
        assertEquals(0x0301, Command.PrintReady.code)
        assertEquals(0x0302, Command.PrintReceiveDataAck.code)
        assertEquals(0xFFFF, Command.Reboot.code)
        assertEquals(Command.Status, Command.of(0x0101))
        assertEquals(Command.Unknown(0x0201), Command.of(0x0201))
        assertEquals("STATUS", Command.Status.protocolName)
        assertEquals("0x0201", Command.of(0x0201).protocolName)
    }
}
