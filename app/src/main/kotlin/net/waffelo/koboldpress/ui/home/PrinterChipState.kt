package net.waffelo.koboldpress.ui.home

import androidx.compose.runtime.Immutable

/** What the home screen's printer chip shows. Task 5 maps the real connection state onto this. */
@Immutable
sealed interface PrinterChipState {
    /** No printer saved yet: the chip invites the user to add one. */
    data object NoPrinter : PrinterChipState

    /** [lastBatteryPercent] is the level last seen over a live link, or null if never connected. */
    data class Disconnected(
        val name: String,
        val lastBatteryPercent: Int? = null,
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
