package net.waffelo.koboldpress.protocol

import java.util.Objects

/** Which side sent a frame; given by its start code. */
@Suppress("MagicNumber") // the start codes themselves
enum class FrameKind(
    internal val startCode: Int,
) {
    /** Host → printer, starts with `43 0F`. */
    COMMAND(0x430F),

    /** Printer → host, starts with `43 F0`. */
    RESPONSE(0x43F0),
}

/** A frame did not have the expected 34-byte layout. */
class FrameFormatException(
    message: String,
) : IllegalArgumentException(message)

/**
 * One immutable 34-byte Zoemini 2 / Ivy 2 frame: an 8-byte header and a 26-byte payload, big-endian.
 *
 * | bytes | field |
 * |---|---|
 * | 0–1 | start code ([kind]) |
 * | 2–3 | [deviceType] |
 * | 4 | [deviceCode] (product code in responses) |
 * | 5–6 | [command] code |
 * | 7 | [status]: access (0 = read, 1 = write) in commands, error code in responses |
 * | 8–33 | payload, zero-padded |
 *
 * Firmware-update commands (`0x0201`–`0x0203`) can never exist as a [FrameKind.COMMAND] frame: constructing
 * or parsing one throws [IllegalArgumentException], so they cannot reach a printer through this module.
 *
 * Ported from m4mmon/canon_zoemini2 (`zoemini/protocol.py`, MIT); see its `protocol.md` §2.
 */
class Frame(
    val kind: FrameKind,
    val deviceType: Int,
    val deviceCode: Int,
    val command: Int,
    val status: Int,
    payload: ByteArray = ByteArray(0),
) {
    private val payload: ByteArray = payload.copyOf(PAYLOAD_LENGTH)

    init {
        require(payload.size <= PAYLOAD_LENGTH) { "payload of ${payload.size} bytes, $PAYLOAD_LENGTH at most" }
        require(deviceType in 0..UINT16_MAX) { "deviceType out of range: $deviceType" }
        require(deviceCode in 0..UINT8_MAX) { "deviceCode out of range: $deviceCode" }
        require(command in 0..UINT16_MAX) { "command out of range: $command" }
        require(status in 0..UINT8_MAX) { "status out of range: $status" }
        require(kind != FrameKind.COMMAND || command !in FIRMWARE_UPDATE_COMMANDS) {
            "firmware-update command 0x%04X must never be sent".format(command)
        }
    }

    /** A copy of the 26-byte payload. */
    fun payload(): ByteArray = payload.copyOf()

    /** Payload byte [index] (`p[index]` in protocol.md) as an unsigned value 0..255. */
    fun payloadByte(index: Int): Int = payload[index].toInt() and BYTE_MASK

    /** Big-endian unsigned 16-bit value at payload bytes [index] and [index] + 1. */
    fun payloadUShort(index: Int): Int = payloadByte(index) shl BYTE_BITS or payloadByte(index + 1)

    /** Big-endian unsigned 32-bit value at payload bytes [index] to [index] + 3. */
    fun payloadUInt(index: Int): Long =
        payloadUShort(index).toLong() shl UINT16_BITS or payloadUShort(index + 2).toLong()

    /** Payload bytes [from] until [until], clamped to the payload like a Python slice (empty if out of range). */
    internal fun payloadSlice(
        from: Int,
        until: Int,
    ): ByteArray {
        val start = from.coerceIn(0, PAYLOAD_LENGTH)
        return payload.copyOfRange(start, until.coerceIn(start, PAYLOAD_LENGTH))
    }

    /** The 34 bytes to put on the wire. */
    fun toBytes(): ByteArray {
        val out = ByteArray(LENGTH)
        out.putUShort(START_CODE_AT, kind.startCode)
        out.putUShort(DEVICE_TYPE_AT, deviceType)
        out[DEVICE_CODE_AT] = deviceCode.toByte()
        out.putUShort(COMMAND_AT, command)
        out[STATUS_AT] = status.toByte()
        payload.copyInto(out, HEADER_LENGTH)
        return out
    }

    override fun equals(other: Any?): Boolean =
        other is Frame &&
            kind == other.kind &&
            deviceType == other.deviceType &&
            deviceCode == other.deviceCode &&
            command == other.command &&
            status == other.status &&
            payload.contentEquals(other.payload)

    override fun hashCode(): Int =
        Objects.hash(kind, deviceType, deviceCode, command, status, payload.contentHashCode())

    override fun toString(): String = "Frame(${toBytes().toHex()})"

    companion object {
        /** Every frame is exactly this long. */
        const val LENGTH = 34

        /** Header bytes before the payload. */
        const val HEADER_LENGTH = 8

        /** Payload length. */
        const val PAYLOAD_LENGTH = LENGTH - HEADER_LENGTH

        /** Firmware-update command codes. Never sent (CLAUDE.md A3). */
        val FIRMWARE_UPDATE_COMMANDS: IntRange = 0x0201..0x0203

        private const val BYTE_MASK = 0xFF
        private const val BYTE_BITS = 8
        private const val UINT16_BITS = 16
        private const val UINT8_MAX = 0xFF
        private const val UINT16_MAX = 0xFFFF
        private const val START_CODE_AT = 0
        private const val DEVICE_TYPE_AT = 2
        private const val DEVICE_CODE_AT = 4
        private const val COMMAND_AT = 5
        private const val STATUS_AT = 7

        /**
         * Parses exactly [LENGTH] bytes.
         *
         * @throws FrameFormatException on a wrong length or start code.
         * @throws IllegalArgumentException for a firmware-update command frame.
         */
        fun parse(bytes: ByteArray): Frame {
            if (bytes.size != LENGTH) throw FrameFormatException("frame of ${bytes.size} bytes, $LENGTH expected")
            val start = bytes.uShortAt(START_CODE_AT)
            val kind =
                FrameKind.entries.firstOrNull { it.startCode == start }
                    ?: throw FrameFormatException("unknown start code %04X".format(start))
            return Frame(
                kind = kind,
                deviceType = bytes.uShortAt(DEVICE_TYPE_AT),
                deviceCode = bytes[DEVICE_CODE_AT].toInt() and BYTE_MASK,
                command = bytes.uShortAt(COMMAND_AT),
                status = bytes[STATUS_AT].toInt() and BYTE_MASK,
                payload = bytes.copyOfRange(HEADER_LENGTH, LENGTH),
            )
        }

        private fun ByteArray.uShortAt(i: Int): Int =
            (this[i].toInt() and BYTE_MASK) shl BYTE_BITS or (this[i + 1].toInt() and BYTE_MASK)

        private fun ByteArray.putUShort(
            i: Int,
            value: Int,
        ) {
            this[i] = (value shr BYTE_BITS).toByte()
            this[i + 1] = value.toByte()
        }
    }
}

/** Lower-case hex bytes separated by spaces, e.g. `43 f0 00`. */
fun ByteArray.toHex(): String = joinToString(" ") { "%02x".format(it) }
