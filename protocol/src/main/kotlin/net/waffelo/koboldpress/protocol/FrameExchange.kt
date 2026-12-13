package net.waffelo.koboldpress.protocol

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * The link machinery behind [PrinterClient]: owns the collector of [PrinterTransport.incoming], reassembles
 * frames and routes each one either to the single pending request or to [unsolicited].
 */
@Suppress("TooManyFunctions")
internal class FrameExchange(
    private val transport: PrinterTransport,
    private val scope: CoroutineScope,
    private val responseTimeout: Duration,
    private val frameLog: FrameLogListener?,
) {
    private class Pending(
        val command: Int,
    ) {
        val response = CompletableDeferred<Frame>()
    }

    private val lifecycle = Mutex()
    private val requests = Mutex()
    private val pending = AtomicReference<Pending?>(null)
    private var readerJob: Job? = null

    @Volatile
    private var closed = false
    private val transportClosed = AtomicBoolean(false)

    private val connected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = connected.asStateFlow()

    private val unsolicitedFrames =
        MutableSharedFlow<Frame>(
            extraBufferCapacity = UNSOLICITED_BUFFER,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    val unsolicited: SharedFlow<Frame> = unsolicitedFrames.asSharedFlow()

    suspend fun connect() {
        lifecycle.withLock {
            if (closed) throw PrinterConnectionException("client is closed; create a new one")
            if (readerJob != null) return
            openTransport()
            connected.value = true
            // UNDISPATCHED: subscribed to incoming() before the first command can be written.
            val reader = scope.launch(start = CoroutineStart.UNDISPATCHED) { readLoop(FrameReader()) }
            readerJob = reader
            if (reader.isCancelled && !closed) {
                // The scope was already cancelled: readLoop never ran, so nothing else would release the link.
                closeForGood()
                throw PrinterConnectionException("scope cancelled")
            }
        }
    }

    private suspend fun openTransport() {
        try {
            transport.connect()
        } catch (e: CancellationException) {
            closeForGood()
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            closeForGood()
            throw PrinterConnectionException("could not connect", e)
        }
    }

    suspend fun close() {
        withContext(NonCancellable) {
            lifecycle.withLock { closeForGood() }
        }
    }

    /** Marks the client closed, fails a pending request, closes the transport once and stops the reader. */
    private suspend fun closeForGood() =
        withContext(NonCancellable) {
            closed = true
            connected.value = false
            failPending(null)
            // Close first: a blocking socket read only ends when the socket is closed.
            closeTransport()
            readerJob?.cancelAndJoin()
        }

    private suspend fun closeTransport() {
        if (!transportClosed.compareAndSet(false, true)) return
        try {
            transport.close()
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
        ) {
            // Nothing useful to do: the link is going away anyway.
        }
    }

    /** Sends [frame] and returns the response with the same command code. Does not check the error byte. */
    suspend fun request(frame: Frame): Frame = requests.withLock { exchange(frame) }

    /**
     * PRINT_READY, the image in chunks, then the printer's acknowledgement, all under the request lock so that
     * nothing else is written in between. Returns the PRINT_READY reply if it refuses, else the acknowledgement.
     */
    suspend fun transfer(
        ready: Frame,
        data: ByteArray,
        ackTimeout: Duration,
        onSent: suspend (sent: Int) -> Unit,
    ): Frame =
        requests.withLock {
            val reply = exchange(ready)
            if (reply.status != 0) return@withLock reply
            // The waiter is registered before the first chunk: the acknowledgement is unsolicited.
            awaitReply(Command.PrintReceiveDataAck.code, ackTimeout) { sendImage(data, onSent) }
        }

    /** A blocking write only ends when the link closes, so a watchdog closes it if the printer stops reading. */
    private suspend fun sendImage(
        data: ByteArray,
        onSent: suspend (sent: Int) -> Unit,
    ) = coroutineScope {
        val watchdog =
            launch {
                delay(TRANSFER_TIMEOUT)
                close()
            }
        var sent = 0
        // Reported before the first write: from here on the printer may have the start of the image.
        onSent(sent)
        while (sent < data.size) {
            val end = minOf(sent + CHUNK, data.size)
            writeBytes(data.copyOfRange(sent, end))
            sent = end
            onSent(sent)
        }
        watchdog.cancel()
    }

    private suspend fun exchange(frame: Frame): Frame =
        awaitReply(frame.command, responseTimeout) {
            log(Direction.SENT, frame)
            writeBytes(frame.toBytes())
        }

    private suspend fun awaitReply(
        command: Int,
        timeout: Duration,
        send: suspend () -> Unit,
    ): Frame {
        val waiter = Pending(command)
        pending.set(waiter)
        try {
            // Checked after registering, so a concurrent link loss either sees the waiter or is seen here.
            if (!connected.value) throw PrinterConnectionException("not connected")
            send()
            return withTimeoutOrNull(timeout) { waiter.response.await() } ?: onTimeout(waiter, timeout)
        } catch (e: CancellationException) {
            // Like a timeout: a late reply must not answer the next request. close() is non-cancellable.
            close()
            throw e
        } finally {
            pending.compareAndSet(waiter, null)
        }
    }

    /** A timeout is fatal: a late reply must not answer the next request, so the link is closed. */
    private suspend fun onTimeout(
        waiter: Pending,
        timeout: Duration,
    ): Frame {
        // The reply may have landed just as the timer fired: use it rather than losing it.
        if (waiter.response.isCompleted) return waiter.response.await()
        close()
        throw PrinterTimeoutException(Command.of(waiter.command), timeout)
    }

    private fun log(
        direction: Direction,
        frame: Frame,
    ) {
        try {
            frameLog?.onFrame(direction, frame)
        } catch (
            @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
        ) {
            // A broken log must never end the reader or fail a request.
        }
    }

    private suspend fun writeBytes(bytes: ByteArray) {
        try {
            transport.write(bytes)
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            throw PrinterConnectionException("write failed", e)
        }
    }

    private suspend fun readLoop(reader: FrameReader) {
        var cause: Throwable? = null
        try {
            transport.incoming().collect { chunk -> reader.feed(chunk).forEach(::dispatch) }
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            cause = e
        } finally {
            closed = true
            connected.value = false
            failPending(cause)
            withContext(NonCancellable) { closeTransport() }
        }
    }

    private fun dispatch(frame: Frame) {
        log(Direction.RECEIVED, frame)
        val waiter = pending.get()
        val answered =
            waiter != null &&
                waiter.command == frame.command &&
                pending.compareAndSet(waiter, null) &&
                waiter.response.complete(frame)
        if (!answered) unsolicitedFrames.tryEmit(frame)
    }

    private fun failPending(cause: Throwable?) {
        pending.getAndSet(null)?.response?.completeExceptionally(PrinterConnectionException("link closed", cause))
    }

    private companion object {
        const val UNSOLICITED_BUFFER = 64

        /** The printer announces an MTU of 0xFFFF (no limit); m4mmon caps chunks at this size. */
        const val CHUNK = 4096

        /** About 100 KB/s, so ten seconds for a normal image. */
        val TRANSFER_TIMEOUT = 2.minutes
    }
}
