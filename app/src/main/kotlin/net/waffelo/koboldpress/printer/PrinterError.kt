package net.waffelo.koboldpress.printer

import net.waffelo.koboldpress.bluetooth.transport.BluetoothDisabledException
import net.waffelo.koboldpress.bluetooth.transport.BluetoothPermissionException
import net.waffelo.koboldpress.bluetooth.transport.PrinterDisconnectedException
import net.waffelo.koboldpress.bluetooth.transport.PrinterUnreachableException
import net.waffelo.koboldpress.protocol.PrinterConnectionException
import net.waffelo.koboldpress.protocol.PrinterTimeoutException

/** Maps anything the transport or protocol layer throws to something the UI can explain. */
fun Throwable.toPrinterError(): PrinterError =
    when (this) {
        is BluetoothPermissionException, is SecurityException -> {
            PrinterError.PermissionMissing
        }

        is BluetoothDisabledException -> {
            PrinterError.BluetoothOff
        }

        is PrinterUnreachableException -> {
            PrinterError.Unreachable
        }

        is PrinterTimeoutException -> {
            PrinterError.Timeout
        }

        is PrinterDisconnectedException -> {
            PrinterError.Dropped
        }

        is PrinterConnectionException -> {
            cause?.toPrinterError()?.takeIf { it != PrinterError.Unknown }
                ?: PrinterError.Dropped
        }

        is IllegalArgumentException -> {
            PrinterError.Unreachable
        }

        // malformed saved MAC
        else -> {
            PrinterError.Unknown
        }
    }
