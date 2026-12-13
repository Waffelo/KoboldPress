package net.waffelo.koboldpress.bluetooth.transport

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import net.waffelo.koboldpress.protocol.PrinterTransport
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * [PrinterTransport] over a blocking [ByteSocket]. All blocking IO runs on [io].
 *
 * Android-free so it can be unit tested; [RfcommTransport] plugs in the real Bluetooth sockets.
 *
 * Lifecycle: `connect()` once, then `write`/`incoming()`, then `close()` (idempotent, thread-safe,
 * callable from any coroutine, also while a connect or read is blocked, and from a cancelled coroutine).
 * A closed transport cannot be reused. A `connect()` that failed or was cancelled leaves the transport
 * unconnected but not closed, so `connect()` may be retried.
 *
 * Android notes: a peer drop (the printer drops the link ~20 s after a print) usually surfaces as an IO error,
 * i.e. [PrinterDisconnectedException] from `incoming()`, rather than a clean EOF. `incoming()` is expected to
 * have one long-lived collector; cancelling it closes the transport.
 */
internal class StreamTransport(
    private val openers: List<SocketOpener>,
    private val io: CoroutineDispatcher,
    private val isBluetoothEnabled: () -> Boolean = { true },
) : PrinterTransport {
    private val lock = Any()
    private var socket: ByteSocket? = null
    private var closed = false
    private var connecting = false
    private val writeMutex = Mutex()
    private val incomingClaimed = AtomicBoolean(false)

    init {
        require(openers.isNotEmpty()) { "at least one SocketOpener is required" }
    }

    /**
     * Opens the socket, trying each opener in order until one connects. Cancelling the coroutine closes the
     * socket (the only way to interrupt a blocking RFCOMM connect); the transport stays retryable unless
     * [close] was called.
     *
     * @throws BluetoothDisabledException adapter off
     * @throws BluetoothPermissionException permission missing
     * @throws PrinterUnreachableException every opener failed with an IO error
     */
    override suspend fun connect() {
        synchronized(lock) {
            check(!closed) { "Transport is closed" }
            check(socket == null && !connecting) { "Already connected or connecting" }
            connecting = true
        }
        try {
            if (!isBluetoothEnabled()) throw BluetoothDisabledException()
            // The connected socket is published to `socket` (under `lock`) inside openAndConnect, so close()
            // always sees it even if this coroutine is cancelled just as the connect completes.
            withContext(io) {
                runWithCancelAction({ pending?.close() }) { connectFirstWorking() }
            }
        } catch (e: CancellationException) {
            val published = synchronized(lock) { socket.also { socket = null } }
            published?.close()
            throw e
        } finally {
            synchronized(lock) { connecting = false }
        }
    }

    // The socket currently being connected; closed on cancellation or close() to unblock the connect.
    @Volatile private var pending: ByteSocket? = null

    private suspend fun connectFirstWorking(): ByteSocket {
        var lastError: IOException? = null
        for (opener in openers) {
            currentCoroutineContext().ensureActive()
            try {
                return openAndConnect(opener)
            } catch (e: IOException) {
                // An IOException caused by our own cancellation-close must surface as cancellation.
                currentCoroutineContext().ensureActive()
                if (isClosed()) unreachable(e)
                lastError = e
            } catch (e: SecurityException) {
                throw BluetoothPermissionException(e)
            }
        }
        unreachable(lastError)
    }

    private fun unreachable(cause: IOException?): Nothing = throw PrinterUnreachableException(cause)

    /** Opens and connects one socket. On any failure the socket is closed before the exception propagates. */
    private suspend fun openAndConnect(opener: SocketOpener): ByteSocket {
        val candidate = opener.open()
        pending = candidate
        var connected = false
        try {
            // A cancellation or close() that raced ahead of `pending` being set is caught here.
            currentCoroutineContext().ensureActive()
            if (isClosed()) throw IOException("Closed while connecting")
            candidate.connect()
            synchronized(lock) {
                if (closed) throw IOException("Closed while connecting")
                socket = candidate
            }
            connected = true
            return candidate
        } finally {
            pending = null
            if (!connected) candidate.close()
        }
    }

    /** Writes and flushes [bytes] as one unit (concurrent writes do not interleave). */
    override suspend fun write(bytes: ByteArray) {
        val s = connectedSocket()
        writeMutex.withLock {
            withContext(io) {
                try {
                    s.outputStream.write(bytes)
                    s.outputStream.flush()
                } catch (e: IOException) {
                    throw PrinterDisconnectedException(e)
                }
            }
        }
    }

    /**
     * Cold flow of received chunks (at most [READ_BUFFER_SIZE] bytes each, in arrival order), read by a single
     * loop on [io]. It completes normally on EOF or after [close], and fails with [PrinterDisconnectedException]
     * on an IO error.
     *
     * Single collector: the link is a stream, so only the first `collect` is allowed; later ones throw
     * [IllegalStateException] (a collect that fails because the transport is not connected does not use up the
     * claim). Cancelling the collector closes the transport, because a blocking read cannot otherwise be
     * interrupted and would swallow the next bytes; expect one long-lived collector.
     */
    override fun incoming(): Flow<ByteArray> =
        flow {
            val s = connectedSocket()
            check(incomingClaimed.compareAndSet(false, true)) { "incoming() supports a single collection" }
            runWithCancelAction(::closeNow) {
                // PrinterClient starts its reader UNDISPATCHED on the main thread. flowOn(io) and withContext(io)
                // both skip the switch when the context already uses io; yield() always redispatches.
                yield()
                val buffer = ByteArray(READ_BUFFER_SIZE)
                while (currentCoroutineContext().isActive) {
                    val n = readChunk(s, buffer)
                    if (n < 0) break
                    if (n > 0) emit(buffer.copyOf(n))
                }
            }
        }.flowOn(io)

    /** Returns bytes read, or -1 on EOF or after a local [close]; maps other IO errors. */
    private fun readChunk(
        s: ByteSocket,
        buffer: ByteArray,
    ): Int =
        try {
            s.inputStream.read(buffer)
        } catch (e: IOException) {
            if (isClosed()) -1 else throw PrinterDisconnectedException(e)
        }

    override suspend fun close() {
        // NonCancellable: `finally { close() }` in a cancelled coroutine must still release the socket.
        withContext(NonCancellable + io) { closeNow() }
    }

    private fun isClosed(): Boolean = synchronized(lock) { closed }

    private fun closeNow() {
        val toClose =
            synchronized(lock) {
                closed = true
                socket.also { socket = null }
            }
        toClose?.close()
        pending?.close()
    }

    private fun connectedSocket(): ByteSocket =
        synchronized(lock) {
            check(!closed) { "Transport is closed" }
            checkNotNull(socket) { "Not connected" }
        }

    companion object {
        const val READ_BUFFER_SIZE = 1024
    }
}

/**
 * Runs [block]; if the coroutine is cancelled meanwhile, runs [action] immediately (on the cancelling
 * thread, even while [block] sits in a blocking call). Public coroutine API only.
 */
private suspend fun <T> runWithCancelAction(
    action: () -> Unit,
    block: suspend () -> T,
): T =
    coroutineScope {
        val finished = AtomicBoolean(false)
        val watcher =
            launch(Dispatchers.Unconfined) {
                try {
                    awaitCancellation()
                } finally {
                    if (!finished.get()) action()
                }
            }
        try {
            block()
        } finally {
            finished.set(true)
            watcher.cancel()
        }
    }
