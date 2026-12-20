package net.waffelo.koboldpress.printer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import net.waffelo.koboldpress.protocol.Direction
import net.waffelo.koboldpress.protocol.Frame
import net.waffelo.koboldpress.protocol.FrameDescriber
import net.waffelo.koboldpress.protocol.FrameLogListener
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * The newest [max] frames sent to or received from the printer, for the protocol screen. Only frames are
 * kept: the image bytes of a print never pass through here, the print command carries just their size.
 */
class ProtocolLog(
    private val max: Int = DEFAULT_MAX,
    private val clock: () -> Long = System::currentTimeMillis,
) : FrameLogListener {
    data class Entry(
        val epochMs: Long,
        val text: String,
    )

    private val mutable = MutableStateFlow(emptyList<Entry>())
    val entries: StateFlow<List<Entry>> = mutable.asStateFlow()

    override fun onFrame(
        direction: Direction,
        frame: Frame,
    ) {
        val entry = Entry(clock(), FrameDescriber.describe(frame, direction))
        mutable.update { (it + entry).takeLast(max) }
    }

    fun clear() {
        mutable.value = emptyList()
    }

    /** One line per frame, oldest first, for sharing. */
    fun text(zone: ZoneId = ZoneId.systemDefault()): String = entries.value.joinToString("\n") { it.line(zone) }

    private fun Entry.line(zone: ZoneId): String = "${TIME.withZone(zone).format(Instant.ofEpochMilli(epochMs))} $text"

    private companion object {
        const val DEFAULT_MAX = 500
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
    }
}
