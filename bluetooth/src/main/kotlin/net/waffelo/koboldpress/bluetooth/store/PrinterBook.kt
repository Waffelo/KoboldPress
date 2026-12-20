package net.waffelo.koboldpress.bluetooth.store

import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray

/** Pure, immutable list-of-printers state with the store rules. No Android or DataStore here. */
data class PrinterBook(
    val printers: List<SavedPrinter> = emptyList(),
    val defaultAddress: String? = null,
) {
    val defaultPrinter: SavedPrinter?
        get() = printers.firstOrNull { it.address == defaultAddress }

    /** Insert or replace by address (keeps list position). The first printer becomes default. */
    fun upsert(printer: SavedPrinter): PrinterBook {
        val normalized = printer.copy(address = normalizeAddress(printer.address))
        val index = printers.indexOfFirst { it.address == normalized.address }
        val list =
            if (index >= 0) {
                printers.toMutableList().also { it[index] = normalized }
            } else {
                printers + normalized
            }
        val default = if (defaultPrinter == null) list.first().address else defaultAddress
        return PrinterBook(list, default)
    }

    /** Remove by address; if it was the default, the first remaining printer becomes default. */
    fun remove(address: String): PrinterBook {
        val key = normalizeAddress(address)
        val list = printers.filterNot { it.address == key }
        val default =
            if (defaultAddress == key ||
                defaultPrinter == null
            ) {
                list.firstOrNull()?.address
            } else {
                defaultAddress
            }
        return PrinterBook(list, default)
    }

    /** Set the default; ignored when the address is not saved. */
    fun setDefault(address: String): PrinterBook {
        val key = normalizeAddress(address)
        return if (printers.any { it.address == key }) copy(defaultAddress = key) else this
    }

    /** Sets the nickname; a blank one clears it. */
    fun rename(
        address: String,
        nickname: String,
    ): PrinterBook = change(address) { it.copy(nickname = nickname.trim().ifEmpty { null }) }

    /** Update the last-seen telemetry of a saved printer; null values keep the old ones. */
    fun updateLastSeen(
        address: String,
        battery: Int?,
        firmware: String?,
        epochMs: Long,
    ): PrinterBook {
        val key = normalizeAddress(address)
        return copy(
            printers =
                printers.map {
                    if (it.address != key) {
                        it
                    } else {
                        it.copy(
                            lastBatteryPercent = battery ?: it.lastBatteryPercent,
                            lastFirmware = firmware ?: it.lastFirmware,
                            lastSeenEpochMs = epochMs,
                        )
                    }
                },
        )
    }

    /** Sets the sticker calibration offset in mm. */
    fun setStickerOffset(
        address: String,
        x: Float,
        y: Float,
    ): PrinterBook = change(address) { it.copy(stickerOffsetXmm = x, stickerOffsetYmm = y) }

    /** The user loaded a pack of [sheets], or stopped counting (null). */
    fun setSheets(
        address: String,
        sheets: Int?,
    ): PrinterBook = change(address) { it.copy(sheetsLeft = sheets?.coerceAtLeast(0)) }

    /** One print came out. */
    fun useSheet(address: String): PrinterBook =
        change(address) { it.copy(sheetsLeft = it.sheetsLeft?.let { left -> maxOf(left - 1, 0) }) }

    /** A print took [seconds]; recent ones weigh more. */
    fun timed(
        address: String,
        seconds: Float,
    ): PrinterBook =
        change(address) {
            it.copy(printSeconds = it.printSeconds?.let { old -> old + (seconds - old) * NEW_SHARE } ?: seconds)
        }

    /** The printer says it has no paper; an uncounted printer stays uncounted. */
    fun paperEmpty(address: String): PrinterBook = change(address) { it.copy(sheetsLeft = it.sheetsLeft?.let { 0 }) }

    private fun change(
        address: String,
        edit: (SavedPrinter) -> SavedPrinter,
    ): PrinterBook {
        val key = normalizeAddress(address)
        return copy(printers = printers.map { if (it.address == key) edit(it) else it })
    }

    companion object {
        private const val NEW_SHARE = 0.3f
        private val json =
            Json {
                ignoreUnknownKeys = true
                coerceInputValues = true
            }

        fun normalizeAddress(address: String): String = address.trim().uppercase()

        fun encodePrinters(printers: List<SavedPrinter>): String =
            json.encodeToString(ListSerializer(SavedPrinter.serializer()), printers)

        /**
         * Element-tolerant decode: bad elements are skipped. Returns null when the text is not a JSON
         * array at all (callers must then not overwrite it); null/blank text is an empty list.
         */
        fun parsePrinters(text: String?): List<SavedPrinter>? {
            if (text.isNullOrBlank()) return emptyList()
            val array =
                try {
                    json.parseToJsonElement(text) as? JsonArray
                } catch (_: SerializationException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                }
            return array?.mapNotNull { element ->
                try {
                    json.decodeFromJsonElement(SavedPrinter.serializer(), element)
                } catch (_: SerializationException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
        }

        /** Lenient decode for reading: unparseable input yields an empty list. */
        fun decodePrinters(text: String?): List<SavedPrinter> = parsePrinters(text).orEmpty()
    }
}
