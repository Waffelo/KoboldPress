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
import kotlin.time.Duration.Companion.seconds

/**
 * Receives every frame sent or received by a [PrinterClient], e.g. for the protocol log (spec §10.5).
 * Called on the client's coroutines: keep it fast and non-blocking, and do not throw.
 */
fun interface FrameLogListener {
    fun onFrame(
        direction: Direction,
        frame: Frame,
    )
}

/** The four queries the status screen needs, taken in one go by [PrinterClient.snapshot]. */
data class PrinterSnapshot(
    val session: SessionInfo,
    val status: PrinterStatus,
    val info: DeviceInfo,
    val settings: PrinterSettings,
)

/**
 * Speaks the Zoemini 2 / Ivy 2 protocol over a [PrinterTransport], strictly request / response.
 *
 * - [connect] opens the transport and starts collecting [PrinterTransport.incoming] in [scope]; [close] (or the
 *   link dropping) stops that collector. The owner of [scope] (e.g. a repository or service scope) bounds the
 *   client's lifetime: cancelling it also stops the collector.
 * - Commands are serialised by a mutex. Each waits for the response frame with the same command code, for at
 *   most [responseTimeout] ([PrinterTimeoutException]). Frames that answer nothing pending (e.g. the printer's
 *   PRINT_RECEIVE_DATA_ACK, or a reply that came too late) go to [unsolicited].
 * - A response with a non-zero error byte throws [PrinterErrorException]; a lost or closed link fails the
 *   pending command at once with [PrinterConnectionException].
 *
 * Firmware-update commands cannot be sent: they cannot be built (see [Frame]). Print commands are not exposed
 * yet. Logic ported from m4mmon/canon_zoemini2 (`zoemini/printer.py`, MIT).
 */
class PrinterClient(
    private val transport: PrinterTransport,
    private val scope: CoroutineScope,
    private val responseTimeout: Duration = DEFAULT_RESPONSE_TIMEOUT,
    private val frameLog: FrameLogListener? = null,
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

    /** Whether the link is open. Becomes `false` on [close] and when the printer drops the link. */
    val isConnected: StateFlow<Boolean> = connected.asStateFlow()

    private val unsolicitedFrames =
        MutableSharedFlow<Frame>(
            extraBufferCapacity = UNSOLICITED_BUFFER,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

    /** Received frames that did not answer the pending command. Not replayed; slow collectors lose the oldest. */
    val unsolicited: SharedFlow<Frame> = unsolicitedFrames.asSharedFlow()

    /**
     * Opens the transport and starts reading. Does nothing if already connected.
     *
     * @throws PrinterConnectionException if the transport cannot connect.
     */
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

    /** Closes the link, stops the reader and fails a pending command. Idempotent; safe to call when cancelled. */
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

    /** START_SESSION: battery and MTU. Send it first after [connect]. */
    suspend fun startSession(): SessionInfo = SessionInfo.decode(request(CommandFrames.startSession()))

    /** STATUS: battery, queue state, flags and print progress. */
    suspend fun status(): PrinterStatus = PrinterStatus.decode(request(CommandFrames.status()))

    /** GET_INFO: Bluetooth address, serial number, model, product code. */
    suspend fun deviceInfo(): DeviceInfo = DeviceInfo.decode(request(CommandFrames.getInfo()))

    /** SETTING read: auto-off delay, firmware, photo counter. */
    suspend fun settings(): PrinterSettings = PrinterSettings.decode(request(CommandFrames.readSettings()))

    /**
     * Sets the auto power-off delay, which the printer keeps across power cycles.
     *
     * @param minutes one of [CommandFrames.AUTO_OFF_CHOICES] (3, 5, 10), else [IllegalArgumentException].
     * @return the settings read back, with the new value applied.
     * @throws PrinterProtocolException if the printer reports a different value afterwards.
     */
    suspend fun setAutoOff(minutes: Int): PrinterSettings {
        val frame = CommandFrames.writeAutoOff(minutes)
        val settings = PrinterSettings.decode(request(frame))
        if (settings.autoOffMinutes != minutes) {
            throw PrinterProtocolException("auto-off not applied: printer reports ${settings.autoOffMinutes} min")
        }
        return settings
    }

    /** START_SESSION, STATUS, GET_INFO and SETTING, in that order. */
    suspend fun snapshot(): PrinterSnapshot {
        val session = startSession()
        val status = status()
        val info = deviceInfo()
        return PrinterSnapshot(session, status, info, settings())
    }

    private suspend fun request(frame: Frame): Frame {
        val command = Command.of(frame.command)
        val response =
            requests.withLock {
                val waiter = Pending(frame.command)
                pending.set(waiter)
                try {
                    // Checked after registering, so a concurrent link loss either sees the waiter or is seen here.
                    if (!connected.value) throw PrinterConnectionException("not connected")
                    write(frame)
                    withTimeoutOrNull(responseTimeout) { waiter.response.await() }
                        ?: throw PrinterTimeoutException(command, responseTimeout)
                } finally {
                    pending.compareAndSet(waiter, null)
                }
            }
        if (response.status != 0) throw PrinterErrorException(ErrorCode.of(response.status), command, response)
        return response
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

    companion object {
        /** Per-command response timeout; the printer usually answers within 0.1–0.7 s. */
        val DEFAULT_RESPONSE_TIMEOUT: Duration = 5.seconds

        private const val UNSOLICITED_BUFFER = 64
    }
}
