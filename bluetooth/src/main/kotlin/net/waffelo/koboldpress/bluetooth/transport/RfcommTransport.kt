package net.waffelo.koboldpress.bluetooth.transport

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import androidx.annotation.RequiresPermission
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import net.waffelo.koboldpress.protocol.PrinterTransport
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.lang.reflect.InvocationTargetException
import java.util.UUID

/**
 * Bluetooth Classic RFCOMM (SPP) link to a Canon Zoemini 2 / Ivy 2. The printer takes one connection at a time.
 *
 * Connect order: the standard insecure SPP service-record lookup first, then the reflection fallback
 * `createInsecureRfcommSocket(1)` (fixed RFCOMM channel 1, which is how the official app connects).
 * Discovery is not cancelled here: that needs `BLUETOOTH_SCAN`, which the app does not hold (pairing and
 * discovery go through CompanionDeviceManager), so no discovery of ours can be running.
 *
 * Needs `BLUETOOTH_CONNECT`. [adapter] is used only to check that Bluetooth is on (no permission needed);
 * pass null if the device has no adapter (reported as [BluetoothDisabledException]).
 *
 * See [StreamTransport] for the lifecycle, the single-collector `incoming()` contract and cancellation.
 */
class RfcommTransport(
    private val device: BluetoothDevice,
    adapter: BluetoothAdapter?,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PrinterTransport {
    private val delegate =
        StreamTransport(
            openers =
                listOf(
                    SocketOpener { AndroidSocket(createSpp()) },
                    SocketOpener { AndroidSocket(createViaReflection()) },
                ),
            io = ioDispatcher,
            isBluetoothEnabled = { adapter?.isEnabled == true },
        )

    @RequiresPermission(Manifest.permission.BLUETOOTH_CONNECT)
    override suspend fun connect() = delegate.connect()

    override suspend fun write(bytes: ByteArray) = delegate.write(bytes)

    override fun incoming(): Flow<ByteArray> = delegate.incoming()

    override suspend fun close() = delegate.close()

    @SuppressLint("MissingPermission") // connect() is annotated; a missing grant surfaces as SecurityException
    private fun createSpp(): BluetoothSocket = device.createInsecureRfcommSocketToServiceRecord(SPP_UUID)

    /**
     * Hidden API `BluetoothDevice.createInsecureRfcommSocket(int channel)`. Isolated here; any reflection
     * problem is reported as [IOException] so the caller treats it as "this opener failed".
     */
    @SuppressLint("DiscouragedPrivateApi", "SoonBlockedPrivateApi")
    private fun createViaReflection(): BluetoothSocket =
        try {
            val method =
                BluetoothDevice::class.java.getMethod(
                    "createInsecureRfcommSocket",
                    Int::class.javaPrimitiveType,
                )
            method.invoke(device, RFCOMM_CHANNEL) as BluetoothSocket
        } catch (e: InvocationTargetException) {
            // Permission problems must reach the core as SecurityException; anything else is an IO failure.
            throw if (e.targetException is SecurityException) {
                SecurityException(e.targetException.message, e)
            } else {
                IOException("RFCOMM reflection fallback failed", e)
            }
        } catch (e: ReflectiveOperationException) {
            throw IOException("RFCOMM reflection fallback unavailable", e)
        } catch (e: ClassCastException) {
            throw IOException("RFCOMM reflection fallback returned an unexpected type", e)
        }

    private class AndroidSocket(
        private val socket: BluetoothSocket,
    ) : ByteSocket {
        override fun connect() = socket.connect()

        override val inputStream: InputStream get() = socket.inputStream
        override val outputStream: OutputStream get() = socket.outputStream

        override fun close() {
            try {
                socket.close()
            } catch (_: IOException) {
                // already closed / nothing to do
            }
        }
    }

    companion object {
        /** Standard Serial Port Profile UUID. */
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val RFCOMM_CHANNEL = 1
    }
}
