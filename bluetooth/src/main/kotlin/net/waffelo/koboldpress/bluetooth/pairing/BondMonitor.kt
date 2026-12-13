package net.waffelo.koboldpress.bluetooth.pairing

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.annotation.RequiresPermission
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

enum class BondState { None, Bonding, Bonded, Rejected }

/** Final outcome of [BondMonitor.ensureBonded]. */
sealed interface BondResult {
    data object Bonded : BondResult

    data object AlreadyBonded : BondResult

    /** The user declined, or Just Works pairing failed (Bonding then None). */
    data object Rejected : BondResult

    data object TimedOut : BondResult

    data class Failed(
        val reason: String,
    ) : BondResult
}

/** Pure transition rule: a drop from Bonding to None means the pairing failed or was declined. */
internal fun classifyBond(
    previous: Int,
    current: Int,
): BondState =
    when {
        current == BluetoothDevice.BOND_BONDED -> BondState.Bonded
        current == BluetoothDevice.BOND_BONDING -> BondState.Bonding
        previous == BluetoothDevice.BOND_BONDING -> BondState.Rejected
        else -> BondState.None
    }

/** Folds bond [states] into the final outcome, waiting at most [timeout]. */
internal suspend fun awaitBond(
    states: Flow<BondState>,
    timeout: Duration,
): BondResult {
    var first = true
    var result: BondResult = BondResult.TimedOut
    try {
        withTimeoutOrNull(timeout) {
            states.collect { state ->
                when (state) {
                    BondState.Bonded -> result = if (first) BondResult.AlreadyBonded else BondResult.Bonded
                    BondState.Rejected -> result = BondResult.Rejected
                    else -> Unit
                }
                first = false
            }
        }
    } catch (e: SecurityException) {
        result = BondResult.Failed(e.message ?: "BLUETOOTH_CONNECT denied")
    } catch (e: CancellationException) {
        throw e // a subclass of IllegalStateException
    } catch (e: IllegalStateException) {
        result = BondResult.Failed(e.message ?: "bonding failed")
    }
    return result
}

/** Bonds the Just Works SSP printer after association and exposes the bond state. */
class BondMonitor(
    context: Context,
) {
    private val appContext = context.applicationContext

    /**
     * App-facing API: makes sure the printer is bonded, starting a bond if needed, and waits at most
     * [timeout]. Never hangs. Requires BLUETOOTH_CONNECT at runtime.
     */
    @RequiresPermission(Manifest.permission.BLUETOOTH_CONNECT)
    @SuppressLint("MissingPermission") // enforced for callers by @RequiresPermission
    suspend fun ensureBonded(
        address: String,
        timeout: Duration = 60.seconds,
    ): BondResult = awaitBond(bond(address), timeout)

    /**
     * Emits the current bond state, then changes; calls `createBond()` once if not bonded. Terminates
     * itself after [BondState.Bonded] or [BondState.Rejected]. Errors with IllegalStateException when
     * bonding cannot start (no adapter, `createBond` false) or SecurityException (permission).
     * Requires BLUETOOTH_CONNECT at runtime.
     */
    @RequiresPermission(Manifest.permission.BLUETOOTH_CONNECT)
    @SuppressLint("MissingPermission") // enforced for callers by @RequiresPermission
    fun bond(address: String): Flow<BondState> =
        callbackFlow {
            val adapter =
                appContext.getSystemService(BluetoothManager::class.java)?.adapter
                    ?: throw IllegalStateException("no Bluetooth adapter")
            val device = adapter.getRemoteDevice(address.uppercase())
            val receiver =
                object : BroadcastReceiver() {
                    override fun onReceive(
                        context: Context,
                        intent: Intent,
                    ) {
                        val from = intent.deviceExtra() ?: return
                        if (!from.address.equals(device.address, ignoreCase = true)) return
                        val current = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)
                        val previous =
                            intent.getIntExtra(
                                BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE,
                                BluetoothDevice.ERROR,
                            )
                        val state = classifyBond(previous, current)
                        trySend(state)
                        if (state == BondState.Bonded || state == BondState.Rejected) close()
                    }
                }
            // ACTION_BOND_STATE_CHANGED is a protected system broadcast: it is delivered to receivers
            // registered NOT_EXPORTED as well. The device address is checked in onReceive.
            val filter = IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                // Context-registered receivers have no export flag before Android 13.
                appContext.registerReceiver(receiver, filter)
            }
            try {
                val state = classifyBond(BluetoothDevice.BOND_NONE, device.bondState)
                trySend(state)
                if (state == BondState.Bonded) {
                    close()
                } else if (state == BondState.None && !device.createBond()) {
                    throw IllegalStateException("createBond() refused")
                }
                awaitClose { }
            } finally {
                appContext.unregisterReceiver(receiver)
            }
        }

    private fun Intent.deviceExtra(): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
}
