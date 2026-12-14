package net.waffelo.koboldpress.ui.home

import androidx.compose.runtime.Immutable

/** What the home screen's printer chip shows. Task 5 maps the real connection state onto this. */
@Immutable
sealed interface PrinterChipState {
    /** No printer saved yet: the chip invites the user to add one. */
    data object NoPrinter : PrinterChipState

    /** No battery level here: an old one would read as live. */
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

    /**
     * The chip shows "Error · name"; [message] is only read out by TalkBack, so it must be a
     * self-explanatory, user-facing sentence that is already localised (e.g. "Cover open"),
     * never an exception message or error code.
     */
    data class Error(
        val name: String,
        val message: String,
    ) : PrinterChipState
}
