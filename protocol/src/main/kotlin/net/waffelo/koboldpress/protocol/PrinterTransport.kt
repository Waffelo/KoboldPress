package net.waffelo.koboldpress.protocol

import kotlinx.coroutines.flow.Flow

/** Byte-level link to a printer (Bluetooth RFCOMM on Android, a socket or fake elsewhere). */
interface PrinterTransport {
    suspend fun connect()

    suspend fun write(bytes: ByteArray)

    fun incoming(): Flow<ByteArray>

    suspend fun close()
}
