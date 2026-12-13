package net.waffelo.koboldpress.protocol

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.BufferOverflow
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
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration

/**
 * The link machinery behind [PrinterClient]: owns the collector of [PrinterTransport.incoming], reassembles
 * frames and routes each one either to the single pending request or to [unsolicited].
 */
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
            val previous = readerJob
            if (previous?.isActive == true) return
            previous?.join()
            try {
                transport.connect()
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                throw PrinterConnectionException("could not connect", e)
            }
            connected.value = true
            // UNDISPATCHED: subscribed to incoming() before the first command can be written.
            readerJob = scope.launch(start = CoroutineStart.UNDISPATCHED) { readLoop(FrameReader()) }
        }
    }

    suspend fun close() {
        withContext(NonCancellable) {
            lifecycle.withLock {
                connected.value = false
                failPending(null)
                // Close first: a blocking socket read only ends when the socket is closed.
                transport.close()
                readerJob?.cancelAndJoin()
                readerJob = null
            }
        }
    }

    /** Sends [frame] and returns the response with the same command code. Does not check the error byte. */
    suspend fun request(frame: Frame): Frame =
        requests.withLock {
            val waiter = Pending(frame.command)
            pending.set(waiter)
            try {
                // Checked after registering, so a concurrent link loss either sees the waiter or is seen here.
                if (!connected.value) throw PrinterConnectionException("not connected")
                write(frame)
                withTimeoutOrNull(responseTimeout) { waiter.response.await() }
                    ?: throw PrinterTimeoutException(Command.of(frame.command), responseTimeout)
            } finally {
                pending.compareAndSet(waiter, null)
            }
        }

    private suspend fun write(frame: Frame) {
        frameLog?.onFrame(Direction.SENT, frame)
        try {
            transport.write(frame.toBytes())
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
            connected.value = false
            failPending(cause)
        }
    }

    private fun dispatch(frame: Frame) {
        frameLog?.onFrame(Direction.RECEIVED, frame)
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
    }
}
