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

private const val PREPARING_MS = 10_000L
private const val PRINTING_MS = 40_000L

/**
 * A Zoemini 2 in memory: it answers the queries, takes an image and then reports preparation and printing
 * for 50 s. The timings are estimates until a real print has been recorded.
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
        val (queue, progress) =
            when {
                elapsed == null -> {
                    0x00 to 0
                }

                elapsed < PREPARING_MS -> {
                    0x01 to 0
                }

                elapsed < PREPARING_MS + PRINTING_MS -> {
                    0x04 to 25 * (1 + ((elapsed - PREPARING_MS) * 4 / PRINTING_MS).toInt())
                }

                else -> {
                    0x00 to 100
                }
            }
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
