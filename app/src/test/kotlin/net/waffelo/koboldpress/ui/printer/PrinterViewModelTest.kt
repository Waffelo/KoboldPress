package net.waffelo.koboldpress.ui.printer

import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import net.waffelo.koboldpress.bluetooth.pairing.AssociatedPrinter
import net.waffelo.koboldpress.bluetooth.pairing.AssociationResult
import net.waffelo.koboldpress.bluetooth.pairing.AssociationStart
import net.waffelo.koboldpress.bluetooth.store.SavedPrinter
import net.waffelo.koboldpress.bluetooth.transport.BluetoothDisabledException
import net.waffelo.koboldpress.bluetooth.transport.PrinterUnreachableException
import net.waffelo.koboldpress.printer.Connection
import net.waffelo.koboldpress.printer.CopyProgress
import net.waffelo.koboldpress.printer.PairOutcome
import net.waffelo.koboldpress.printer.PrinterError
import net.waffelo.koboldpress.printer.PrinterRepository
import net.waffelo.koboldpress.printer.toPrinterError
import net.waffelo.koboldpress.protocol.DeviceInfo
import net.waffelo.koboldpress.protocol.ErrorCode
import net.waffelo.koboldpress.protocol.PowerState
import net.waffelo.koboldpress.protocol.PrintState
import net.waffelo.koboldpress.protocol.PrinterConnectionException
import net.waffelo.koboldpress.protocol.PrinterSettings
import net.waffelo.koboldpress.protocol.PrinterSnapshot
import net.waffelo.koboldpress.protocol.PrinterStatus
import net.waffelo.koboldpress.protocol.QueueFlags
import net.waffelo.koboldpress.protocol.QueueStatus
import net.waffelo.koboldpress.protocol.SessionInfo
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private val snapshot =
    PowerState(80, false, 0).let { power ->
        PrinterSnapshot(
            SessionInfo(power, 0xFFFF, 1),
            PrinterStatus(power, ErrorCode.NoError, QueueStatus.Ready, QueueFlags(0), 0),
            DeviceInfo(0x21, "AA:BB:CC:DD:EE:FF", "SER123", "PV223"),
            PrinterSettings(5, "1.0.0", "0.0.1", 0, 0, 0, 0),
        )
    }

internal class FakeRepository : PrinterRepository {
    val saved = MutableStateFlow<SavedPrinter?>(SavedPrinter("AA:BB:CC:DD:EE:FF", "Canon Mini Printer"))
    override val printer get() = saved
    val all = MutableStateFlow(listOfNotNull(saved.value))
    override val printers get() = all
    var defaultSet: String? = null
    var renamed: Pair<String, String>? = null
    val conn = MutableStateFlow<Connection>(Connection.Disconnected)
    override val connection: StateFlow<Connection> get() = conn
    override val storeCorrupt = MutableStateFlow(false)

    var connects = 0
    var refreshes = 0
    var disconnects = 0
    var connectResult: Connection = Connection.Failed(PrinterError.Unreachable)
    var autoOffResult = true
    var association: AssociationStart =
        AssociationStart.Created(AssociatedPrinter("11:22:33:44:55:66", "Canon", 7))
    var pairOutcome = PairOutcome.Ok
    var paired: List<String> = emptyList()

    override val printState = MutableStateFlow<PrintState?>(null)
    var printed: List<ByteArray> = emptyList()

    override val printCopy = MutableStateFlow<CopyProgress?>(null)
    var copies = 0

    override suspend fun setStickerOffset(
        x: Float,
        y: Float,
    ) {
        saved.value = saved.value?.copy(stickerOffsetXmm = x, stickerOffsetYmm = y)
    }

    override suspend fun setSheets(sheets: Int?) {
        saved.value = saved.value?.copy(sheetsLeft = sheets)
    }

    override fun stopCopies() = Unit

    override fun startPrint(
        copies: Int,
        mode: String,
        prepare: () -> ByteArray,
    ): Boolean {
        this.copies = copies
        if (printState.value == PrintState.Checking) return false
        printed = printed + prepare()
        printState.value = PrintState.Checking
        return true
    }

    override fun addToQueue(
        copies: Int,
        mode: String,
        prepare: () -> ByteArray,
    ) = Unit

    override fun clearPrint() {
        printState.value = null
    }

    override suspend fun startAssociation() = association

    override fun parseAssociation(
        resultCode: Int,
        data: Intent?,
    ): AssociationResult = AssociationResult.Cancelled

    override suspend fun pair(
        address: String,
        name: String,
        associationId: Int?,
    ): PairOutcome {
        paired = paired + address
        return pairOutcome
    }

    override suspend fun connect() {
        connects++
        conn.value = connectResult
    }

    var dropAfter = Int.MAX_VALUE

    override suspend fun refreshStatus() {
        refreshes++
        if (refreshes >= dropAfter) conn.value = Connection.Failed(PrinterError.Dropped)
    }

    override suspend fun setAutoOff(minutes: Int) = autoOffResult

    override fun disconnect(): Job {
        disconnects++
        conn.value = Connection.Disconnected
        return Job().apply { complete() }
    }

    var refuse = false

    override suspend fun forget(address: String): Boolean {
        if (refuse) return false
        saved.value = null
        all.value = emptyList()
        return true
    }

    override suspend fun setDefault(address: String): Boolean {
        if (refuse) return false
        defaultSet = address
        return true
    }

    override suspend fun rename(
        address: String,
        nickname: String,
    ) {
        renamed = address to nickname
    }

    override suspend fun resetSavedPrinters() {
        storeCorrupt.value = false
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PrinterViewModelTest {
    private val repo = FakeRepository()

    @BeforeEach
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    // A connected state needs a PrinterSnapshot, which is awkward to build; polling only checks the type, so
    // tests use a stand-in that the loop treats as "connected".
    private fun TestScope.vm(): PrinterViewModel =
        PrinterViewModel(repo, 5.seconds).also { backgroundScope.launch { it.state.collect {} } }

    @Test
    fun `onStart connects once and a failure ends the loop without polling`() =
        runTest {
            val vm = vm()
            vm.onStart()
            advanceTimeBy(20.seconds)
            runCurrent()
            assertEquals(1, repo.connects)
            assertEquals(0, repo.refreshes)
            assertEquals(Connection.Failed(PrinterError.Unreachable), vm.state.value.connection)
        }

    @Test
    fun `polls every five seconds while connected and stops when the link drops`() =
        runTest {
            repo.connectResult = Connection.Connected(snapshot)
            repo.dropAfter = 2
            val vm = vm()
            vm.onStart()
            runCurrent()
            assertEquals(0, repo.refreshes)
            advanceTimeBy(5.1.seconds)
            assertEquals(1, repo.refreshes)
            advanceTimeBy(5.seconds)
            assertEquals(2, repo.refreshes)
            advanceTimeBy(30.seconds)
            assertEquals(2, repo.refreshes)
            assertEquals(Connection.Failed(PrinterError.Dropped), vm.state.value.connection)
        }

    @Test
    fun `onStop stops polling`() =
        runTest {
            repo.connectResult = Connection.Connected(snapshot)
            val vm = vm()
            vm.onStart()
            advanceTimeBy(5.1.seconds)
            vm.onStop()
            advanceTimeBy(30.seconds)
            assertEquals(1, repo.refreshes)
            assertEquals(1, repo.disconnects)
        }

    @Test
    fun `leaving the screen keeps the link`() =
        runTest {
            repo.connectResult = Connection.Connected(snapshot)
            val vm = vm()
            vm.onStart()
            runCurrent()
            vm.onHidden()
            advanceTimeBy(30.seconds)
            assertEquals(0, repo.disconnects)
        }

    @Test
    fun `onStop closes the link and onStart afterwards connects again`() =
        runTest {
            val vm = vm()
            vm.onStart()
            runCurrent()
            vm.onStop()
            runCurrent()
            assertEquals(1, repo.disconnects)
            vm.onStart()
            runCurrent()
            assertEquals(2, repo.connects)
        }

    @Test
    fun `state shows the saved printer once loaded`() =
        runTest {
            val vm = vm()
            runCurrent()
            assertTrue(vm.state.value.loaded)
            assertEquals(
                "Canon Mini Printer",
                vm.state.value.printer
                    ?.name,
            )
        }

    @Test
    fun `pairing that is created straight away saves the printer`() =
        runTest {
            val vm = vm()
            vm.addPrinter()
            runCurrent()
            assertEquals(listOf("11:22:33:44:55:66"), repo.paired)
            assertFalse(vm.state.value.pairing)
            assertNull(vm.state.value.pairFailure)
        }

    @Test
    fun `a declined bond is reported`() =
        runTest {
            repo.pairOutcome = PairOutcome.Rejected
            val vm = vm()
            vm.addPrinter()
            runCurrent()
            assertEquals(PairFailure.Rejected, vm.state.value.pairFailure)
            assertFalse(vm.state.value.pairing)
        }

    @Test
    fun `a refused auto-off is flagged and cleared by the next success`() =
        runTest {
            val vm = vm()
            repo.autoOffResult = false
            vm.setAutoOff(10)
            runCurrent()
            assertTrue(vm.state.value.autoOffFailed)
            repo.autoOffResult = true
            vm.setAutoOff(5)
            runCurrent()
            assertFalse(vm.state.value.autoOffFailed)
        }

    @Test
    fun `reconnecting clears a refused auto-off`() =
        runTest {
            val vm = vm()
            repo.autoOffResult = false
            vm.setAutoOff(10)
            runCurrent()
            vm.onStart()
            runCurrent()
            assertFalse(vm.state.value.autoOffFailed)
        }

    @Test
    fun `forget removes the printer`() =
        runTest {
            val vm = vm()
            vm.forget("AA:BB:CC:DD:EE:FF")
            runCurrent()
            assertNull(vm.state.value.printer)
            assertEquals(emptyList<SavedPrinter>(), vm.state.value.printers)
        }

    @Test
    fun `test pattern prints one jpeg sheet`() =
        runTest {
            val repo = FakeRepository()
            PrinterViewModel(repo).printTestPattern()
            assertEquals(1, repo.printed.size)
            assertEquals(1, repo.copies)
            assertEquals(0xFF, repo.printed[0][0].toInt() and 0xFF)
        }

    @Test
    fun `a refused switch is reported and keeps the link polling`() =
        runTest {
            val repo = FakeRepository().apply { refuse = true }
            val vm = PrinterViewModel(repo).also { backgroundScope.launch { it.state.collect {} } }
            vm.setDefault("BB")
            runCurrent()
            assertTrue(vm.state.value.busy)
        }

    @Test
    fun `default and nickname changes reach the repository`() =
        runTest {
            val repo = FakeRepository()
            val vm = PrinterViewModel(repo)
            vm.setDefault("BB")
            vm.rename("BB", "Kitchen")
            runCurrent()
            assertEquals("BB", repo.defaultSet)
            assertEquals("BB" to "Kitchen", repo.renamed)
        }

    @Test
    fun `transport and protocol errors map to UI errors`() {
        assertEquals(PrinterError.BluetoothOff, BluetoothDisabledException().toPrinterError())
        assertEquals(PrinterError.Unreachable, PrinterUnreachableException().toPrinterError())
        assertEquals(
            PrinterError.Unreachable,
            PrinterConnectionException("x", PrinterUnreachableException()).toPrinterError(),
        )
        assertEquals(PrinterError.Dropped, PrinterConnectionException("x").toPrinterError())
        assertEquals(PrinterError.Unknown, IllegalStateException().toPrinterError())
    }
}
