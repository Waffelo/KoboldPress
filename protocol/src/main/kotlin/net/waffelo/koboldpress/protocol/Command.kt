// The literals below are the protocol's own command codes (protocol.md §3).
@file:Suppress("MagicNumber")

package net.waffelo.koboldpress.protocol

/**
 * Command codes (frame bytes 5–6), protocol.md §3. Codes this module does not know decode to [Unknown].
 *
 * Firmware-update codes `0x0201`–`0x0203` are deliberately absent: they only ever appear as [Unknown] in
 * printer responses and can never be sent (see [Frame]).
 */
sealed class Command(
    val code: Int,
    /** Name used in protocol.md and in the protocol log. */
    val protocolName: String,
) {
    data object StartSession : Command(0x0000, "START_SESSION")

    data object Status : Command(0x0101, "STATUS")

    data object GetInfo : Command(0x0102, "GET_INFO")

    data object Setting : Command(0x0103, "SETTING")

    data object PrintReady : Command(0x0301, "PRINT_READY")

    /** Sent by the printer on its own once the whole image has been received. */
    data object PrintReceiveDataAck : Command(0x0302, "PRINT_RECEIVE_DATA_ACK")

    data object Reboot : Command(0xFFFF, "REBOOT")

    data class Unknown(
        val rawCode: Int,
    ) : Command(rawCode, "0x%04X".format(rawCode))

    companion object {
        private val known by lazy {
            listOf(
                StartSession,
                Status,
                GetInfo,
                Setting,
                PrintReady,
                PrintReceiveDataAck,
                Reboot,
            ).associateBy { it.code }
        }

        /** The command for [code]; never throws. */
        fun of(code: Int): Command = known[code] ?: Unknown(code)
    }
}

/**
 * Builders for every command frame the host may send. Byte-for-byte identical to m4mmon/canon_zoemini2's
 * `build_command` / `print_ready_command` (checked by the golden tests).
 */
object CommandFrames {
    /** Auto power-off delays the printer accepts, in minutes. */
    val AUTO_OFF_CHOICES: List<Int> = listOf(3, 5, 10)

    private const val DEVICE_TYPE = 0x0001
    private const val DEVICE_CODE = 0x20
    private const val SESSION_DEVICE_TYPE = 0xFFFF
    private const val SESSION_DEVICE_CODE = 0xFF
    private const val READ = 0
    private const val WRITE = 1
    private const val PRINT_READY_TRAILER: Byte = 0x01

    /** START_SESSION: the only command with device type `FF FF` and device code `FF`. */
    fun startSession(): Frame =
        Frame(FrameKind.COMMAND, SESSION_DEVICE_TYPE, SESSION_DEVICE_CODE, Command.StartSession.code, READ)

    /** STATUS: battery, queue state, flags and print progress. */
    fun status(): Frame = command(Command.Status)

    /** GET_INFO: Bluetooth address, serial number, model. */
    fun getInfo(): Frame = command(Command.GetInfo)

    /** SETTING read. */
    fun readSettings(): Frame = command(Command.Setting)

    /**
     * SETTING write of the auto power-off delay.
     *
     * @throws IllegalArgumentException unless [minutes] is one of [AUTO_OFF_CHOICES].
     */
    fun writeAutoOff(minutes: Int): Frame {
        require(minutes in AUTO_OFF_CHOICES) { "unsupported auto-off delay $minutes min (choices: $AUTO_OFF_CHOICES)" }
        return command(Command.Setting, WRITE, byteArrayOf(minutes.toByte()))
    }

    /** PRINT_READY: announces a JPEG of [jpegSize] bytes, followed by the uncertain `01 01` bytes. */
    fun printReady(jpegSize: UInt): Frame {
        val size = jpegSize.toLong() // unsigned 0..4294967295, widened so the shifts read naturally
        val payload =
            byteArrayOf(
                (size shr 24).toByte(),
                (size shr 16).toByte(),
                (size shr 8).toByte(),
                size.toByte(),
                PRINT_READY_TRAILER,
                PRINT_READY_TRAILER,
            )
        return command(Command.PrintReady, READ, payload)
    }

    /** REBOOT: `43 0F 00 01 20 FF FF 01 01 00 …` (protocol.md §3.7). */
    fun reboot(): Frame = command(Command.Reboot, WRITE, byteArrayOf(1))

    private fun command(
        command: Command,
        access: Int = READ,
        payload: ByteArray = ByteArray(0),
    ): Frame = Frame(FrameKind.COMMAND, DEVICE_TYPE, DEVICE_CODE, command.code, access, payload)
}
