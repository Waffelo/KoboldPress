package net.waffelo.koboldpress.printer

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.waffelo.koboldpress.bluetooth.pairing.AssociatedPrinter
import net.waffelo.koboldpress.bluetooth.pairing.AssociationResult
import net.waffelo.koboldpress.bluetooth.pairing.AssociationStart
import net.waffelo.koboldpress.bluetooth.pairing.BondMonitor
import net.waffelo.koboldpress.bluetooth.pairing.BondResult
import net.waffelo.koboldpress.bluetooth.pairing.PrinterAssociation
import net.waffelo.koboldpress.bluetooth.store.PrinterBook
import net.waffelo.koboldpress.bluetooth.store.SavedPrinter
import net.waffelo.koboldpress.bluetooth.store.SavedPrinterStore
import net.waffelo.koboldpress.bluetooth.transport.BluetoothDisabledException
import net.waffelo.koboldpress.protocol.BlockingReason
import net.waffelo.koboldpress.protocol.FrameLogListener
import net.waffelo.koboldpress.protocol.PrintFailure
import net.waffelo.koboldpress.protocol.PrintState
import net.waffelo.koboldpress.protocol.PrinterClient
import net.waffelo.koboldpress.protocol.PrinterErrorException
import net.waffelo.koboldpress.protocol.PrinterProtocolException
import java.io.IOException

private const val MILLIS = 1_000f
private const val REOPEN_GAP_MS = 1_500L
private const val RECONNECT_TRIES = 3
private const val RECONNECT_DELAY_MS = 3_000L

/**
 * The real repository. A [PrinterClient] is single-use, so every connection gets a new transport, client
 * and coroutine scope; [mutex] serialises connect, poll, write and close.
 */
@Suppress("TooManyFunctions") // one per PrinterRepository member
@SuppressLint("MissingPermission") // the UI only connects after BLUETOOTH_CONNECT was granted
class BluetoothPrinterRepository(
    context: Context,
    private val store: SavedPrinterStore,
    private val association: PrinterAssociation,
    private val bondMonitor: BondMonitor,
    private val scope: CoroutineScope,
    jobs: JobStore,
    val protocolLog: ProtocolLog = ProtocolLog(),
) : PrinterRepository {
    private class Session(
        val client: PrinterClient,
        val scope: CoroutineScope,
        val address: String,
    )

    private val appContext = context.applicationContext
    private val bothLogs =
        FrameLogListener { direction, frame ->
            protocolLog.onFrame(direction, frame)
            frameLog?.onFrame(direction, frame)
        }
    private val mutex = Mutex()
    private var session: Session? = null
    private val _connection = MutableStateFlow<Connection>(Connection.Disconnected)
    private val _storeCorrupt = MutableStateFlow(false)

    override val printer: Flow<SavedPrinter?> get() = store.defaultPrinter
    override val printers: Flow<List<SavedPrinter>> get() = store.printers
    override val connection: StateFlow<Connection> = _connection.asStateFlow()
    override val storeCorrupt: StateFlow<Boolean> = _storeCorrupt.asStateFlow()

    /** When the printer began the current sheet, 0 if it has not. */
    private var printingSince = 0L

    /** When the last link was closed, in [SystemClock.elapsedRealtime] milliseconds. */
    private var closedAt = 0L

    val queue =
        PrintQueue(jobs, scope, { printer.first()?.displayName }) { jpeg, first, emit ->
            mutex.withLock { runPrint(jpeg, first, emit) }
        }

    override val printState: StateFlow<PrintState?> get() = queue.ownState
    override val printCopy: StateFlow<CopyProgress?> get() = queue.ownCopy

    override fun startPrint(
        copies: Int,
        mode: String,
        prepare: () -> ByteArray,
    ): Boolean = queue.printNow(copies, mode, prepare)

    override fun addToQueue(
        copies: Int,
        mode: String,
        prepare: () -> ByteArray,
    ) = queue.add(copies, mode, prepare)

    override fun stopCopies() = queue.stopDirect()

    override fun clearPrint() = queue.clear()

    private suspend fun runPrint(
        jpeg: ByteArray,
        first: Boolean,
        emit: (PrintState) -> Unit,
    ) {
        closeSession()
        openSession()
        // Right after a print the printer may not answer yet. Nothing has been sent, so trying again is safe.
        var retries = if (first) 0 else RECONNECT_TRIES
        while (session == null && retries-- > 0 && !queue.stopRequested) {
            delay(RECONNECT_DELAY_MS)
            openSession()
        }
        // Stopped while reconnecting: nothing has been sent for this copy.
        if (!first && queue.stopRequested) return
        val client = session?.client
        if (client == null) {
            emit(PrintState.Failed(PrintFailure.LinkLost, false))
            return
        }
        try {
            client.print(jpeg).collect {
                countSheet(it)
                emit(it)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (
            // The state carries all the user needs; nothing may resend, so the sheet counts as used.
            @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
        ) {
            emit(PrintState.Failed(PrintFailure.LinkLost, true))
        }
        // The printer drops the link after a print anyway.
        closeSession()
        _connection.value = Connection.Disconnected
    }

    override suspend fun startAssociation(): AssociationStart = association.requestAssociation()

    override fun parseAssociation(
        resultCode: Int,
        data: Intent?,
    ): AssociationResult = association.parseResult(resultCode, data)

    override suspend fun pair(
        address: String,
        name: String,
        associationId: Int?,
    ): PairOutcome {
        val bond =
            try {
                bondMonitor.ensureBonded(address)
            } catch (_: IllegalArgumentException) {
                BondResult.Failed("malformed address")
            }
        return when (bond) {
            BondResult.Bonded, BondResult.AlreadyBonded -> {
                val saved =
                    guardedStore {
                        store.upsert(SavedPrinter(address = address, name = name, associationId = associationId))
                        store.setDefault(address)
                    }
                if (saved) PairOutcome.Ok else PairOutcome.Failed
            }

            BondResult.Rejected -> {
                PairOutcome.Rejected
            }

            BondResult.TimedOut -> {
                PairOutcome.TimedOut
            }

            is BondResult.Failed -> {
                PairOutcome.Failed
            }
        }
    }

    override suspend fun connect() {
        mutex.withLock {
            if (!reuseSession()) {
                closeSession()
                openSession()
            }
        }
    }

    /** True if the link to the default printer is up and answers; [mutex] must be held. */
    private suspend fun reuseSession(): Boolean {
        val current = _connection.value as? Connection.Connected
        val live = session?.takeIf { it.address == printer.first()?.address && it.client.isConnected.value }
        if (current == null || live == null) return false
        return try {
            _connection.value = Connection.Connected(current.snapshot.copy(status = live.client.status()))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
        ) {
            false
        }
    }

    /** Connects and reads the snapshot; [mutex] must be held. */
    private suspend fun openSession() {
        val saved = printer.first()
        if (saved == null) {
            _connection.value = Connection.Disconnected
            return
        }
        _connection.value = Connection.Connecting
        // Reopened at once, the socket connects but the printer never answers.
        delay(closedAt + REOPEN_GAP_MS - SystemClock.elapsedRealtime())
        val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        var client: PrinterClient? = null
        try {
            val adapter = appContext.getSystemService(BluetoothManager::class.java)?.adapter
            val device = adapter?.getRemoteDevice(saved.address) ?: throw BluetoothDisabledException()
            client = PrinterClient(createTransport(appContext, device, adapter), sessionScope, frameLog = bothLogs)
            client.connect()
            val snapshot = client.snapshot()
            session = Session(client, sessionScope, saved.address)
            _connection.value = Connection.Connected(snapshot)
            watchLink(client, sessionScope)
            guardedStore {
                store.updateLastSeen(
                    saved.address,
                    snapshot.status.power.batteryPercent,
                    snapshot.settings.firmware,
                    System.currentTimeMillis(),
                )
                if (snapshot.status.flags.noPaper) store.paperEmpty(saved.address)
            }
        } catch (e: CancellationException) {
            close(client, sessionScope)
            _connection.value = Connection.Disconnected
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            close(client, sessionScope)
            _connection.value = Connection.Failed(e.toPrinterError())
        }
    }

    /** Reports a link the printer dropped at once, without waiting for the next poll. */
    private fun watchLink(
        client: PrinterClient,
        sessionScope: CoroutineScope,
    ) {
        sessionScope.launch {
            client.isConnected.first { !it }
            // While a command or print holds the mutex, that code reports the loss itself.
            if (mutex.tryLock()) {
                try {
                    if (session?.client === client) {
                        _connection.value = Connection.Failed(PrinterError.Dropped)
                    }
                } finally {
                    mutex.unlock()
                }
            }
        }
    }

    override suspend fun refreshStatus() {
        mutex.withLock {
            val current = _connection.value as? Connection.Connected ?: return
            val client = session?.client ?: return
            try {
                val status = client.status()
                _connection.value = Connection.Connected(current.snapshot.copy(status = status))
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                closeSession()
                _connection.value = Connection.Failed(e.toPrinterError())
            }
        }
    }

    override suspend fun setAutoOff(minutes: Int): Boolean =
        mutex.withLock {
            val current = _connection.value as? Connection.Connected ?: return false
            val client = session?.client ?: return false
            try {
                val settings = client.setAutoOff(minutes)
                _connection.value = Connection.Connected(current.snapshot.copy(settings = settings))
                true
            } catch (_: PrinterErrorException) {
                false
            } catch (_: PrinterProtocolException) {
                false
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                closeSession()
                _connection.value = Connection.Failed(e.toPrinterError())
                false
            }
        }

    override fun disconnect(): Job =
        scope.launch {
            mutex.withLock {
                closeSession()
                _connection.value = Connection.Disconnected
            }
        }

    override suspend fun setStickerOffset(
        x: Float,
        y: Float,
    ) {
        val saved = printer.first() ?: return
        guardedStore { store.setStickerOffset(saved.address, x, y) }
    }

    override suspend fun setSheets(sheets: Int?) {
        val saved = printer.first() ?: return
        guardedStore { store.setSheets(saved.address, sheets) }
    }

    /** Keeps the paper count in step with what a print reported. */
    private suspend fun countSheet(state: PrintState) {
        val saved = printer.first() ?: return
        val now = SystemClock.elapsedRealtime()
        if (state is PrintState.Printing) {
            if (printingSince == 0L) printingSince = now
        } else if (state is PrintState.Sending) {
            printingSince = 0L
        }
        if (state == PrintState.Done) {
            if (printingSince != 0L) {
                guardedStore { store.timed(saved.address, (now - printingSince) / MILLIS) }
                printingSince = 0L
            }
            guardedStore { store.useSheet(saved.address) }
        } else if (state is PrintState.Failed && state.reason == PrintFailure.Blocked(BlockingReason.OutOfPaper)) {
            guardedStore { store.paperEmpty(saved.address) }
        }
    }

    override suspend fun setDefault(address: String): Boolean =
        withContext(NonCancellable) {
            mutex.withLock {
                // Closing the link would cut a sheet that is printing.
                if (queue.running.value) return@withLock false
                closeSession()
                _connection.value = Connection.Disconnected
                guardedStore { store.setDefault(address) }
                true
            }
        }

    override suspend fun rename(
        address: String,
        nickname: String,
    ) {
        guardedStore { store.rename(address, nickname) }
    }

    override suspend fun forget(address: String): Boolean {
        val key = PrinterBook.normalizeAddress(address)
        val saved = printers.first().firstOrNull { it.address == key } ?: return true
        val done =
            withContext(NonCancellable) {
                mutex.withLock {
                    if (queue.running.value) return@withLock false
                    if (session?.address == key) {
                        closeSession()
                        _connection.value = Connection.Disconnected
                    }
                    guardedStore { store.remove(saved.address) }
                    true
                }
            }
        if (done) {
            // The system association is cleaned up best effort; the store is the source of truth.
            try {
                association.disassociate(AssociatedPrinter(saved.address, saved.name, saved.associationId))
            } catch (_: IllegalArgumentException) {
                // no such association (already removed in system settings)
            }
        }
        return done
    }

    override suspend fun resetSavedPrinters() {
        if (guardedStore { store.reset() }) _storeCorrupt.value = false
    }

    private suspend fun closeSession() {
        val s = session ?: return
        session = null
        close(s.client, s.scope)
    }

    private suspend fun close(
        client: PrinterClient?,
        sessionScope: CoroutineScope,
    ) = withContext(NonCancellable) {
        client?.close()
        sessionScope.cancel()
        if (client != null) closedAt = SystemClock.elapsedRealtime()
    }

    private suspend fun guardedStore(block: suspend () -> Unit) = guardStoreWrite({ _storeCorrupt.value = true }, block)
}

/**
 * Runs a store write, best effort. The store throws IllegalStateException when the persisted list can't be
 * parsed; that is reported through [onCorrupt] so the UI offers a reset.
 *
 * @return false if the write failed.
 */
internal suspend fun guardStoreWrite(
    onCorrupt: () -> Unit,
    block: suspend () -> Unit,
): Boolean =
    try {
        block()
        true
    } catch (e: CancellationException) {
        throw e // a subclass of IllegalStateException
    } catch (_: IllegalStateException) {
        onCorrupt()
        false
    } catch (_: IOException) {
        false
    }
