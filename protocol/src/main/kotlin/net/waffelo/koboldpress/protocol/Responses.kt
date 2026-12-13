package net.waffelo.koboldpress.protocol

// Response decoders, ported from m4mmon/canon_zoemini2 (`zoemini/protocol.py`, MIT); protocol.md §3.
// Decoders never throw: any 34-byte response decodes, unknown codes become `Unknown` values.

/**
 * The 16-bit power word shared by START_SESSION (`p[1–2]`) and STATUS (`p[0–1]`).
 *
 * @property batteryPercent bits 0–6.
 * @property charging bit 7: on mains power / charging.
 * @property rawVoltage bits 8–15: battery voltage in an unknown raw unit (uncertain).
 */
data class PowerState(
    val batteryPercent: Int,
    val charging: Boolean,
    val rawVoltage: Int,
) {
    companion object {
        private const val BATTERY_MASK = 0x7F
        private const val CHARGING_BIT = 7
        private const val VOLTAGE_SHIFT = 8

        /** Decodes the big-endian power [word]. */
        fun fromWord(word: Int): PowerState =
            PowerState(
                batteryPercent = word and BATTERY_MASK,
                charging = (word shr CHARGING_BIT) and 1 == 1,
                rawVoltage = (word shr VOLTAGE_SHIFT) and 0xFF,
            )
    }
}

/**
 * START_SESSION response.
 *
 * @property mtu maximum image chunk size; the Zoemini 2 returns `0xFFFF` (presumably "no limit").
 * @property unknown0 `p[0]`, `0x01` on all units seen (maybe a protocol version).
 * @property headerError frame byte 7. Not treated as a failure for queries (m4mmon does not check it either).
 */
data class SessionInfo(
    val power: PowerState,
    val mtu: Int,
    val unknown0: Int,
    val headerError: ErrorCode = ErrorCode.NoError,
) {
    companion object {
        private const val POWER = 1
        private const val MTU = 3

        fun decode(frame: Frame): SessionInfo =
            SessionInfo(
                power = PowerState.fromWord(frame.payloadUShort(POWER)),
                mtu = frame.payloadUShort(MTU),
                unknown0 = frame.payloadByte(0),
                headerError = ErrorCode.of(frame.status),
            )
    }
}

/** Why the printer cannot start a print, in the order m4mmon's `blocking_reason()` checks them. */
sealed interface BlockingReason {
    data object CoverOpen : BlockingReason

    data object OutOfPaper : BlockingReason

    data object SmartSheetError : BlockingReason

    data object WrongPaper : BlockingReason

    /** A non-zero error code. */
    data class Error(
        val code: ErrorCode,
    ) : BlockingReason

    /** The queue is not [QueueStatus.Ready]. */
    data class Busy(
        val queueStatus: QueueStatus,
    ) : BlockingReason
}

/** Paper condition summarised from a [PrinterStatus], for the status screen. */
enum class PaperState {
    OK,
    EMPTY,
    WRONG,
    JAMMED,

    /** The blue Smart Sheet of a new pack is being read (about 35 s). */
    CALIBRATING,
    SMART_SHEET_ERROR,
}

/**
 * STATUS response (also the payload layout of the PRINT_READY and PRINT_RECEIVE_DATA_ACK responses).
 *
 * @property error `p[2]`.
 * @property queueStatus `p[3]`.
 * @property flags `p[4–5]`.
 * @property progress `p[6]`, signed, in %: 25, 50, 75, 100 during a print; stays 100 once back to READY.
 * @property headerError frame byte 7. Not treated as a failure for queries (m4mmon does not check it either).
 */
data class PrinterStatus(
    val power: PowerState,
    val error: ErrorCode,
    val queueStatus: QueueStatus,
    val flags: QueueFlags,
    val progress: Int,
    val headerError: ErrorCode = ErrorCode.NoError,
) {
    /**
     * The first condition preventing a print, or `null`. Same checks and order as m4mmon's `blocking_reason()`;
     * it does not include calibration, see [isReadyToPrint].
     */
    fun blockingReason(): BlockingReason? =
        when {
            flags.coverOpen -> BlockingReason.CoverOpen
            flags.noPaper -> BlockingReason.OutOfPaper
            flags.smartSheetError -> BlockingReason.SmartSheetError
            flags.wrongPaper -> BlockingReason.WrongPaper
            error != ErrorCode.NoError -> BlockingReason.Error(error)
            queueStatus != QueueStatus.Ready -> BlockingReason.Busy(queueStatus)
            else -> null
        }

    /** Idle, no error, flags 0–4 clear and no Smart Sheet being read (protocol.md §4.1). */
    val isReadyToPrint: Boolean get() = blockingReason() == null && !flags.scanningSmartSheet

    val paperState: PaperState
        get() =
            when {
                queueStatus == QueueStatus.PaperJam -> {
                    PaperState.JAMMED
                }

                flags.noPaper || error == ErrorCode.PaperEmpty || error == ErrorCode.PrintPaperEmpty -> {
                    PaperState.EMPTY
                }

                flags.smartSheetError -> {
                    PaperState.SMART_SHEET_ERROR
                }

                flags.wrongPaper || error == ErrorCode.WrongSmartSheet || error == ErrorCode.PrintWrongSmartSheet -> {
                    PaperState.WRONG
                }

                flags.scanningSmartSheet -> {
                    PaperState.CALIBRATING
                }

                else -> {
                    PaperState.OK
                }
            }

    companion object {
        private const val ERROR = 2
        private const val QUEUE_STATUS = 3
        private const val FLAGS = 4
        private const val PROGRESS = 6

        fun decode(frame: Frame): PrinterStatus =
            PrinterStatus(
                power = PowerState.fromWord(frame.payloadUShort(0)),
                error = ErrorCode.of(frame.payloadByte(ERROR)),
                queueStatus = QueueStatus.of(frame.payloadByte(QUEUE_STATUS)),
                flags = QueueFlags(frame.payloadUShort(FLAGS)),
                progress = frame.payloadByte(PROGRESS).toByte().toInt(),
                headerError = ErrorCode.of(frame.status),
            )
    }
}

/** Body colour, from the 3rd character of the serial number (protocol.md §8.1). */
sealed interface BodyColour {
    data object BlackPinkRoseGold : BodyColour

    data object PearlWhite : BodyColour

    data object Blue : BodyColour

    data object RoseGoldAndWhite : BodyColour

    data object PearlWhiteAndSilver : BodyColour

    data object NavyAndWhite : BodyColour

    /** An unknown letter, or `null` if the serial is shorter than 3 characters. */
    data class Unknown(
        val letter: Char?,
    ) : BodyColour

    companion object {
        private const val COLOUR_INDEX = 2

        fun ofSerial(serial: String): BodyColour =
            when (val letter = serial.getOrNull(COLOUR_INDEX)) {
                'A' -> BlackPinkRoseGold
                'B' -> PearlWhite
                'C' -> Blue
                'D' -> RoseGoldAndWhite
                'E' -> PearlWhiteAndSilver
                'F' -> NavyAndWhite
                else -> Unknown(letter)
            }
    }
}

/**
 * GET_INFO response.
 *
 * @property productCode frame byte 4; the Zoemini 2 answers `0x21` (`0x20`–`0x22`: PV-223 family).
 * @property btAddress `AA:BB:CC:DD:EE:FF`, upper case.
 * @property model `PV223` on the units seen.
 * @property headerError frame byte 7. Not treated as a failure for queries (m4mmon does not check it either).
 */
data class DeviceInfo(
    val productCode: Int,
    val btAddress: String,
    val serial: String,
    val model: String,
    val headerError: ErrorCode = ErrorCode.NoError,
) {
    val bodyColour: BodyColour get() = BodyColour.ofSerial(serial)

    companion object {
        private const val ADDRESS_LENGTH = 6
        private const val SERIAL_LENGTH = 6
        private const val SERIAL = 7

        /** Lengths larger than the payload are clamped, like Python slicing. */
        fun decode(frame: Frame): DeviceInfo {
            val address = (0 until ADDRESS_LENGTH).joinToString(":") { "%02X".format(frame.payloadByte(it)) }
            val n = frame.payloadByte(SERIAL_LENGTH)
            val serial = frame.payloadSlice(SERIAL, SERIAL + n).decodeToString()
            val modelLengthAt = SERIAL + n
            val m = if (modelLengthAt < Frame.PAYLOAD_LENGTH) frame.payloadByte(modelLengthAt) else 0
            val model = frame.payloadSlice(modelLengthAt + 1, modelLengthAt + 1 + m).decodeToString()
            return DeviceInfo(frame.deviceCode, address, serial, model, ErrorCode.of(frame.status))
        }
    }
}

/**
 * SETTING response (to a read or a write; a write returns the settings with the new value applied).
 *
 * @property autoOffMinutes `p[0]`: auto power-off delay (3, 5 or 10).
 * @property firmware `p[1–3]` as `a.b.c`.
 * @property tmdVersion `p[5]` as `0.0.x`.
 * @property photosPrinted `p[6–7]`; calibration sheets are not counted.
 * @property colourId `p[8]`, `0` on the units seen; see [DeviceInfo.bodyColour] instead.
 * @property unknown4 `p[4]`, meaning unknown (`0x05` seen).
 * @property unknown9to10 `p[9–10]`, meaning unknown (grows slowly with use).
 * @property headerError frame byte 7. Not treated as a failure for queries (m4mmon does not check it either).
 */
data class PrinterSettings(
    val autoOffMinutes: Int,
    val firmware: String,
    val tmdVersion: String,
    val photosPrinted: Int,
    val colourId: Int,
    val unknown4: Int,
    val unknown9to10: Int,
    val headerError: ErrorCode = ErrorCode.NoError,
) {
    companion object {
        private const val TMD = 5
        private const val PHOTOS = 6
        private const val COLOUR = 8
        private const val UNKNOWN_4 = 4
        private const val UNKNOWN_9 = 9

        fun decode(frame: Frame): PrinterSettings =
            PrinterSettings(
                autoOffMinutes = frame.payloadByte(0),
                firmware = (1..3).joinToString(".") { frame.payloadByte(it).toString() },
                tmdVersion = "0.0.${frame.payloadByte(TMD)}",
                photosPrinted = frame.payloadUShort(PHOTOS),
                colourId = frame.payloadByte(COLOUR),
                unknown4 = frame.payloadByte(UNKNOWN_4),
                unknown9to10 = frame.payloadUShort(UNKNOWN_9),
                headerError = ErrorCode.of(frame.status),
            )
    }
}
