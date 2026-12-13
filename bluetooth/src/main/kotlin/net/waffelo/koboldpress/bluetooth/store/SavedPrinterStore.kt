package net.waffelo.koboldpress.bluetooth.store

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Persists [PrinterBook] in a Preferences DataStore (JSON list + default address). */
class SavedPrinterStore(
    private val dataStore: DataStore<Preferences>,
) {
    private val book: Flow<PrinterBook> =
        dataStore.data
            .map { PrinterBook(PrinterBook.decodePrinters(it[PRINTERS]), it[DEFAULT]) }
            .distinctUntilChanged()

    val printers: Flow<List<SavedPrinter>> = book.map { it.printers }.distinctUntilChanged()

    val defaultPrinter: Flow<SavedPrinter?> = book.map { it.defaultPrinter }.distinctUntilChanged()

    suspend fun upsert(printer: SavedPrinter) = update { it.upsert(printer) }

    suspend fun remove(address: String) = update { it.remove(address) }

    suspend fun setDefault(address: String) = update { it.setDefault(address) }

    suspend fun updateLastSeen(
        address: String,
        battery: Int?,
        firmware: String?,
        epochMs: Long,
    ) = update { it.updateLastSeen(address, battery, firmware, epochMs) }

    private suspend fun update(transform: (PrinterBook) -> PrinterBook) {
        dataStore.edit { prefs ->
            val current = PrinterBook(PrinterBook.decodePrinters(prefs[PRINTERS]), prefs[DEFAULT])
            val next = transform(current)
            prefs[PRINTERS] = PrinterBook.encodePrinters(next.printers)
            val default = next.defaultAddress
            if (default == null) prefs.remove(DEFAULT) else prefs[DEFAULT] = default
        }
    }

    private companion object {
        val PRINTERS = stringPreferencesKey("printers_json")
        val DEFAULT = stringPreferencesKey("default_address")
    }
}
