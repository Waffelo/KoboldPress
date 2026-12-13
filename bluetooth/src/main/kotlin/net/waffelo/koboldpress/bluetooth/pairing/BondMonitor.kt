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
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

enum class BondState { None, Bonding, Bonded }

/** Bonds the Just Works SSP printer after association and exposes the bond state as a Flow. */
class BondMonitor(
    context: Context,
) {
    private val appContext = context.applicationContext

    /**
     * Emits the current bond state, then changes. If the device is not bonded, calls `createBond()`
     * once after the receiver is registered. Completes with an exception when bonding cannot start
     * (missing BLUETOOTH_CONNECT, no adapter, `createBond` false). The caller ends collection after
     * [BondState.Bonded], or when a [BondState.None] follows [BondState.Bonding] (user rejected).
     * Requires BLUETOOTH_CONNECT at runtime.
     */
    @RequiresPermission(Manifest.permission.BLUETOOTH_CONNECT)
    @SuppressLint("MissingPermission") // enforced for callers by @RequiresPermission; SecurityException handled below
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
                        trySend(
                            intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR).toBondState(),
                        )
                    }
                }
            // ACTION_BOND_STATE_CHANGED is sent by the Bluetooth system process, not by this app, so the
            // receiver must be exported; the device address is checked in onReceive.
            val filter = IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                // Context-registered receivers have no export flag before Android 13.
                appContext.registerReceiver(receiver, filter)
            }
            try {
                val state = device.bondState.toBondState()
                trySend(state)
                if (state == BondState.None && !device.createBond()) {
                    throw IllegalStateException("createBond() refused")
                }
            } catch (e: SecurityException) {
                appContext.unregisterReceiver(receiver)
                throw e
            }
            awaitClose { appContext.unregisterReceiver(receiver) }
        }

    private fun Int.toBondState(): BondState =
        when (this) {
            BluetoothDevice.BOND_BONDED -> BondState.Bonded
            BluetoothDevice.BOND_BONDING -> BondState.Bonding
            else -> BondState.None
        }

    private fun Intent.deviceExtra(): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
}
