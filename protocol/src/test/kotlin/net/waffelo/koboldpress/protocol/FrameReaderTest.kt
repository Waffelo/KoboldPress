package net.waffelo.koboldpress.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FrameReaderTest {
    private val status = Golden.cases("status").first().frame()
    private val settings = Golden.cases("settings").first().frame()

    @Test
    fun readsOneWholeFrame() {
        val reader = FrameReader()
        assertEquals(listOf(status), reader.feed(status.toBytes()))
        assertEquals(0L, reader.discarded)
    }

    @Test
    fun reassemblesAFrameSplitAtEveryOffset() {
        val bytes = status.toBytes()
        for (cut in 1 until bytes.size) {
            val reader = FrameReader()
            assertEquals(emptyList(), reader.feed(bytes.copyOfRange(0, cut)), "cut $cut")
            assertEquals(listOf(status), reader.feed(bytes.copyOfRange(cut, bytes.size)), "cut $cut")
            assertEquals(0L, reader.discarded, "cut $cut")
        }
    }

    @Test
    fun reassemblesByteByByte() {
        val reader = FrameReader()
        val out = (status.toBytes() + settings.toBytes()).flatMap { reader.feed(byteArrayOf(it)) }
        assertEquals(listOf(status, settings), out)
    }

    @Test
    fun readsTwoFramesInOneChunk() {
        val reader = FrameReader()
        assertEquals(listOf(status, settings), reader.feed(status.toBytes() + settings.toBytes()))
    }

    @Test
    fun skipsGarbageBeforeAndBetweenFrames() {
        val reader = FrameReader()
        val garbage = byteArrayOf(0x00, 0x11, 0x43, 0x0F, 0x22)
        val out = reader.feed(garbage + status.toBytes() + garbage + garbage + settings.toBytes())
        assertEquals(listOf(status, settings), out)
        assertEquals(3L * garbage.size, reader.discarded)
    }

    @Test
    fun keepsATrailing43ThatMayStartTheNextHeader() {
        val reader = FrameReader()
        assertEquals(emptyList(), reader.feed(byteArrayOf(0x01, 0x02, 0x43)))
        assertEquals(2L, reader.discarded)
        val bytes = status.toBytes()
        assertEquals(listOf(status), reader.feed(bytes.copyOfRange(1, bytes.size)))
        assertEquals(2L, reader.discarded)
    }

    @Test
    fun trailing43NotFollowedByF0IsDiscardedLater() {
        val reader = FrameReader()
        reader.feed(byteArrayOf(0x43))
        assertEquals(0L, reader.discarded)
        assertEquals(listOf(status), reader.feed(byteArrayOf(0x55) + status.toBytes()))
        assertEquals(2L, reader.discarded)
    }

    @Test
    fun resyncsAfterATruncatedFrame() {
        // A frame cut short by a new header: the reader cannot know, so it reads 34 bytes from the first header.
        // The surplus bytes of the real frame are then discarded until the next 43 F0.
        val reader = FrameReader()
        val truncated = status.toBytes().copyOfRange(0, 10)
        val out = reader.feed(truncated + settings.toBytes() + status.toBytes())
        assertEquals(2, out.size)
        assertEquals(status, out.last())
        assertTrue(reader.discarded > 0)
    }

    @Test
    fun ignoresCommandFramesEchoedOnTheLink() {
        val reader = FrameReader()
        val out = reader.feed(CommandFrames.status().toBytes() + status.toBytes())
        assertEquals(listOf(status), out)
        assertEquals(Frame.LENGTH.toLong(), reader.discarded)
    }

    @Test
    fun resetDropsBufferedBytes() {
        val reader = FrameReader()
        reader.feed(status.toBytes().copyOfRange(0, 20))
        reader.reset()
        assertEquals(listOf(settings), reader.feed(settings.toBytes()))
    }
}
