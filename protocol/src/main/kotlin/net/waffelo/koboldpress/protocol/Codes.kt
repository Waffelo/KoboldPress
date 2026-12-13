// The literals below are the protocol's own code tables (protocol.md §3.2, §7).
@file:Suppress("MagicNumber")

package net.waffelo.koboldpress.protocol

/** When an [ErrorCode] can occur. */
enum class ErrorPhase {
    /** [ErrorCode.NoError]. */
    NONE,

    /** `0x1X`: the condition prevents a print from starting. */
    BEFORE_PRINT,

    /** `0x2X`: the error happened while printing. */
    DURING_PRINT,

    /** A code this module does not know. */
    UNKNOWN,
}

/**
 * Printer error code: byte 7 of a response and `p[2]` of STATUS (protocol.md §7).
 * A paper jam has no error code; it is [QueueStatus.PaperJam].
 */
sealed class ErrorCode(
    val code: Int,
    /** Name used in protocol.md and in the protocol log. */
    val protocolName: String,
    val phase: ErrorPhase,
) {
    data object NoError : ErrorCode(0x00, "NO_ERROR", ErrorPhase.NONE)

    data object Busy : ErrorCode(0x11, "BUSY", ErrorPhase.BEFORE_PRINT)

    data object HighTemperature : ErrorCode(0x12, "HIGH_TEMPERATURE", ErrorPhase.BEFORE_PRINT)

    data object LowTemperature : ErrorCode(0x13, "LOW_TEMPERATURE", ErrorPhase.BEFORE_PRINT)

    data object BatteryTooLow : ErrorCode(0x14, "BATTERY_TOO_LOW", ErrorPhase.BEFORE_PRINT)

    data object OpenCover : ErrorCode(0x15, "OPEN_COVER", ErrorPhase.BEFORE_PRINT)

    data object PaperEmpty : ErrorCode(0x16, "PAPER_EMPTY", ErrorPhase.BEFORE_PRINT)

    data object WrongSmartSheet : ErrorCode(0x17, "WRONG_SMART_SHEET", ErrorPhase.BEFORE_PRINT)

    data object PrintDataError : ErrorCode(0x21, "PRINT_DATA_ERROR", ErrorPhase.DURING_PRINT)

    data object PrintOpenCover : ErrorCode(0x22, "PRINT_OPEN_COVER", ErrorPhase.DURING_PRINT)

    data object PrintPaperEmpty : ErrorCode(0x23, "PRINT_PAPER_EMPTY", ErrorPhase.DURING_PRINT)

    data object PrintWrongSmartSheet : ErrorCode(0x24, "PRINT_WRONG_SMART_SHEET", ErrorPhase.DURING_PRINT)

    /** Camera-printers only (Zoemini S2 / Ivy Cliq 2). */
    data object CameraWriteError : ErrorCode(0x25, "CAMERA_WRITE_ERROR", ErrorPhase.DURING_PRINT)

    data class Unknown(
        val rawCode: Int,
    ) : ErrorCode(rawCode, "UNKNOWN_0x%02X".format(rawCode), ErrorPhase.UNKNOWN)

    companion object {
        private val known by lazy {
            listOf(
                NoError,
                Busy,
                HighTemperature,
                LowTemperature,
                BatteryTooLow,
                OpenCover,
                PaperEmpty,
                WrongSmartSheet,
                PrintDataError,
                PrintOpenCover,
                PrintPaperEmpty,
                PrintWrongSmartSheet,
                CameraWriteError,
            ).associateBy { it.code }
        }

        /** The error for [code]; never throws. */
        fun of(code: Int): ErrorCode = known[code] ?: Unknown(code)
    }
}

/** STATUS `p[3]`: the printer's job queue state (protocol.md §3.2.1). */
sealed class QueueStatus(
    val code: Int,
    /** Name used in protocol.md and in the protocol log. */
    val protocolName: String,
) {
    /** Idle; if a print was in progress, it is finished. */
    data object Ready : QueueStatus(0x00, "READY")

    /** Preparing a print; can also appear briefly after printing, before [Ready]. */
    data object PrintPreparation : QueueStatus(0x01, "PRINT_PREPARATION")

    data object PrintPrinting : QueueStatus(0x04, "PRINT_PRINTING")

    data object PaperJam : QueueStatus(0x10, "PAPER_JAM")

    /** See the error code. */
    data object TransientError : QueueStatus(0xF0, "TRANSIENT_ERROR")

    /** See the error code. */
    data object RecoverableError : QueueStatus(0xF1, "RECOVERABLE_ERROR")

    data class Unknown(
        val rawCode: Int,
    ) : QueueStatus(rawCode, "UNKNOWN_0x%02X".format(rawCode))

    companion object {
        private val known by lazy {
            listOf(
                Ready,
                PrintPreparation,
                PrintPrinting,
                PaperJam,
                TransientError,
                RecoverableError,
            ).associateBy { it.code }
        }

        /** The queue status for [code]; never throws. */
        fun of(code: Int): QueueStatus = known[code] ?: Unknown(code)
    }
}

/** One known bit of [QueueFlags] (protocol.md §3.2.2). */
enum class QueueFlag(
    val mask: Int,
) {
    COVER_OPEN(1 shl 0),
    NO_PAPER(1 shl 1),
    WRONG_PAPER(1 shl 2),

    /** The blue calibration Smart Sheet is being read (about 35 s after loading a pack). Do not print. */
    SCANNING_SMART_SHEET(1 shl 3),
    SMART_SHEET_ERROR(1 shl 4),
}

/**
 * STATUS `p[4–5]`: condition flags. An open cover or missing paper is reported only here, not as an error
 * code, while the printer is idle. Bits this module does not know are kept in [unknownBits].
 */
@JvmInline
value class QueueFlags(
    val raw: Int,
) {
    val isEmpty: Boolean get() = raw == 0
    val coverOpen: Boolean get() = QueueFlag.COVER_OPEN in this
    val noPaper: Boolean get() = QueueFlag.NO_PAPER in this
    val wrongPaper: Boolean get() = QueueFlag.WRONG_PAPER in this
    val scanningSmartSheet: Boolean get() = QueueFlag.SCANNING_SMART_SHEET in this
    val smartSheetError: Boolean get() = QueueFlag.SMART_SHEET_ERROR in this

    /** The known flags that are set. */
    val known: Set<QueueFlag> get() = QueueFlag.entries.filterTo(mutableSetOf()) { it in this }

    /** Set bits with no known meaning (never seen set on real printers so far). */
    val unknownBits: Int get() = QueueFlag.entries.fold(raw) { bits, flag -> bits and flag.mask.inv() }

    operator fun contains(flag: QueueFlag): Boolean = raw and flag.mask != 0
}
