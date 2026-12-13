package net.waffelo.koboldpress.printer

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Context
import net.waffelo.koboldpress.bluetooth.transport.RfcommTransport
import net.waffelo.koboldpress.protocol.PrinterTransport
import java.io.File

/**
 * Debug builds print to an in-memory printer while the file `files/fake_printer` exists:
 * `adb shell run-as net.waffelo.koboldpress touch files/fake_printer` (remove it to go back).
 */
fun createTransport(
    context: Context,
    device: BluetoothDevice,
    adapter: BluetoothAdapter?,
): PrinterTransport =
    if (File(context.filesDir, "fake_printer").exists()) {
        FakePrinterTransport()
    } else {
        RfcommTransport(device, adapter)
    }
