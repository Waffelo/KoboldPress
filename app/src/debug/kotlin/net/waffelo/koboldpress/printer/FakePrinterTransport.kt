// The literals are the protocol's frame layout.
@file:Suppress("MagicNumber")

package net.waffelo.koboldpress.printer

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import net.waffelo.koboldpress.protocol.Command
import net.waffelo.koboldpress.protocol.Frame
import net.waffelo.koboldpress.protocol.FrameKind
import net.waffelo.koboldpress.protocol.PrinterTransport

private class Stage(
    val untilMs: Long,
    val queue: Int,
    val progress: Int,
)

/** From the first real print (docs/protocol.md), times counted from the image acknowledgement. */
private val STAGES =
    listOf(
        Stage(8_000, 0x01, 25),
        Stage(20_000, 0x04, 25),
        Stage(32_000, 0x04, 50),
        Stage(41_000, 0x04, 75),
        Stage(53_000, 0x04, 100),
        Stage(55_000, 0x01, 100),
    )

/**
 * A Zoemini 2 in memory: it answers the queries, takes an image and then reports preparation and printing
 * with the timings of a real print.
 */
class FakePrinterTransport(
    private val clock: () -> Long = System::currentTimeMillis,
) : PrinterTransport {
    private val replies = Channel<ByteArray>(Channel.UNLIMITED)
    private var expected = 0
    private var received = 0
    private var printStart: Long? = null

    override suspend fun connect() = Unit

    override suspend fun write(bytes: ByteArray) {
        if (received < expected) {
            received += bytes.size
            if (received >= expected) {
                printStart = clock()
                reply(Command.PrintReceiveDataAck)
            }
            return
        }
        val frame = Frame.parse(bytes)
        when (Command.of(frame.command)) {
            Command.StartSession -> {
                reply(Command.StartSession, 1, 0, 90, 0xFF, 0xFF)
            }

            Command.Status -> {
                status()
            }

            Command.GetInfo -> {
                reply(Command.GetInfo, *info())
            }

            Command.Setting -> {
                reply(Command.Setting, 5, 1, 4, 13, 0, 24, 0, 6)
            }

            Command.PrintReady -> {
                expected = frame.payloadUInt(0).toInt()
                received = 0
                reply(Command.PrintReady)
            }

            else -> {
                Unit
            }
        }
    }

    override fun incoming(): Flow<ByteArray> = replies.receiveAsFlow()

    override suspend fun close() {
        replies.close()
    }

    /** STATUS: battery 90 %, then queue state and progress by the time since the image arrived. */
    private fun status() {
        val elapsed = printStart?.let { clock() - it }
        val stage = elapsed?.let { time -> STAGES.firstOrNull { time < it.untilMs } }
        val queue = stage?.queue ?: 0x00
        val progress = stage?.progress ?: if (elapsed == null) 0 else 100
        reply(Command.Status, 0, 90, 0, queue, 0, 0, progress)
    }

    private fun info(): IntArray {
        val serial = "FAKE0001"
        val model = "PV223"
        return intArrayOf(0, 0, 0, 0, 0, 0, serial.length) + serial.map { it.code } +
            model.length + model.map { it.code }
    }

    private fun reply(
        command: Command,
        vararg payload: Int,
    ) {
        val bytes = ByteArray(payload.size) { payload[it].toByte() }
        replies.trySend(Frame(FrameKind.RESPONSE, 0x0001, 0x21, command.code, 0, bytes).toBytes())
    }
}
