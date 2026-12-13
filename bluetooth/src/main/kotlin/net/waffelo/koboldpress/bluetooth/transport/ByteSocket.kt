package net.waffelo.koboldpress.bluetooth.transport

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Minimal view of a connected-or-connectable byte socket, so the transport logic is testable on the JVM. */
internal interface ByteSocket {
    /** Blocks until connected. [close] from another thread must make it fail with [IOException]. */
    @Throws(IOException::class)
    fun connect()

    val inputStream: InputStream
    val outputStream: OutputStream

    /** Idempotent; must unblock a pending [connect] or read. */
    fun close()
}

/**
 * Creates a not-yet-connected [ByteSocket]. May throw [IOException] (creation failed, try the next opener)
 * or [SecurityException] (permission missing).
 */
internal fun interface SocketOpener {
    @Throws(IOException::class)
    fun open(): ByteSocket
}
