package net.waffelo.koboldpress.protocol

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PrinterTransportTest {
    private class RecordingTransport : PrinterTransport {
        val writes = mutableListOf<ByteArray>()
        var connected = false
        val inbound = MutableSharedFlow<ByteArray>(extraBufferCapacity = 8)

        override suspend fun connect() {
            connected = true
        }

        override suspend fun write(bytes: ByteArray) {
            writes += bytes
        }

        override fun incoming(): Flow<ByteArray> = inbound

        override suspend fun close() {
            connected = false
        }
    }

    @Test
    fun recordsWritesAndDeliversIncoming() =
        runTest {
            val t = RecordingTransport()
            t.connect()
            assertTrue(t.connected)
            t.write(byteArrayOf(0x43, 0x0F))
            assertEquals(1, t.writes.size)
            assertContentEquals(byteArrayOf(0x43, 0x0F), t.writes[0])

            var received: ByteArray? = null
            val job = launch { received = t.incoming().first() }
            testScheduler.runCurrent()
            t.inbound.emit(byteArrayOf(0x43, 0xF0.toByte()))
            job.join()
            assertContentEquals(byteArrayOf(0x43, 0xF0.toByte()), received)

            t.close()
            assertTrue(!t.connected)
        }
}
