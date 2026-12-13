package net.waffelo.koboldpress.protocol

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class PrintJobTest {
    private val jpeg = ByteArray(10_000) { (it % 40).toByte() }

    private fun status(
        queue: Int = 0x00,
        progress: Int = 0,
        error: Int = 0,
        flags: Int = 0,
    ) = ScriptedTransport.response(
        Command.Status,
        byteArrayOf(0, 100, error.toByte(), queue.toByte(), 0, flags.toByte(), progress.toByte()),
    )

    /** A printer that answers STATUS with [statuses] in turn (the last one repeats) and acknowledges the image. */
    private fun TestScope.printer(vararg statuses: Frame): ScriptedTransport =
        ScriptedTransport.zoemini(backgroundScope).apply {
            var next = 0
            on(Command.Status) { listOf(Reply(statuses[minOf(next++, statuses.lastIndex)].toBytes())) }
            respond(Command.PrintReady, ScriptedTransport.response(Command.PrintReady))
            onRaw = { total ->
                if (total == jpeg.size) push(ScriptedTransport.response(Command.PrintReceiveDataAck).toBytes())
            }
        }

    private suspend fun TestScope.client(transport: ScriptedTransport) =
        PrinterClient(transport, backgroundScope).also { it.connect() }

    private suspend fun TestScope.print(transport: ScriptedTransport) = client(transport).print(jpeg).toList()

    private fun ScriptedTransport.commands() = writes.map { Command.of(it.command) }

    @Test
    fun `sends the image and follows the print to the end`() =
        runTest {
            val transport = printer(status(), status(0x04, 25), status(0x04, 100), status(0x00, 100))
            val states = print(transport)

            assertEquals(
                listOf(Command.StartSession, Command.Status, Command.PrintReady, Command.Status),
                transport.commands().take(4),
            )
            assertContentEquals(jpeg, transport.raw.toByteArray())
            assertEquals(PrintState.Checking, states.first())
            assertEquals(PrintState.Sending(10_000, 10_000), states.last { it is PrintState.Sending })
            assertEquals(listOf(25, 100), states.filterIsInstance<PrintState.Printing>().map { it.percent })
            assertEquals(PrintState.Done, states.last())
        }

    @Test
    fun `a blocked printer gets no PRINT_READY`() =
        runTest {
            val transport = printer(status(flags = 0x02))
            val failed = print(transport).last()

            assertEquals(PrintState.Failed(PrintFailure.Blocked(BlockingReason.OutOfPaper), false), failed)
            assertEquals(false, Command.PrintReady in transport.commands())
        }

    @Test
    fun `waits while the Smart Sheet is read, but not forever`() =
        runTest {
            val ok = printer(status(flags = 0x08), status(), status(0x04, 100), status(0x00, 100))
            assertEquals(PrintState.Done, print(ok).last())

            val stuck = printer(status(flags = 0x08))
            assertEquals(PrintState.Failed(PrintFailure.Timeout, false), print(stuck).last())
        }

    @Test
    fun `a refused job sends no image`() =
        runTest {
            val transport = printer(status())
            transport.respond(Command.PrintReady, ScriptedTransport.response(Command.PrintReady, error = 0x16))

            assertEquals(PrintState.Failed(PrintFailure.Refused(ErrorCode.PaperEmpty), false), print(transport).last())
            assertEquals(0, transport.raw.size())
        }

    @Test
    fun `no acknowledgement is a timeout that may have used a sheet`() =
        runTest {
            val transport = printer(status())
            transport.onRaw = null

            assertEquals(PrintState.Failed(PrintFailure.Timeout, true), print(transport).last())
        }

    @Test
    fun `a transfer that stalls ends instead of hanging`() =
        runTest {
            val transport = printer(status())
            transport.rawWritesHang = true

            assertEquals(PrintState.Failed(PrintFailure.LinkLost, true), print(transport).last())
        }

    @Test
    fun `link loss after full progress counts as done`() =
        runTest {
            val transport = printer(status(), status(0x04, 100))
            backgroundScope.launch {
                delay(3.seconds)
                transport.dropLink()
            }
            assertEquals(PrintState.Done, print(transport).last())
        }

    @Test
    fun `link loss earlier is a failure`() =
        runTest {
            val transport = printer(status(), status(0x04, 50))
            backgroundScope.launch {
                delay(3.seconds)
                transport.dropLink()
            }
            assertEquals(PrintState.Failed(PrintFailure.LinkLost, true), print(transport).last())
        }

    @Test
    fun `an error or a jam during the print fails it`() =
        runTest {
            val error = printer(status(), status(0x04, 25, error = 0x23))
            assertEquals(
                PrintState.Failed(PrintFailure.DuringPrint(ErrorCode.PrintPaperEmpty), true),
                print(error).last(),
            )
            val jam = printer(status(), status(0x10))
            assertEquals(PrintState.Failed(PrintFailure.PaperJam, true), print(jam).last())
        }

    @Test
    fun `a stale 100 percent does not finish a print that never started`() =
        runTest {
            val transport = printer(status(progress = 100))
            assertEquals(PrintState.Failed(PrintFailure.NotStarted, true), print(transport).last())
        }

    @Test
    fun `a status query never interleaves with the image`() =
        runTest {
            val transport = printer(status(), status(0x04, 100), status(0x00, 100))
            val client = client(transport)
            var writesAtAck = -1
            transport.onRaw = { total ->
                if (total == jpeg.size) {
                    backgroundScope.launch {
                        delay(500.milliseconds)
                        writesAtAck = transport.writes.size
                        transport.push(ScriptedTransport.response(Command.PrintReceiveDataAck).toBytes())
                    }
                }
            }
            val job = async { client.print(jpeg).toList() }
            delay(400.milliseconds)
            val query = async { client.status() }
            job.await()
            query.await()

            // START_SESSION, STATUS, PRINT_READY and nothing else until the image was acknowledged.
            assertEquals(3, writesAtAck)
        }
}
