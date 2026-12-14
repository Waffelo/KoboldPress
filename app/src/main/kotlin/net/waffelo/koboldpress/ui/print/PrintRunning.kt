package net.waffelo.koboldpress.ui.print

import net.waffelo.koboldpress.protocol.PrintState

internal fun PrintState?.isRunning() =
    this == PrintState.Preparing ||
        this is PrintState.Checking || this is PrintState.Sending || this is PrintState.Printing
