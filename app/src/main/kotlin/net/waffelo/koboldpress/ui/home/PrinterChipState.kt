package net.waffelo.koboldpress.ui.home

import androidx.compose.runtime.Immutable

/** What the home screen's printer chip shows. Task 5 maps the real connection state onto this. */
@Immutable
sealed interface PrinterChipState {
    /** No printer saved yet: the chip invites the user to add one. */
    data object NoPrinter : PrinterChipState

    data class Disconnected(
        val name: String,
    ) : PrinterChipState

    data class Connecting(
        val name: String,
    ) : PrinterChipState

    data class Connected(
        val name: String,
        val batteryPercent: Int,
        val charging: Boolean,
    ) : PrinterChipState

    /** [message] is already localised by the caller and is read out by TalkBack. */
    data class Error(
        val name: String,
        val message: String,
    ) : PrinterChipState
}
