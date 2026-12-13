package net.waffelo.koboldpress.protocol

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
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
    transport: PrinterTransport,
    scope: CoroutineScope,
    responseTimeout: Duration = DEFAULT_RESPONSE_TIMEOUT,
    frameLog: FrameLogListener? = null,
) {
    private val exchange = FrameExchange(transport, scope, responseTimeout, frameLog)

    /** Whether the link is open. Becomes `false` on [close] and when the printer drops the link. */
    val isConnected: StateFlow<Boolean> get() = exchange.isConnected

    /** Received frames that did not answer the pending command. Not replayed; slow collectors lose the oldest. */
    val unsolicited: SharedFlow<Frame> get() = exchange.unsolicited

    /**
     * Opens the transport and starts reading. Does nothing if already connected. Can be called again after
     * [close] or a dropped link.
     *
     * @throws PrinterConnectionException if the transport cannot connect.
     */
    suspend fun connect() = exchange.connect()

    /** Closes the link, stops the reader and fails a pending command. Idempotent; safe to call when cancelled. */
    suspend fun close() = exchange.close()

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
     * @param minutes one of [CommandFrames.AUTO_OFF_CHOICES] (3, 5, 10), else [IllegalArgumentException]
     *   (nothing is sent).
     * @return the settings read back, with the new value applied.
     * @throws PrinterProtocolException if the printer reports a different value afterwards.
     */
    suspend fun setAutoOff(minutes: Int): PrinterSettings {
        val settings = PrinterSettings.decode(request(CommandFrames.writeAutoOff(minutes)))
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
        val response = exchange.request(frame)
        if (response.status != 0) {
            throw PrinterErrorException(ErrorCode.of(response.status), Command.of(frame.command), response)
        }
        return response
    }

    companion object {
        /** Per-command response timeout; the printer usually answers within 0.1–0.7 s. */
        val DEFAULT_RESPONSE_TIMEOUT: Duration = 5.seconds
    }
}
