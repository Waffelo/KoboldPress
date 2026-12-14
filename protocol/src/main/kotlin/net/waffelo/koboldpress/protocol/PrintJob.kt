package net.waffelo.koboldpress.protocol

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlin.time.Duration.Companion.seconds

/** Why a print did not finish. */
sealed interface PrintFailure {
    /** The printer was not ready; nothing was sent. */
    data class Blocked(
        val reason: BlockingReason,
    ) : PrintFailure

    /** The printer refused the job or the image. */
    data class Refused(
        val error: ErrorCode,
    ) : PrintFailure

    data class DuringPrint(
        val error: ErrorCode,
    ) : PrintFailure

    data object PaperJam : PrintFailure

    /** The image arrived but the printer stayed idle. */
    data object NotStarted : PrintFailure

    data object Timeout : PrintFailure

    data object LinkLost : PrintFailure
}

sealed interface PrintState {
    /** The app is still drawing and encoding the picture; nothing has gone to the printer. */
    data object Preparing : PrintState

    data object Checking : PrintState

    data class Sending(
        val sentBytes: Int,
        val totalBytes: Int,
    ) : PrintState

    /** [percent] is the printer's own coarse progress: 25, 50, 75, 100. */
    data class Printing(
        val percent: Int,
    ) : PrintState

    data object Done : PrintState

    /** [sheetMayBeUsed] is true once the image started to go out: never resend without asking. */
    data class Failed(
        val reason: PrintFailure,
        val sheetMayBeUsed: Boolean,
    ) : PrintState
}

private val POLL = 2.seconds
private val ACK_TIMEOUT = 30.seconds
private const val SCAN_POLLS = 30 // 60 s for the Smart Sheet
private const val START_POLLS = 15 // 30 s to leave READY
private const val PRINT_POLLS = 90 // 180 s in total
private const val COMPLETE = 100

/** The print sequence of protocol.md, ported from m4mmon/canon_zoemini2 (`zoemini/printer.py`, MIT). */
internal fun printJob(
    client: PrinterClient,
    exchange: FrameExchange,
    jpeg: ByteArray,
): Flow<PrintState> =
    flow {
        val job = PrintProgress()
        try {
            emit(PrintState.Checking)
            val blocked = preflight(client)
            emit(blocked ?: send(exchange, jpeg, job) ?: follow(client, job))
        } catch (_: PrinterTimeoutException) {
            emit(job.lost(PrintFailure.Timeout))
        } catch (_: PrinterConnectionException) {
            emit(job.lost(PrintFailure.LinkLost))
        }
    }

private class PrintProgress {
    var sending = false
    var percent = 0

    /** The printer drops the link after printing, so a loss at full progress is success. */
    fun lost(reason: PrintFailure): PrintState =
        if (percent >= COMPLETE) PrintState.Done else PrintState.Failed(reason, sending)
}

/** `null` when the printer is ready. */
private suspend fun preflight(client: PrinterClient): PrintState.Failed? {
    client.startSession()
    var status = client.status()
    var polls = 0
    while (status.flags.scanningSmartSheet && status.blockingReason() == null) {
        if (polls++ == SCAN_POLLS) return PrintState.Failed(PrintFailure.Timeout, false)
        delay(POLL)
        status = client.status()
    }
    return status.blockingReason()?.let { PrintState.Failed(PrintFailure.Blocked(it), false) }
}

/** `null` when the printer acknowledged the image. */
private suspend fun FlowCollector<PrintState>.send(
    exchange: FrameExchange,
    jpeg: ByteArray,
    job: PrintProgress,
): PrintState.Failed? {
    val reply =
        exchange.transfer(CommandFrames.printReady(jpeg.size.toUInt()), jpeg, ACK_TIMEOUT) { sent ->
            job.sending = true
            emit(PrintState.Sending(sent, jpeg.size))
        }
    return if (reply.status == 0) {
        null
    } else {
        PrintState.Failed(PrintFailure.Refused(ErrorCode.of(reply.status)), job.sending)
    }
}

/** Polls STATUS until the print ends; there is no end-of-print message. */
@Suppress("ReturnCount") // one per way a print can end
private suspend fun FlowCollector<PrintState>.follow(
    client: PrinterClient,
    job: PrintProgress,
): PrintState {
    var started = false
    repeat(PRINT_POLLS) { poll ->
        delay(POLL)
        val status = client.status()
        val queue = status.queueStatus
        when {
            queue == QueueStatus.PaperJam -> {
                return PrintState.Failed(PrintFailure.PaperJam, true)
            }

            status.error.phase == ErrorPhase.DURING_PRINT -> {
                return PrintState.Failed(PrintFailure.DuringPrint(status.error), true)
            }

            queue == QueueStatus.PrintPreparation || queue == QueueStatus.PrintPrinting -> {
                started = true
                // Progress from an earlier print stays at 100, so it only counts once this one has started.
                job.percent = status.progress.coerceIn(0, COMPLETE)
                emit(PrintState.Printing(job.percent))
            }

            queue == QueueStatus.Ready && started -> {
                return PrintState.Done
            }

            queue == QueueStatus.Ready && poll >= START_POLLS -> {
                return PrintState.Failed(PrintFailure.NotStarted, true)
            }
        }
    }
    return PrintState.Failed(PrintFailure.Timeout, true)
}
