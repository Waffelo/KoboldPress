package net.waffelo.koboldpress.bluetooth.transport

/** Base type of every failure raised by the Bluetooth transport. Messages are for logs, not for the UI. */
sealed class BluetoothTransportException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * The RFCOMM connection could not be established. Android reports the same failure when the printer is off,
 * out of range, or already connected to another device (for example the Canon app), so the cause is neutral.
 */
class PrinterUnreachableException(
    cause: Throwable? = null,
) : BluetoothTransportException("Printer off, out of range, or connected to another device", cause)

/** `BLUETOOTH_CONNECT` is not granted (or was revoked). */
class BluetoothPermissionException(
    cause: Throwable? = null,
) : BluetoothTransportException("Bluetooth connect permission not granted", cause)

/** The Bluetooth adapter is turned off or missing. */
class BluetoothDisabledException : BluetoothTransportException("Bluetooth is turned off or unavailable")

/** An established link broke while reading or writing (the printer drops the link about 20 s after a print). */
class PrinterDisconnectedException(
    cause: Throwable? = null,
) : BluetoothTransportException("Printer connection lost", cause)
