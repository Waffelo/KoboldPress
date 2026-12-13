package net.waffelo.koboldpress.protocol

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class) // virtual-time scheduler control
class PrinterClientTest {
    private class Harness(
        val transport: ScriptedTransport,
        val client: PrinterClient,
        val log: MutableList<Pair<Direction, Frame>>,
    )

    private suspend fun TestScope.connected(
        transport: ScriptedTransport = ScriptedTransport.zoemini(backgroundScope),
    ): Harness {
        val log = mutableListOf<Pair<Direction, Frame>>()
        val client = PrinterClient(transport, backgroundScope, frameLog = { d, f -> log += d to f })
        client.connect()
        return Harness(transport, client, log)
    }

    @Test
    fun startSessionSendsGoldenFrameAndDecodes() =
        runTest {
            val h = connected()
            val session = h.client.startSession()
            assertEquals(65535, session.mtu)
            assertEquals(100, session.power.batteryPercent)
            assertContentEquals(
                Golden.commands.getValue("startSession"),
                h.transport.writes
                    .single()
                    .toBytes(),
            )
        }

    @Test
    fun statusInfoAndSettingsDecode() =
        runTest {
            val h = connected()
            val status = h.client.status()
            assertEquals(QueueStatus.Ready, status.queueStatus)
            assertTrue(status.isReadyToPrint)
            assertEquals("PV223", h.client.deviceInfo().model)
            assertEquals("1.4.13", h.client.settings().firmware)
            assertEquals(listOf(0x0101, 0x0102, 0x0103), h.transport.writes.map { it.command })
        }

    @Test
    fun setAutoOffWritesAndReturnsAppliedSettings() =
        runTest {
            val h = connected()
            assertEquals(10, h.client.setAutoOff(10).autoOffMinutes)
            assertContentEquals(
                Golden.commands.getValue("writeAutoOff10"),
                h.transport.writes
                    .single()
                    .toBytes(),
            )
        }

    @Test
    fun setAutoOffRejectsUnsupportedValueWithoutWriting() =
        runTest {
            val h = connected()
            assertFailsWith<IllegalArgumentException> { h.client.setAutoOff(7) }
            assertTrue(h.transport.writes.isEmpty())
        }

    @Test
    fun setAutoOffNotAppliedIsAProtocolError() =
        runTest {
            val transport = ScriptedTransport.zoemini(backgroundScope)
            transport.respond(Command.Setting, ScriptedTransport.golden("settings", "typical")) // keeps 3 min
            val h = connected(transport)
            val error = assertFailsWith<PrinterProtocolException> { h.client.setAutoOff(5) }
            assertTrue(error.message.orEmpty().contains("3"), error.message)
        }

    @Test
    fun snapshotRunsTheFourQueriesInOrder() =
        runTest {
            val h = connected()
            val snapshot = h.client.snapshot()
            assertEquals(65535, snapshot.session.mtu)
            assertEquals(QueueStatus.Ready, snapshot.status.queueStatus)
            assertEquals(BodyColour.NavyAndWhite, snapshot.info.bodyColour)
            assertEquals(3, snapshot.settings.autoOffMinutes)
            assertEquals(listOf(0x0000, 0x0101, 0x0102, 0x0103), h.transport.writes.map { it.command })
        }

    @Test
    fun reassemblesSplitResponsesWithGarbage() =
        runTest {
            val transport = ScriptedTransport.zoemini(backgroundScope)
            val bytes = ScriptedTransport.golden("status", "printing50").toBytes()
            transport.on(Command.Status) {
                listOf(
                    Reply(byteArrayOf(0x00, 0x43)),
                    Reply(bytes.copyOfRange(0, 1)),
                    Reply(byteArrayOf(0x43) + bytes.copyOfRange(1, 5)),
                    Reply(bytes.copyOfRange(5, bytes.size) + byteArrayOf(0x7F)),
                )
            }
            val h = connected(transport)
            val status = h.client.status()
            assertEquals(50, status.progress)
            assertEquals(QueueStatus.PrintPrinting, status.queueStatus)
        }

    @Test
    fun timeoutClosesTheLink() =
        runTest {
            val transport = ScriptedTransport.zoemini(backgroundScope)
            transport.on(Command.Status) { emptyList() }
            val h = connected(transport)
            val start = testScheduler.currentTime
            val error = assertFailsWith<PrinterTimeoutException> { h.client.status() }
            assertEquals(Command.Status, error.command)
            assertEquals(5_000, testScheduler.currentTime - start)
            assertFalse(h.client.isConnected.value, "a timeout is fatal for the connection")
            assertEquals(1, h.transport.closeCount)
            assertEquals(0, h.transport.activeCollectors)
        }

    @Test
    fun customTimeoutIsUsed() =
        runTest {
            val transport = ScriptedTransport.zoemini(backgroundScope)
            transport.on(Command.Status) { emptyList() }
            val client = PrinterClient(transport, backgroundScope, responseTimeout = 2.seconds)
            client.connect()
            val start = testScheduler.currentTime
            assertFailsWith<PrinterTimeoutException> { client.status() }
            assertEquals(2_000, testScheduler.currentTime - start)
        }

    @Test
    fun afterATimeoutTheNextRequestFailsFastAndNeverGetsTheStaleReply() =
        runTest {
            val transport = ScriptedTransport.zoemini(backgroundScope)
            transport.respond(Command.Status, ScriptedTransport.golden("status", "printing75"), after = 6.seconds)
            val h = connected(transport)
            assertFailsWith<PrinterTimeoutException> { h.client.status() }
            val start = testScheduler.currentTime
            assertFailsWith<PrinterConnectionException> { h.client.status() }
            assertEquals(start, testScheduler.currentTime, "fails at once, no second timeout")
            assertEquals(1, h.transport.writes.size, "nothing written on the closed link")
        }

    @Test
    fun replyRacingTheTimeoutNeverHangs() =
        runTest {
            val transport = ScriptedTransport.zoemini(backgroundScope)
            transport.respond(Command.Status, ScriptedTransport.golden("status", "printing50"), after = 5.seconds)
            val h = connected(transport)
            val result = runCatching { h.client.status() }
            val ok = result.getOrNull()?.progress == 50
            val timedOut = result.exceptionOrNull() is PrinterTimeoutException
            assertTrue(ok || timedOut, "unexpected $result")
        }

    @Test
    fun mismatchedFramesArePassedToUnsolicited() =
        runTest {
            val transport = ScriptedTransport.zoemini(backgroundScope)
            val ack = ScriptedTransport.golden("status", "printReceiveDataAck")
            val status = ScriptedTransport.golden("status", "printing50")
            transport.on(Command.Status) { listOf(Reply(ack.toBytes()), Reply(status.toBytes())) }
            val h = connected(transport)
            val unsolicited =
                backgroundScope.async(
                    start = CoroutineStart.UNDISPATCHED,
                ) { h.client.unsolicited.first() }
            assertEquals(50, h.client.status().progress)
            assertEquals(ack, unsolicited.await())
        }

    @Test
    fun settingWriteWithNonZeroErrorByteThrowsTypedError() =
        runTest {
            val transport = ScriptedTransport.zoemini(backgroundScope)
            val refused = ScriptedTransport.response(Command.Setting, error = 0x11)
            transport.respond(Command.Setting, refused)
            val h = connected(transport)
            val error = assertFailsWith<PrinterErrorException> { h.client.setAutoOff(5) }
            assertEquals(ErrorCode.Busy, error.errorCode)
            assertEquals(Command.Setting, error.command)
            assertEquals(refused, error.response)
        }

    @Test
    fun queriesDecodeEvenWithANonZeroErrorByte() =
        runTest {
            val transport = ScriptedTransport.zoemini(backgroundScope)
            val busyStatus = ScriptedTransport.golden("status", "printing50").toBytes().also { it[7] = 0x11 }
            transport.respond(Command.Status, Frame.parse(busyStatus))
            val info = ScriptedTransport.golden("deviceInfo", "navyWhite").toBytes().also { it[7] = 0x99.toByte() }
            transport.respond(Command.GetInfo, Frame.parse(info))
            val session = ScriptedTransport.golden("session", "typical").toBytes().also { it[7] = 0x14 }
            transport.respond(Command.StartSession, Frame.parse(session))
            val settings = ScriptedTransport.golden("settings", "typical").toBytes().also { it[7] = 0x11 }
            transport.respond(Command.Setting, Frame.parse(settings))
            val h = connected(transport)
            val status = h.client.status()
            assertEquals(50, status.progress)
            assertEquals(ErrorCode.Busy, status.headerError)
            assertEquals(ErrorCode.Unknown(0x99), h.client.deviceInfo().headerError)
            assertEquals(ErrorCode.BatteryTooLow, h.client.startSession().headerError)
            assertEquals(ErrorCode.Busy, h.client.settings().headerError)
        }

    @Test
    fun concurrentRequestsAreSerialised() =
        runTest {
            val transport = ScriptedTransport.zoemini(backgroundScope)
            val writeTimes = mutableListOf<Long>()
            val status = ScriptedTransport.golden("status", "typicalReadyMains")
            transport.on(Command.Status) {
                writeTimes += testScheduler.currentTime
                listOf(Reply(status.toBytes(), after = 1.seconds))
            }
            val h = connected(transport)
            val a = async { h.client.status() }
            val b = async { h.client.status() }
            a.await()
            b.await()
            assertEquals(listOf(0L, 1_000L), writeTimes.map { it - writeTimes.first() })
        }

    @Test
    fun linkDropFailsPendingRequestImmediately() =
        runTest {
            val transport = ScriptedTransport.zoemini(backgroundScope)
            transport.on(Command.Status) { emptyList() }
            val h = connected(transport)
            val pending = async { runCatching { h.client.status() } }
            testScheduler.advanceTimeBy(500)
            transport.dropLink(IOException("socket closed"))
            val error = pending.await().exceptionOrNull()
            assertIs<PrinterConnectionException>(error)
            assertEquals(500, testScheduler.currentTime)
            assertFalse(h.client.isConnected.value)
        }

    @Test
    fun requestWhenNotConnectedFailsWithoutWriting() =
        runTest {
            val transport = ScriptedTransport.zoemini(backgroundScope)
            val client = PrinterClient(transport, backgroundScope)
            assertFailsWith<PrinterConnectionException> { client.status() }
            assertTrue(transport.writes.isEmpty())
        }

    @Test
    fun writeFailureIsAConnectionError() =
        runTest {
            val h = connected()
            h.transport.writeFailure = IOException("broken pipe")
            val error = assertFailsWith<PrinterConnectionException> { h.client.status() }
            assertIs<IOException>(error.cause)
        }

    @Test
    fun connectFailureIsAConnectionErrorAndClosesTheClient() =
        runTest {
            val transport = ScriptedTransport.zoemini(backgroundScope)
            transport.connectFailure = IOException("host down")
            val client = PrinterClient(transport, backgroundScope)
            val error = assertFailsWith<PrinterConnectionException> { client.connect() }
            assertIs<IOException>(error.cause)
            assertFalse(client.isConnected.value)
            assertEquals(0, transport.activeCollectors)
            assertEquals(1, transport.closeCount, "a half-open transport is released")
            assertFailsWith<PrinterConnectionException> { client.connect() }
        }

    @Test
    fun closeStopsCollectingAndClosesTransport() =
        runTest {
            val h = connected()
            assertTrue(h.client.isConnected.value)
            assertEquals(1, h.transport.activeCollectors)
            h.client.close()
            assertEquals(0, h.transport.activeCollectors)
            assertEquals(1, h.transport.closeCount)
            assertFalse(h.client.isConnected.value)
            assertFailsWith<PrinterConnectionException> { h.client.status() }
            h.client.close() // idempotent
            assertEquals(1, h.transport.closeCount, "transport closed once")
        }

    @Test
    fun closeFailsPendingRequest() =
        runTest {
            val transport = ScriptedTransport.zoemini(backgroundScope)
            transport.on(Command.Status) { emptyList() }
            val h = connected(transport)
            val pending = async { runCatching { h.client.status() } }
            testScheduler.advanceTimeBy(100)
            h.client.close()
            assertIs<PrinterConnectionException>(pending.await().exceptionOrNull())
        }

    @Test
    fun linkDropClosesTheTransportAndTheClientIsSingleUse() =
        runTest {
            val h = connected()
            h.transport.dropLink(IOException("connection reset"))
            testScheduler.runCurrent()
            assertFalse(h.client.isConnected.value)
            assertEquals(0, h.transport.activeCollectors)
            assertEquals(1, h.transport.closeCount, "client closes a transport that does not close itself")
            val error = assertFailsWith<PrinterConnectionException> { h.client.connect() }
            assertTrue(error.message.orEmpty().contains("create a new"), error.message)
            assertEquals(1, h.transport.connectCount)
        }

    @Test
    fun connectAfterCloseThrows() =
        runTest {
            val h = connected()
            h.client.close()
            assertFailsWith<PrinterConnectionException> { h.client.connect() }
            assertEquals(1, h.transport.connectCount)
        }

    @Test
    fun newClientOnANewTransportWorksAfterADrop() =
        runTest {
            val first = connected()
            first.transport.dropLink()
            testScheduler.runCurrent()
            val second = connected()
            val status = second.client.status()
            val battery = status.power.batteryPercent
            assertEquals(100, battery)
        }

    @Test
    fun cancellingConnectStillClosesTheTransport() =
        runTest {
            val transport = ScriptedTransport.zoemini(backgroundScope)
            transport.connectHangs = true
            val client = PrinterClient(transport, backgroundScope)
            val job = launch(start = CoroutineStart.UNDISPATCHED) { client.connect() }
            job.cancelAndJoin()
            assertEquals(1, transport.closeCompleted)
            assertFailsWith<PrinterConnectionException> { client.connect() }
        }

    @Test
    fun cancellingARequestAfterTheWriteClosesTheLink() =
        runTest {
            val transport = ScriptedTransport.zoemini(backgroundScope)
            transport.respond(Command.Status, ScriptedTransport.golden("status", "printing50"), after = 3.seconds)
            val h = connected(transport)
            val job = launch(start = CoroutineStart.UNDISPATCHED) { h.client.status() }
            job.cancelAndJoin()
            assertEquals(1, h.transport.writes.size)
            assertFalse(h.client.isConnected.value)
            assertEquals(1, h.transport.closeCompleted)
            assertFailsWith<PrinterConnectionException> { h.client.status() }
            assertEquals(1, h.transport.writes.size, "nothing written on the closed link")
        }

    @Test
    fun connectTwiceIsANoOp() =
        runTest {
            val h = connected()
            h.client.connect()
            assertEquals(1, h.transport.connectCount)
            assertEquals(1, h.transport.activeCollectors)
        }

    @Test
    fun throwingFrameLogDoesNotKillTheLink() =
        runTest {
            val transport = ScriptedTransport.zoemini(backgroundScope)
            val failingLog = FrameLogListener { _, _ -> throw IllegalStateException("log full") }
            val client = PrinterClient(transport, backgroundScope, frameLog = failingLog)
            client.connect()
            assertEquals("PV223", client.deviceInfo().model)
            assertTrue(client.isConnected.value)
        }

    @Test
    fun frameLogSeesEverySentAndReceivedFrame() =
        runTest {
            val transport = ScriptedTransport.zoemini(backgroundScope)
            val ack = ScriptedTransport.golden("status", "printReceiveDataAck")
            val h = connected(transport)
            h.client.status()
            transport.push(ack.toBytes())
            testScheduler.runCurrent()
            assertEquals(
                listOf(Direction.SENT to 0x0101, Direction.RECEIVED to 0x0101, Direction.RECEIVED to 0x0302),
                h.log.map { (d, f) -> d to f.command },
            )
        }

    @Test
    fun unsolicitedFramesWithoutSubscribersDoNotBlockTheReader() =
        runTest {
            val h = connected()
            val ack = ScriptedTransport.golden("status", "printReceiveDataAck").toBytes()
            repeat(500) { h.transport.push(ack) }
            testScheduler.runCurrent()
            assertEquals("PV223", h.client.deviceInfo().model)
        }

    @Test
    fun defaultTimeoutIsFiveSeconds() {
        assertEquals(5.seconds, PrinterClient.DEFAULT_RESPONSE_TIMEOUT)
        assertTrue(PrinterClient.DEFAULT_RESPONSE_TIMEOUT > 700.milliseconds)
    }
}
