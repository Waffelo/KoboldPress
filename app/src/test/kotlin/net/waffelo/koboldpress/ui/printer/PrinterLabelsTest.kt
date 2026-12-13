package net.waffelo.koboldpress.ui.printer

import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.protocol.ErrorCode
import net.waffelo.koboldpress.protocol.PowerState
import net.waffelo.koboldpress.protocol.PrinterStatus
import net.waffelo.koboldpress.protocol.QueueFlags
import net.waffelo.koboldpress.protocol.QueueStatus
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class PrinterLabelsTest {
    private fun status(
        error: ErrorCode,
        queue: QueueStatus = QueueStatus.Ready,
    ) = PrinterStatus(PowerState(80, false, 0), error, queue, QueueFlags(0), 0)

    @Test
    fun `errors unrelated to paper or cover are not shown as ready`() {
        mapOf(
            ErrorCode.HighTemperature to R.string.printer_queue_too_hot,
            ErrorCode.LowTemperature to R.string.printer_queue_too_cold,
            ErrorCode.BatteryTooLow to R.string.printer_queue_battery_low,
            ErrorCode.Busy to R.string.printer_queue_busy,
            ErrorCode.PrintDataError to R.string.printer_queue_error,
            ErrorCode.Unknown(0x7F) to R.string.printer_queue_error,
        ).forEach { (error, label) -> assertEquals(label, status(error).statusLabelRes(), error.protocolName) }
    }

    @Test
    fun `without such an error the queue status is shown`() {
        assertEquals(R.string.printer_queue_ready, status(ErrorCode.NoError).statusLabelRes())
        assertEquals(R.string.printer_queue_ready, status(ErrorCode.PaperEmpty).statusLabelRes())
        assertEquals(
            R.string.printer_queue_jam,
            status(ErrorCode.HighTemperature, QueueStatus.PaperJam).statusLabelRes(),
        )
    }

    @Test
    fun `an open cover during printing is shown on the paper row`() {
        assertEquals(R.string.printer_paper_cover, status(ErrorCode.PrintOpenCover).paperLabelRes())
    }
}
