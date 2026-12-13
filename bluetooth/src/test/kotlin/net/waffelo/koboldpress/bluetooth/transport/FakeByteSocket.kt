package net.waffelo.koboldpress.bluetooth.transport

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicInteger

/** Scriptable in-memory socket. Reads block until [feed]/[eof]/[failRead] or [close]; connect blocks until released. */
internal class FakeByteSocket(
    private val connectBehavior: ConnectBehavior = ConnectBehavior.Succeed,
    /** Runs at the very end of a successful connect(), on the connecting thread. */
    private val onConnected: () -> Unit = {},
) : ByteSocket {
    sealed interface ConnectBehavior {
        data object Succeed : ConnectBehavior

        data class Fail(
            val error: Throwable,
        ) : ConnectBehavior

        /** Blocks until closed, then throws IOException (like a real socket). */
        data object BlockUntilClosed : ConnectBehavior
    }

    private sealed interface Item {
        class Data(
            val bytes: ByteArray,
        ) : Item

        data object Eof : Item

        class Error(
            val e: IOException,
        ) : Item
    }

    private val queue = LinkedBlockingQueue<Item>()
    val written = ByteArrayOutputStream()
    val closeCount = AtomicInteger()
    val connectStarted = CountDownLatch(1)
    val readStarted = CountDownLatch(1)
    var writeError: IOException? = null
    private val closedLatch = CountDownLatch(1)
    private val flushes = AtomicInteger()

    fun feed(vararg bytes: Int) = queue.put(Item.Data(ByteArray(bytes.size) { bytes[it].toByte() }))

    fun feed(bytes: ByteArray) = queue.put(Item.Data(bytes))

    fun eof() = queue.put(Item.Eof)

    fun failRead(e: IOException = IOException("link lost")) = queue.put(Item.Error(e))

    val flushCount: Int get() = flushes.get()

    override fun connect() {
        connectStarted.countDown()
        when (val b = connectBehavior) {
            ConnectBehavior.Succeed -> {
                onConnected()
            }

            is ConnectBehavior.Fail -> {
                throw b.error
            }

            ConnectBehavior.BlockUntilClosed -> {
                closedLatch.await()
                throw IOException("socket closed")
            }
        }
    }

    private var pending: ByteArray? = null

    /** The thread of the last blocking read, to check reads never run on the caller's thread. */
    @Volatile var readThread: Thread? = null

    override val inputStream: InputStream =
        object : InputStream() {
            override fun read(): Int = throw UnsupportedOperationException()

            override fun read(
                b: ByteArray,
                off: Int,
                len: Int,
            ): Int {
                readThread = Thread.currentThread()
                readStarted.countDown()
                val data =
                    pending ?: when (val item = queue.take()) {
                        is Item.Data -> item.bytes
                        Item.Eof -> return -1
                        is Item.Error -> throw item.e
                    }
                val n = minOf(len, data.size)
                data.copyInto(b, off, 0, n)
                pending = if (n < data.size) data.copyOfRange(n, data.size) else null
                return n
            }
        }

    override val outputStream: OutputStream =
        object : OutputStream() {
            override fun write(b: Int) = throw UnsupportedOperationException()

            override fun write(
                b: ByteArray,
                off: Int,
                len: Int,
            ) {
                writeError?.let { throw it }
                written.write(b, off, len)
            }

            override fun flush() {
                flushes.incrementAndGet()
            }
        }

    override fun close() {
        closeCount.incrementAndGet()
        closedLatch.countDown()
        queue.put(Item.Error(IOException("socket closed")))
    }
}
