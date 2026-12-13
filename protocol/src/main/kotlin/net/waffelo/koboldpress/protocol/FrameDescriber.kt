package net.waffelo.koboldpress.protocol

/** Direction of a frame on the link, as seen from the host. */
enum class Direction(
    val arrow: String,
) {
    SENT("→"),
    RECEIVED("←"),
}

/**
 * One-line English descriptions of frames for the developer protocol log (spec §10.5), for example
 * `STATUS ← READY, battery 100 % (charging), flags none, progress 0 %`.
 *
 * This is diagnostic text for bug reports, not localised UI text. It never contains image data.
 */
object FrameDescriber {
    fun describe(
        frame: Frame,
        direction: Direction,
    ): String {
        val command = Command.of(frame.command)
        val details =
            when (frame.kind) {
                FrameKind.COMMAND -> describeCommand(command, frame)
                FrameKind.RESPONSE -> describeResponse(command, frame)
            }
        val head = "${command.protocolName} ${direction.arrow}"
        return if (details.isEmpty()) head else "$head $details"
    }

    private fun describeCommand(
        command: Command,
        frame: Frame,
    ): String =
        when (command) {
            Command.Setting -> if (frame.status == 1) "write auto-off ${frame.payloadByte(0)} min" else "read"
            Command.PrintReady -> "JPEG ${printReadySize(frame)} bytes"
            Command.StartSession, Command.Status, Command.GetInfo, Command.Reboot -> ""
            Command.PrintReceiveDataAck, is Command.Unknown -> payload(frame)
        }

    private fun describeResponse(
        command: Command,
        frame: Frame,
    ): String {
        val body =
            when (command) {
                Command.StartSession -> session(SessionInfo.decode(frame))
                Command.Status, Command.PrintReady, Command.PrintReceiveDataAck -> status(PrinterStatus.decode(frame))
                Command.GetInfo -> info(DeviceInfo.decode(frame))
                Command.Setting -> settings(PrinterSettings.decode(frame))
                Command.Reboot, is Command.Unknown -> payload(frame)
            }
        val refused = if (frame.status != 0) "refused ${ErrorCode.of(frame.status).protocolName}" else null
        return listOfNotNull(refused, body).joinToString(", ")
    }

    private fun power(power: PowerState): String =
        "battery ${power.batteryPercent} %" + if (power.charging) " (charging)" else ""

    private fun session(info: SessionInfo): String = "${power(info.power)}, MTU ${info.mtu}"

    private fun status(status: PrinterStatus): String =
        listOfNotNull(
            status.queueStatus.protocolName,
            power(status.power),
            status.error.takeIf { it != ErrorCode.NoError }?.let { "error ${it.protocolName}" },
            "flags ${flags(status.flags)}",
            "progress ${status.progress} %",
        ).joinToString(", ")

    private fun flags(flags: QueueFlags): String {
        if (flags.isEmpty) return "none"
        val names = QueueFlag.entries.filter { it in flags }.map { it.name }
        val unknown = flags.unknownBits.takeIf { it != 0 }?.let { "0x%04X".format(it) }
        return (names + listOfNotNull(unknown)).joinToString("|")
    }

    private fun info(info: DeviceInfo): String =
        "${info.model}, serial ${info.serial}, address ${info.btAddress}, product 0x%02X".format(info.productCode)

    private fun settings(settings: PrinterSettings): String =
        "auto-off ${settings.autoOffMinutes} min, firmware ${settings.firmware}, TMD ${settings.tmdVersion}, " +
            "${settings.photosPrinted} photos printed"

    private fun payload(frame: Frame): String {
        val bytes = frame.payload()
        val used = bytes.indexOfLast { it != 0.toByte() } + 1
        return if (used == 0) "payload all zero" else "payload ${bytes.copyOf(used).toHex()}"
    }

    private fun printReadySize(frame: Frame): Long =
        (frame.payloadUShort(0).toLong() shl 16) or frame.payloadUShort(2).toLong()
}
