package net.waffelo.koboldpress.bluetooth.store

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

/** Persists [PrinterBook] in a Preferences DataStore (JSON list + default address). */
@Suppress("TooManyFunctions") // one per PrinterBook change
class SavedPrinterStore(
    private val dataStore: DataStore<Preferences>,
) {
    private val book: Flow<PrinterBook> =
        dataStore.data
            .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
            .map { PrinterBook(PrinterBook.decodePrinters(it[PRINTERS]), it[DEFAULT]) }
            .distinctUntilChanged()

    val printers: Flow<List<SavedPrinter>> = book.map { it.printers }.distinctUntilChanged()

    val defaultPrinter: Flow<SavedPrinter?> = book.map { it.defaultPrinter }.distinctUntilChanged()

    suspend fun upsert(printer: SavedPrinter) = update { it.upsert(printer) }

    suspend fun remove(address: String) = update { it.remove(address) }

    suspend fun setDefault(address: String) = update { it.setDefault(address) }

    suspend fun rename(
        address: String,
        nickname: String,
    ) = update { it.rename(address, nickname) }

    suspend fun updateLastSeen(
        address: String,
        battery: Int?,
        firmware: String?,
        epochMs: Long,
    ) = update { it.updateLastSeen(address, battery, firmware, epochMs) }

    suspend fun setStickerOffset(
        address: String,
        x: Float,
        y: Float,
    ) = update { it.setStickerOffset(address, x, y) }

    suspend fun setSheets(
        address: String,
        sheets: Int?,
    ) = update { it.setSheets(address, sheets) }

    suspend fun useSheet(address: String) = update { it.useSheet(address) }

    suspend fun timed(
        address: String,
        seconds: Float,
    ) = update { it.timed(address, seconds) }

    suspend fun paperEmpty(address: String) = update { it.paperEmpty(address) }

    /** Wipes every saved printer; the way out when [update] refuses an unparseable stored list. */
    suspend fun reset() {
        dataStore.edit { it.clear() }
    }

    private suspend fun update(transform: (PrinterBook) -> PrinterBook) {
        dataStore.edit { prefs ->
            val stored =
                PrinterBook.parsePrinters(prefs[PRINTERS])
                    ?: error("stored printer list is not a JSON array; refusing to overwrite it")
            val current = PrinterBook(stored, prefs[DEFAULT])
            val next = transform(current)
            prefs[PRINTERS] = PrinterBook.encodePrinters(next.printers)
            val default = next.defaultAddress
            if (default == null) prefs.remove(DEFAULT) else prefs[DEFAULT] = default
        }
    }

    companion object {
        private val PRINTERS = stringPreferencesKey("printers_json")
        private val DEFAULT = stringPreferencesKey("default_address")

        /**
         * Creates the store over `printers.preferences_pb` in app files. A DataStore file must have only
         * one active instance per process: call this once (application-level singleton).
         */
        fun create(
            context: Context,
            scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        ): SavedPrinterStore =
            SavedPrinterStore(
                PreferenceDataStoreFactory.create(
                    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
                    scope = scope,
                    produceFile = { context.applicationContext.preferencesDataStoreFile("printers") },
                ),
            )
    }
}
