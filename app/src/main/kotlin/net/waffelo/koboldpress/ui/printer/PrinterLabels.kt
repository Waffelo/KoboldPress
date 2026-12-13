package net.waffelo.koboldpress.ui.printer

import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.printer.PrinterError
import net.waffelo.koboldpress.protocol.BodyColour
import net.waffelo.koboldpress.protocol.ErrorCode
import net.waffelo.koboldpress.protocol.PaperState
import net.waffelo.koboldpress.protocol.PrinterStatus
import net.waffelo.koboldpress.protocol.QueueStatus

/** Short, user-facing text for a connection error; also used by the home chip. */
fun PrinterError.messageRes(): Int =
    when (this) {
        PrinterError.PermissionMissing -> R.string.printer_error_permission
        PrinterError.BluetoothOff -> R.string.printer_error_bt_off
        PrinterError.Unreachable -> R.string.printer_error_unreachable
        PrinterError.Timeout -> R.string.printer_error_timeout
        PrinterError.Dropped -> R.string.printer_error_dropped
        PrinterError.Unknown -> R.string.printer_error_unknown
    }

fun PrinterStatus.paperLabelRes(): Int =
    if (flags.coverOpen || error == ErrorCode.OpenCover || error == ErrorCode.PrintOpenCover) {
        R.string.printer_paper_cover
    } else {
        when (paperState) {
            PaperState.OK -> R.string.printer_paper_ok
            PaperState.EMPTY -> R.string.printer_paper_empty
            PaperState.WRONG -> R.string.printer_paper_wrong
            PaperState.JAMMED -> R.string.printer_paper_jam
            PaperState.CALIBRATING -> R.string.printer_paper_calibrating
            PaperState.SMART_SHEET_ERROR -> R.string.printer_paper_error
        }
    }

/** The "Status" row: an error that the paper row does not explain replaces the queue state. */
fun PrinterStatus.statusLabelRes(): Int {
    if (queueStatus == QueueStatus.PaperJam) return queueStatus.labelRes()
    return when (error) {
        ErrorCode.HighTemperature -> {
            R.string.printer_queue_too_hot
        }

        ErrorCode.LowTemperature -> {
            R.string.printer_queue_too_cold
        }

        ErrorCode.BatteryTooLow -> {
            R.string.printer_queue_battery_low
        }

        ErrorCode.Busy -> {
            R.string.printer_queue_busy
        }

        ErrorCode.PrintDataError, ErrorCode.CameraWriteError, is ErrorCode.Unknown -> {
            R.string.printer_queue_error
        }

        ErrorCode.NoError,
        ErrorCode.OpenCover,
        ErrorCode.PrintOpenCover,
        ErrorCode.PaperEmpty,
        ErrorCode.PrintPaperEmpty,
        ErrorCode.WrongSmartSheet,
        ErrorCode.PrintWrongSmartSheet,
        -> {
            queueStatus.labelRes()
        }
    }
}

fun QueueStatus.labelRes(): Int =
    when (this) {
        QueueStatus.Ready -> R.string.printer_queue_ready
        QueueStatus.PrintPreparation -> R.string.printer_queue_preparing
        QueueStatus.PrintPrinting -> R.string.printer_queue_printing
        QueueStatus.PaperJam -> R.string.printer_queue_jam
        QueueStatus.TransientError, QueueStatus.RecoverableError -> R.string.printer_queue_error
        is QueueStatus.Unknown -> R.string.printer_queue_unknown
    }

fun BodyColour.labelRes(): Int =
    when (this) {
        BodyColour.BlackPinkRoseGold -> R.string.printer_colour_black_rose_gold
        BodyColour.PearlWhite -> R.string.printer_colour_pearl_white
        BodyColour.Blue -> R.string.printer_colour_blue
        BodyColour.RoseGoldAndWhite -> R.string.printer_colour_rose_gold_white
        BodyColour.PearlWhiteAndSilver -> R.string.printer_colour_pearl_silver
        BodyColour.NavyAndWhite -> R.string.printer_colour_navy_white
        is BodyColour.Unknown -> R.string.printer_colour_unknown
    }
