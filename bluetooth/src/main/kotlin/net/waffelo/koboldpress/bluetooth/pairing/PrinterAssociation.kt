package net.waffelo.koboldpress.bluetooth.pairing

import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothDevice
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.regex.Pattern
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A device chosen by the user in the system association dialog. */
data class AssociatedPrinter(
    val address: String,
    val name: String,
    /** Only known on Android 13+ (AssociationInfo). */
    val associationId: Int?,
)

/** Outcome of the activity result of the association dialog. */
sealed interface AssociationResult {
    data class Success(
        val address: String,
        val name: String,
        val associationId: Int?,
    ) : AssociationResult

    data object Cancelled : AssociationResult

    data class Failed(
        val reason: String,
    ) : AssociationResult
}

/** First step of an association request. */
sealed interface AssociationStart {
    /** Launch [intentSender] (StartIntentSenderForResult), then call [PrinterAssociation.parseResult]. */
    data class NeedsUserAction(
        val intentSender: IntentSender,
    ) : AssociationStart

    /** The system associated without UI (Android 13+ when a matching device is already known). */
    data class Created(
        val printer: AssociatedPrinter,
    ) : AssociationStart
}

class AssociationException(
    message: String,
) : Exception(message)

/**
 * Pairs the Canon printer through CompanionDeviceManager (no scan or location permission needed).
 *
 * Usage from Compose:
 * 1. `requestAssociation()`: on NeedsUserAction launch `IntentSenderRequest.Builder(s.intentSender).build()`
 *    with StartIntentSenderForResult; on Created the printer is already associated.
 * 2. In the launcher callback: `association.parseResult(result.resultCode, result.data)`.
 * 3. On Success, `BondMonitor.ensureBonded(address)` (returns BondResult, never hangs),
 *    then save with `SavedPrinterStore.upsert`.
 */
class PrinterAssociation(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val manager: CompanionDeviceManager =
        appContext.getSystemService(CompanionDeviceManager::class.java)

    fun buildRequest(): AssociationRequest {
        val filter =
            BluetoothDeviceFilter
                .Builder()
                .setNamePattern(Pattern.compile(PrinterNames.NAME_REGEX))
                .build()
        return AssociationRequest
            .Builder()
            .addDeviceFilter(filter)
            .setSingleDevice(false)
            .build()
    }

    /**
     * Starts the association; suspends until the system hands back an IntentSender (or fails).
     * CompanionDeviceManager has no cancel API for a pending request, so callbacks that arrive after
     * the coroutine was cancelled are ignored on purpose (`cont.isActive` checks).
     */
    suspend fun requestAssociation(): AssociationStart =
        suspendCancellableCoroutine { cont ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val callback =
                    object : CompanionDeviceManager.Callback() {
                        override fun onAssociationPending(intentSender: IntentSender) {
                            if (cont.isActive) cont.resume(AssociationStart.NeedsUserAction(intentSender))
                        }

                        override fun onAssociationCreated(associationInfo: AssociationInfo) {
                            if (cont.isActive) resumeCreated(cont, associationInfo)
                        }

                        override fun onFailure(error: CharSequence?) {
                            if (cont.isActive) {
                                cont.resumeWithException(
                                    AssociationException(error?.toString() ?: "unknown"),
                                )
                            }
                        }
                    }
                manager.associate(buildRequest(), appContext.mainExecutor, callback)
            } else {
                val callback =
                    object : CompanionDeviceManager.Callback() {
                        // Deprecated on 33 in favour of onAssociationPending, but it is the only call on 31-32.
                        @Deprecated("API 31-32 path")
                        override fun onDeviceFound(intentSender: IntentSender) {
                            if (cont.isActive) cont.resume(AssociationStart.NeedsUserAction(intentSender))
                        }

                        override fun onFailure(error: CharSequence?) {
                            if (cont.isActive) {
                                cont.resumeWithException(
                                    AssociationException(error?.toString() ?: "unknown"),
                                )
                            }
                        }
                    }
                @Suppress("DEPRECATION")
                manager.associate(buildRequest(), callback, Handler(Looper.getMainLooper()))
            }
        }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun resumeCreated(
        cont: CancellableContinuation<AssociationStart>,
        info: AssociationInfo,
    ) {
        val printer = info.toPrinter()
        if (printer != null) {
            cont.resume(AssociationStart.Created(printer))
        } else {
            cont.resumeWithException(AssociationException("association has no MAC address"))
        }
    }

    /** Parses the activity result of the dialog launched from [AssociationStart.NeedsUserAction]. */
    fun parseResult(
        resultCode: Int,
        data: Intent?,
    ): AssociationResult {
        val printer =
            if (resultCode != Activity.RESULT_OK || data == null) {
                null
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extractModern(data)
            } else {
                extractLegacy(data)
            }
        return when {
            resultCode == Activity.RESULT_CANCELED -> AssociationResult.Cancelled
            resultCode != Activity.RESULT_OK -> AssociationResult.Failed("unexpected result code $resultCode")
            printer == null -> AssociationResult.Failed("no usable device in result")
            else -> AssociationResult.Success(printer.address, printer.name, printer.associationId)
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun extractModern(data: Intent): AssociatedPrinter? =
        data
            .getParcelableExtra(CompanionDeviceManager.EXTRA_ASSOCIATION, AssociationInfo::class.java)
            ?.toPrinter()

    // API 31-32: EXTRA_DEVICE carries the BluetoothDevice (deprecated from 33, where EXTRA_ASSOCIATION is used).
    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission") // name lookup is best effort; SecurityException handled
    private fun extractLegacy(data: Intent): AssociatedPrinter? =
        data.getParcelableExtra<BluetoothDevice>(CompanionDeviceManager.EXTRA_DEVICE)?.let { device ->
            val name =
                try {
                    device.name
                } catch (_: SecurityException) {
                    null
                }
            AssociatedPrinter(device.address.uppercase(), name ?: device.address, null)
        }

    /** Associations this app holds. Ids are null before Android 13. */
    @Suppress("DEPRECATION")
    fun myAssociations(): List<AssociatedPrinter> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.myAssociations.mapNotNull { it.toPrinter() }
        } else {
            manager.associations.map { AssociatedPrinter(it.uppercase(), it.uppercase(), null) }
        }

    fun disassociate(printer: AssociatedPrinter) {
        val id = printer.associationId
        if (id != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.disassociate(id)
        } else {
            @Suppress("DEPRECATION")
            manager.disassociate(printer.address)
        }
    }

    /** Null when the system gives no usable MAC address. Prefers the 34+ bluetoothDevice when present. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    @SuppressLint("NewApi", "MissingPermission") // associatedDevice is guarded by the SDK_INT check
    private fun AssociationInfo.toPrinter(): AssociatedPrinter? {
        val fromDevice =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                associatedDevice?.bluetoothDevice?.address
            } else {
                null
            }
        val mac = (fromDevice ?: deviceMacAddress?.toString())?.uppercase()
        return if (mac.isNullOrBlank()) null else AssociatedPrinter(mac, displayName?.toString() ?: mac, id)
    }
}
