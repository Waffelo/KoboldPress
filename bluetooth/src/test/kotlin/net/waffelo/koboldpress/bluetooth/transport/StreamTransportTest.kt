package net.waffelo.koboldpress.bluetooth.transport

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class StreamTransportTest {
    private fun transport(
        vararg openers: SocketOpener,
        enabled: Boolean = true,
    ) = StreamTransport(openers.toList(), Dispatchers.IO) { enabled }

    // kotlinx.coroutines stack-trace recovery may wrap an exception in a copy whose cause is the original.
    private fun rootCause(e: Throwable): Throwable = generateSequence(e) { it.cause }.last()

    private fun opener(socket: FakeByteSocket) = SocketOpener { socket }

    // Returns Unit: JUnit 5 silently skips test methods with a non-void return type.
    private fun test(block: suspend kotlinx.coroutines.CoroutineScope.() -> Any?) {
        runBlocking { withTimeout(5_000) { block() } }
    }

    @Test
    fun `incoming emits chunks then completes normally on EOF`() =
        test {
            val s = FakeByteSocket()
            val t = transport(opener(s))
            t.connect()
            s.feed(0x43, 0xF0)
            s.feed(1, 2, 3)
            s.eof()
            val chunks = t.incoming().toList()
            assertContentEquals(byteArrayOf(0x43, 0xF0.toByte()), chunks[0])
            assertContentEquals(byteArrayOf(1, 2, 3), chunks[1])
            assertEquals(2, chunks.size)
        }

    // Regression: PrinterClient starts its reader UNDISPATCHED from the main thread in a scope that already uses
    // the IO dispatcher; flowOn(io) then skipped the thread switch and the blocking read froze the UI (ANR).
    @Test
    fun `blocking read never runs on the collector's thread even when it starts undispatched`() =
        test {
            val s = FakeByteSocket()
            val t = transport(opener(s))
            t.connect()
            val caller = Thread.currentThread()
            val job =
                kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch(start = CoroutineStart.UNDISPATCHED) {
                    t.incoming().collect { }
                }
            assertTrue(s.readStarted.await(2, TimeUnit.SECONDS))
            assertNotNull(s.readThread)
            assertTrue(s.readThread !== caller, "read ran on the caller's thread")
            t.close()
            job.join()
        }

    @Test
    fun `incoming splits reads at the 1024 byte buffer`() =
        test {
            val s = FakeByteSocket()
            val t = transport(opener(s))
            t.connect()
            s.feed(ByteArray(2500) { it.toByte() })
            s.eof()
            val chunks = t.incoming().toList()
            assertEquals(listOf(1024, 1024, 452), chunks.map { it.size })
            assertContentEquals(ByteArray(2500) { it.toByte() }, chunks.reduce { a, b -> a + b })
        }

    @Test
    fun `incoming fails with PrinterDisconnectedException on IO error`() =
        test {
            val s = FakeByteSocket()
            val t = transport(opener(s))
            t.connect()
            s.feed(7)
            s.failRead(IOException("boom"))
            val got = mutableListOf<ByteArray>()
            val e = assertFailsWith<PrinterDisconnectedException> { t.incoming().collect { got += it } }
            assertEquals(1, got.size)
            assertEquals("boom", rootCause(e).message)
        }

    @Test
    fun `close during read completes incoming normally`() =
        test {
            val s = FakeByteSocket()
            val t = transport(opener(s))
            t.connect()
            val result = async(Dispatchers.Default) { t.incoming().toList() }
            s.feed(9)
            assertTrue(s.readStarted.await(2, TimeUnit.SECONDS))
            t.close()
            assertEquals(1, result.await().size)
        }

    @Test
    fun `second collection is rejected`() =
        test {
            val s = FakeByteSocket()
            val t = transport(opener(s))
            t.connect()
            s.eof()
            t.incoming().toList()
            assertFailsWith<IllegalStateException> { t.incoming().toList() }
        }

    @Test
    fun `cancelling the collector closes the socket`() =
        test {
            val s = FakeByteSocket()
            val t = transport(opener(s))
            t.connect()
            val job = launch(Dispatchers.Default) { t.incoming().collect { } }
            assertTrue(s.readStarted.await(2, TimeUnit.SECONDS))
            job.cancelAndJoin()
            assertTrue(s.closeCount.get() >= 1)
        }

    @Test
    fun `write sends bytes and flushes`() =
        test {
            val s = FakeByteSocket()
            val t = transport(opener(s))
            t.connect()
            t.write(byteArrayOf(1, 2, 3))
            assertContentEquals(byteArrayOf(1, 2, 3), s.written.toByteArray())
            assertEquals(1, s.flushCount)
        }

    @Test
    fun `write IO error maps to PrinterDisconnectedException`() =
        test {
            val s = FakeByteSocket().also { it.writeError = IOException("broken pipe") }
            val t = transport(opener(s))
            t.connect()
            assertFailsWith<PrinterDisconnectedException> { t.write(byteArrayOf(1)) }
        }

    @Test
    fun `write before connect is a programming error`() =
        test {
            val t = transport(opener(FakeByteSocket()))
            assertFailsWith<IllegalStateException> { t.write(byteArrayOf(1)) }
        }

    @Test
    fun `connect failure maps to PrinterUnreachableException`() =
        test {
            val s = FakeByteSocket(FakeByteSocket.ConnectBehavior.Fail(IOException("read failed, socket might closed")))
            val t = transport(opener(s))
            val e = assertFailsWith<PrinterUnreachableException> { t.connect() }
            assertNotNull(e.cause)
            assertTrue(s.closeCount.get() >= 1)
        }

    @Test
    fun `falls back to second opener when first fails`() =
        test {
            val bad = FakeByteSocket(FakeByteSocket.ConnectBehavior.Fail(IOException("sdp")))
            val good = FakeByteSocket()
            val t = transport(opener(bad), opener(good))
            t.connect()
            t.write(byteArrayOf(5))
            assertContentEquals(byteArrayOf(5), good.written.toByteArray())
        }

    @Test
    fun `opener IO failure falls through and reports unreachable if all fail`() =
        test {
            val t =
                transport(
                    SocketOpener { throw IOException("no reflection") },
                    SocketOpener { throw IOException("no socket") },
                )
            val e = assertFailsWith<PrinterUnreachableException> { t.connect() }
            assertEquals("no socket", rootCause(e).message)
        }

    @Test
    fun `SecurityException maps to BluetoothPermissionException without fallback`() =
        test {
            var secondTried = false
            val t =
                transport(
                    SocketOpener { throw SecurityException("BLUETOOTH_CONNECT") },
                    SocketOpener {
                        secondTried = true
                        FakeByteSocket()
                    },
                )
            assertFailsWith<BluetoothPermissionException> { t.connect() }
            assertTrue(!secondTried)
        }

    @Test
    fun `SecurityException from socket connect maps to BluetoothPermissionException`() =
        test {
            val s = FakeByteSocket(FakeByteSocket.ConnectBehavior.Fail(SecurityException("denied")))
            assertFailsWith<BluetoothPermissionException> { transport(opener(s)).connect() }
        }

    @Test
    fun `adapter off maps to BluetoothDisabledException`() =
        test {
            val s = FakeByteSocket()
            assertFailsWith<BluetoothDisabledException> { transport(opener(s), enabled = false).connect() }
            assertEquals(0, s.closeCount.get())
        }

    @Test
    fun `cancelling connect closes the socket and surfaces cancellation`() =
        test {
            val s = FakeByteSocket(FakeByteSocket.ConnectBehavior.BlockUntilClosed)
            val t = transport(opener(s))
            val job = async(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) { t.connect() }
            assertTrue(s.connectStarted.await(2, TimeUnit.SECONDS))
            job.cancelAndJoin()
            assertTrue(job.isCancelled)
            assertTrue(s.closeCount.get() >= 1)
        }

    @Test
    fun `close during connect aborts without trying the next opener`() =
        test {
            val blocking = FakeByteSocket(FakeByteSocket.ConnectBehavior.BlockUntilClosed)
            var nextTried = false
            val t = transport(opener(blocking), SocketOpener { FakeByteSocket().also { nextTried = true } })
            val job = async(Dispatchers.Default) { runCatching { t.connect() } }
            assertTrue(blocking.connectStarted.await(2, TimeUnit.SECONDS))
            t.close()
            assertIs<PrinterUnreachableException>(job.await().exceptionOrNull())
            assertTrue(!nextTried)
        }

    @Test
    fun `close is idempotent and closes the socket`() =
        test {
            val s = FakeByteSocket()
            val t = transport(opener(s))
            t.connect()
            t.close()
            t.close()
            assertTrue(s.closeCount.get() >= 1)
            assertFailsWith<IllegalStateException> { t.connect() }
        }

    @Test
    fun `close before connect is harmless`() =
        test {
            val t = transport(opener(FakeByteSocket()))
            t.close()
            t.close()
        }

    @Test
    fun `connecting twice is rejected`() =
        test {
            val t = transport(opener(FakeByteSocket()))
            t.connect()
            assertFailsWith<IllegalStateException> { t.connect() }
        }

    @Test
    fun `close from a cancelled coroutine still closes the socket`() =
        test {
            val s = FakeByteSocket()
            val t = transport(opener(s))
            t.connect()
            // UNDISPATCHED: the body must be inside the try before the cancel, or the finally never runs.
            val job =
                launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
                    try {
                        awaitCancellation()
                    } finally {
                        t.close()
                    }
                }
            job.cancelAndJoin()
            assertTrue(s.closeCount.get() >= 1)
        }

    @Test
    fun `cancellation racing a completed connect does not leak the socket and connect can be retried`() =
        test {
            lateinit var job: Job
            // Cancels the connecting coroutine at the very end of connect(): the watcher closes the socket once,
            // connect() then still returns normally and publishes it; the published socket must be discarded.
            val racing = FakeByteSocket(onConnected = { job.cancel() })
            val retry = FakeByteSocket()
            var calls = 0
            val t = transport(SocketOpener { if (calls++ == 0) racing else retry })
            job = launch(Dispatchers.Default, start = CoroutineStart.LAZY) { t.connect() }
            job.start()
            job.join()
            assertTrue(job.isCancelled)
            assertTrue(racing.closeCount.get() >= 2, "published socket must be closed again after cancellation")
            assertFailsWith<IllegalStateException> { t.write(byteArrayOf(1)) }
            t.connect()
            t.write(byteArrayOf(4))
            assertContentEquals(byteArrayOf(4), retry.written.toByteArray())
        }

    @Test
    fun `failed early collect does not use up the single collector claim`() =
        test {
            val s = FakeByteSocket()
            val t = transport(opener(s))
            val flow = t.incoming()
            assertFailsWith<IllegalStateException> { flow.toList() }
            t.connect()
            s.eof()
            assertEquals(0, t.incoming().toList().size)
        }
}
