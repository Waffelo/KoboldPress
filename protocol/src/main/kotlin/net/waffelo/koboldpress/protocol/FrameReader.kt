package net.waffelo.koboldpress.protocol

/**
 * Reassembles 34-byte response frames from the RFCOMM byte stream, which delivers arbitrary chunks.
 *
 * Synchronises on the `43 F0` response start code: bytes before it are dropped and counted in [discarded].
 * A trailing `43` is kept, since it may be the first half of the next start code. Command frames (`43 0F`)
 * are not responses and are discarded too.
 *
 * Not thread-safe: feed it from a single collector. Port of `FrameReader` in m4mmon/canon_zoemini2
 * (`zoemini/protocol.py`, MIT).
 */
class FrameReader {
    private var buffer = ByteArray(0)

    /** Number of bytes dropped while looking for a start code. */
    var discarded: Long = 0
        private set

    /** Appends [data] and returns every complete frame now available, in order. */
    fun feed(data: ByteArray): List<Frame> {
        buffer += data
        val frames = mutableListOf<Frame>()
        while (true) {
            val start = indexOfStart()
            if (start < 0) {
                val keep = if (buffer.lastOrNull() == START_HIGH) 1 else 0
                drop(buffer.size - keep)
                return frames
            }
            drop(start)
            if (buffer.size < Frame.LENGTH) return frames
            frames += Frame.parse(buffer.copyOfRange(0, Frame.LENGTH))
            buffer = buffer.copyOfRange(Frame.LENGTH, buffer.size)
        }
    }

    /** Forgets any partially received frame (e.g. after a reconnect). [discarded] is kept. */
    fun reset() {
        buffer = ByteArray(0)
    }

    private fun drop(count: Int) {
        if (count == 0) return
        discarded += count
        buffer = buffer.copyOfRange(count, buffer.size)
    }

    private fun indexOfStart(): Int {
        for (i in 0 until buffer.size - 1) {
            if (buffer[i] == START_HIGH && buffer[i + 1] == START_LOW) return i
        }
        return -1
    }

    private companion object {
        const val START_HIGH: Byte = 0x43
        val START_LOW: Byte = 0xF0.toByte()
    }
}
