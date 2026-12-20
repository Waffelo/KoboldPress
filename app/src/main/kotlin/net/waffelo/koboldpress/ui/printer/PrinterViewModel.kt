package net.waffelo.koboldpress.ui.printer

import android.content.Intent
import android.content.IntentSender
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import net.waffelo.koboldpress.bluetooth.pairing.AssociationException
import net.waffelo.koboldpress.bluetooth.pairing.AssociationResult
import net.waffelo.koboldpress.bluetooth.pairing.AssociationStart
import net.waffelo.koboldpress.bluetooth.store.SavedPrinter
import net.waffelo.koboldpress.document.jpeg.JpegEncoder
import net.waffelo.koboldpress.document.raster.PrinterRaster
import net.waffelo.koboldpress.document.raster.TestPattern
import net.waffelo.koboldpress.printer.Connection
import net.waffelo.koboldpress.printer.PairOutcome
import net.waffelo.koboldpress.printer.PrinterRepository
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

enum class PairFailure { Rejected, TimedOut, Failed }

/** What the screen shows. [loaded] is false until the saved printer list has been read. */
data class PrinterUiState(
    val loaded: Boolean = false,
    val printer: SavedPrinter? = null,
    val printers: List<SavedPrinter> = emptyList(),
    val connection: Connection = Connection.Disconnected,
    val pairing: Boolean = false,
    val pairFailure: PairFailure? = null,
    val autoOffFailed: Boolean = false,
    /** A change was refused because a print runs. */
    val busy: Boolean = false,
    val storeCorrupt: Boolean = false,
    /** Launch once with StartIntentSenderForResult, then call [PrinterViewModel.associationLaunched]. */
    val pendingAssociation: IntentSender? = null,
)

private data class Local(
    val pairing: Boolean = false,
    val pairFailure: PairFailure? = null,
    val autoOffFailed: Boolean = false,
    val busy: Boolean = false,
    val pendingAssociation: IntentSender? = null,
)

/**
 * Drives the printer screen. The screen calls [onStart] / [onStop] with its lifecycle: the link is opened
 * and polled only while visible, and closed when it stops.
 */
@Suppress("TooManyFunctions") // one per thing the screen can do
class PrinterViewModel(
    private val repo: PrinterRepository,
    private val pollInterval: Duration = POLL_INTERVAL,
) : ViewModel() {
    private val local = MutableStateFlow(Local())
    private var sessionJob: Job? = null
    private var disconnectJob: Job? = null

    val state: StateFlow<PrinterUiState> =
        combine(
            combine(repo.printer, repo.printers, ::Pair),
            repo.connection,
            repo.storeCorrupt,
            local,
        ) { (printer, printers), connection, corrupt, l ->
            PrinterUiState(
                loaded = true,
                printer = printer,
                printers = printers,
                connection = connection,
                pairing = l.pairing,
                pairFailure = l.pairFailure,
                autoOffFailed = l.autoOffFailed,
                busy = l.busy,
                storeCorrupt = corrupt,
                pendingAssociation = l.pendingAssociation,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), PrinterUiState())

    /** Connects (fresh link, full snapshot), then polls STATUS while it is up. Also Reconnect and Refresh. */
    fun onStart() {
        sessionJob?.cancel()
        val closing = disconnectJob
        local.update { it.copy(autoOffFailed = false) }
        sessionJob =
            viewModelScope.launch {
                closing?.join()
                repo.connect()
                while (repo.connection.value is Connection.Connected) {
                    delay(pollInterval)
                    repo.refreshStatus()
                }
            }
    }

    /** The screen is gone: stop polling, but leave the link to whoever comes next. */
    fun onHidden() {
        sessionJob?.cancel()
        sessionJob = null
    }

    /** Stops polling and closes the link: the user tapped Disconnect. */
    fun onStop() {
        sessionJob?.cancel()
        sessionJob = null
        disconnectJob = repo.disconnect()
    }

    fun addPrinter() {
        if (local.value.pairing) return
        local.update { it.copy(pairing = true, pairFailure = null) }
        viewModelScope.launch {
            try {
                when (val start = repo.startAssociation()) {
                    is AssociationStart.NeedsUserAction -> {
                        local.update { it.copy(pendingAssociation = start.intentSender) }
                    }

                    is AssociationStart.Created -> {
                        finishPairing(start.printer.address, start.printer.name, start.printer.associationId)
                    }
                }
            } catch (_: AssociationException) {
                local.update { it.copy(pairing = false, pairFailure = PairFailure.Failed) }
            }
        }
    }

    fun associationLaunched() = local.update { it.copy(pendingAssociation = null) }

    fun onAssociationResult(
        resultCode: Int,
        data: Intent?,
    ) {
        when (val result = repo.parseAssociation(resultCode, data)) {
            is AssociationResult.Success -> {
                viewModelScope.launch { finishPairing(result.address, result.name, result.associationId) }
            }

            AssociationResult.Cancelled -> {
                local.update { it.copy(pairing = false) }
            }

            is AssociationResult.Failed -> {
                local.update { it.copy(pairing = false, pairFailure = PairFailure.Failed) }
            }
        }
    }

    private suspend fun finishPairing(
        address: String,
        name: String,
        associationId: Int?,
    ) {
        val failure =
            when (repo.pair(address, name, associationId)) {
                PairOutcome.Ok -> null
                PairOutcome.Rejected -> PairFailure.Rejected
                PairOutcome.TimedOut -> PairFailure.TimedOut
                PairOutcome.Failed -> PairFailure.Failed
            }
        local.update { it.copy(pairing = false, pairFailure = failure) }
    }

    fun setAutoOff(minutes: Int) {
        viewModelScope.launch {
            val ok = repo.setAutoOff(minutes)
            local.update { it.copy(autoOffFailed = !ok) }
        }
    }

    fun setSheets(sheets: Int?) {
        viewModelScope.launch { repo.setSheets(sheets) }
    }

    fun forget(address: String) {
        viewModelScope.launch {
            val done = repo.forget(address)
            local.update { it.copy(busy = !done) }
            if (done) {
                sessionJob?.cancel()
                sessionJob = null
            }
        }
    }

    /** Makes [address] the default printer; the screen reconnects because the address it watches changes. */
    fun setDefault(address: String) {
        viewModelScope.launch {
            val done = repo.setDefault(address)
            local.update { it.copy(busy = !done) }
            if (done) {
                sessionJob?.cancel()
                sessionJob = null
            }
        }
    }

    fun rename(
        address: String,
        nickname: String,
    ) {
        viewModelScope.launch { repo.rename(address, nickname) }
    }

    /** Prints the test page. **Uses a sheet**: the screen asks first. */
    fun printTestPattern() {
        val started =
            repo.startPrint(1, "Test pattern") { JpegEncoder.encode(PrinterRaster.prepare(TestPattern.page())) }
        local.update { it.copy(busy = !started) }
    }

    fun resetSavedPrinters() {
        viewModelScope.launch { repo.resetSavedPrinters() }
    }

    companion object {
        val POLL_INTERVAL: Duration = 5.seconds
        private const val STOP_TIMEOUT_MS = 5_000L

        fun factory(repo: PrinterRepository): ViewModelProvider.Factory =
            viewModelFactory { initializer { PrinterViewModel(repo) } }
    }
}
