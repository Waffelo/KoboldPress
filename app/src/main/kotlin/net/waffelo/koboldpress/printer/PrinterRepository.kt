package net.waffelo.koboldpress.printer

import android.content.Intent
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import net.waffelo.koboldpress.bluetooth.pairing.AssociationResult
import net.waffelo.koboldpress.bluetooth.pairing.AssociationStart
import net.waffelo.koboldpress.bluetooth.store.SavedPrinter
import net.waffelo.koboldpress.protocol.PrintState
import net.waffelo.koboldpress.protocol.PrinterSnapshot

/** Why a connection attempt or an open link failed, in terms the UI can explain. */
enum class PrinterError { PermissionMissing, BluetoothOff, Unreachable, Timeout, Dropped, Unknown }

data class CopyProgress(
    val number: Int,
    val total: Int,
)

/** State of the single link to the default printer. */
sealed interface Connection {
    data object Disconnected : Connection

    data object Connecting : Connection

    data class Connected(
        val snapshot: PrinterSnapshot,
    ) : Connection

    data class Failed(
        val error: PrinterError,
    ) : Connection
}

enum class PairOutcome { Ok, Rejected, TimedOut, Failed }

/** Owns the saved printers and the one RFCOMM link. Each method is safe to call from any coroutine. */
@Suppress("TooManyFunctions") // one per thing the app can ask of the printer
interface PrinterRepository {
    /** The default saved printer, or null. */
    val printer: Flow<SavedPrinter?>

    /** Every saved printer, in the order they were added. */
    val printers: Flow<List<SavedPrinter>>
    val connection: StateFlow<Connection>

    /** True when the stored printer list could not be read; fixed by [resetSavedPrinters]. */
    val storeCorrupt: StateFlow<Boolean>

    /** The current or last print job, null if there is none. */
    val printState: StateFlow<PrintState?>

    /** Which copy is printing, null for a single copy. */
    val printCopy: StateFlow<CopyProgress?>

    /**
     * Prints on the default printer over a fresh link. **Uses a sheet.** The job runs in the app scope, so it
     * survives leaving the screen; [prepare] makes the JPEG inside the job, so leaving cannot drop it either.
     * @return false, and nothing happens, while another job runs.
     */
    fun startPrint(
        copies: Int = 1,
        mode: String = "Print",
        prepare: () -> ByteArray,
    ): Boolean

    /** Puts sheets in the queue; they print once the queue is resumed. */
    fun addToQueue(
        copies: Int = 1,
        mode: String = "Print",
        prepare: () -> ByteArray,
    )

    /** Lets the sheet in the printer finish and prints no further copies. */
    fun stopCopies()

    /** Forgets the result of a finished job. */
    fun clearPrint()

    suspend fun startAssociation(): AssociationStart

    fun parseAssociation(
        resultCode: Int,
        data: Intent?,
    ): AssociationResult

    /** Bonds the associated printer and saves it as the default. Needs BLUETOOTH_CONNECT. */
    suspend fun pair(
        address: String,
        name: String,
        associationId: Int?,
    ): PairOutcome

    /** Opens a fresh link to the default printer and reads the full snapshot. Never throws (except cancellation). */
    suspend fun connect()

    /** One STATUS poll over the open link; a lost link becomes [Connection.Failed]. */
    suspend fun refreshStatus()

    /** @return false if the printer refused the value (the link stays up). */
    suspend fun setAutoOff(minutes: Int): Boolean

    /** Closes the link in the background; the returned job completes when it is closed. */
    fun disconnect(): Job

    /** Starts counting a loaded pack of [sheets] on the default printer, or stops counting (null). */
    suspend fun setSheets(sheets: Int?)

    /** Saves how far this printer's sticker circles are shifted, in millimetres. */
    suspend fun setStickerOffset(
        x: Float,
        y: Float,
    )

    /**
     * Removes the printer at [address] and its system association; closes the link if it was that printer's.
     * @return false, and nothing changes, while a print runs.
     */
    suspend fun forget(address: String): Boolean

    /**
     * Makes the printer at [address] the default; the open link is closed so the next connect uses it.
     * @return false, and nothing changes, while a print runs.
     */
    suspend fun setDefault(address: String): Boolean

    /** Sets the nickname of the printer at [address]; blank clears it. */
    suspend fun rename(
        address: String,
        nickname: String,
    )

    suspend fun resetSavedPrinters()
}
