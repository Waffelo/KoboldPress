package net.waffelo.koboldpress.printer

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Context
import net.waffelo.koboldpress.bluetooth.transport.RfcommTransport
import net.waffelo.koboldpress.protocol.FrameLogListener
import net.waffelo.koboldpress.protocol.PrinterTransport

fun createTransport(
    @Suppress("UNUSED_PARAMETER") context: Context,
    device: BluetoothDevice,
    adapter: BluetoothAdapter?,
): PrinterTransport = RfcommTransport(device, adapter)

val frameLog: FrameLogListener? = null
