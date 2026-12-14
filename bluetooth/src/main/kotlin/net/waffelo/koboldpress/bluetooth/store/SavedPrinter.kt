package net.waffelo.koboldpress.bluetooth.store

import kotlinx.serialization.Serializable

/** A printer the user has paired. [address] (upper-case MAC) is the identity. */
@Serializable
data class SavedPrinter(
    val address: String,
    val name: String,
    val nickname: String? = null,
    val associationId: Int? = null,
    val lastBatteryPercent: Int? = null,
    val lastFirmware: String? = null,
    val lastSeenEpochMs: Long? = null,
    /** Sheets left in the loaded pack, or null if the user does not keep count. */
    val sheetsLeft: Int? = null,
    /** How long this printer takes to print once sent, averaged over past prints. */
    val printSeconds: Float? = null,
    val stickerOffsetXmm: Float = 0f,
    val stickerOffsetYmm: Float = 0f,
) {
    /** Nickname when set, otherwise the advertised name. */
    val displayName: String get() = nickname?.takeIf { it.isNotBlank() } ?: name
}
