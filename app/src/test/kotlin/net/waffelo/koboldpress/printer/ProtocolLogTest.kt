package net.waffelo.koboldpress.printer

import net.waffelo.koboldpress.protocol.Direction
import net.waffelo.koboldpress.protocol.Frame
import net.waffelo.koboldpress.protocol.FrameKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.ZoneOffset

class ProtocolLogTest {
    private val frame = Frame(FrameKind.COMMAND, 0x0021, 0, 0x0000, 0)

    @Test
    fun keepsOnlyTheNewestEntries() {
        var now = 0L
        val log = ProtocolLog(max = 3) { now++ }
        repeat(5) { log.onFrame(Direction.SENT, frame) }
        assertEquals(listOf(2L, 3L, 4L), log.entries.value.map { it.epochMs })
    }

    @Test
    fun exportHasTimeAndDescriptionPerLine() {
        val log = ProtocolLog(max = 10) { 3_723_004L }
        log.onFrame(Direction.SENT, frame)
        val text = log.text(ZoneOffset.UTC)
        assertTrue(text.startsWith("01:02:03.004 "), text)
        assertEquals(1, text.lines().size)
    }

    @Test
    fun clearEmpties() {
        val log = ProtocolLog { 0L }
        log.onFrame(Direction.RECEIVED, frame)
        log.clear()
        assertEquals(emptyList<ProtocolLog.Entry>(), log.entries.value)
    }
}
