package net.waffelo.koboldpress.ui.print

import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.printer.Connection
import net.waffelo.koboldpress.protocol.BlockingReason
import net.waffelo.koboldpress.protocol.ErrorCode
import net.waffelo.koboldpress.protocol.PrintFailure
import net.waffelo.koboldpress.ui.printer.messageRes

/** What to tell the user; [connection] explains a failure to connect in the first place. */
fun PrintFailure.messageRes(connection: Connection): Int =
    when (this) {
        is PrintFailure.Blocked -> {
            reason.messageRes()
        }

        is PrintFailure.Refused -> {
            error.printMessageRes()
        }

        is PrintFailure.DuringPrint -> {
            error.printMessageRes()
        }

        PrintFailure.PaperJam -> {
            R.string.printer_paper_jam
        }

        PrintFailure.NotStarted -> {
            R.string.print_not_started
        }

        PrintFailure.Timeout -> {
            R.string.printer_error_timeout
        }

        PrintFailure.LinkLost -> {
            (connection as? Connection.Failed)?.error?.messageRes() ?: R.string.printer_error_dropped
        }
    }

private fun BlockingReason.messageRes(): Int =
    when (this) {
        BlockingReason.CoverOpen -> R.string.printer_paper_cover
        BlockingReason.OutOfPaper -> R.string.printer_paper_empty
        BlockingReason.SmartSheetError -> R.string.printer_paper_error
        BlockingReason.WrongPaper -> R.string.printer_paper_wrong
        is BlockingReason.Error -> code.printMessageRes()
        is BlockingReason.Busy -> R.string.printer_queue_busy
    }

private fun ErrorCode.printMessageRes(): Int =
    when (this) {
        ErrorCode.Busy -> {
            R.string.printer_queue_busy
        }

        ErrorCode.HighTemperature -> {
            R.string.printer_queue_too_hot
        }

        ErrorCode.LowTemperature -> {
            R.string.printer_queue_too_cold
        }

        ErrorCode.BatteryTooLow -> {
            R.string.printer_queue_battery_low
        }

        ErrorCode.OpenCover, ErrorCode.PrintOpenCover -> {
            R.string.printer_paper_cover
        }

        ErrorCode.PaperEmpty, ErrorCode.PrintPaperEmpty -> {
            R.string.printer_paper_empty
        }

        ErrorCode.WrongSmartSheet, ErrorCode.PrintWrongSmartSheet -> {
            R.string.printer_paper_wrong
        }

        ErrorCode.NoError, ErrorCode.PrintDataError, ErrorCode.CameraWriteError, is ErrorCode.Unknown -> {
            R.string.printer_queue_error
        }
    }
