package net.waffelo.koboldpress.printer

import kotlinx.coroutines.flow.MutableStateFlow
import net.waffelo.koboldpress.protocol.PrintState

/**
 * Prints [copies] one after another and stops at the first failure. **Each copy uses a sheet.**
 * [state] only reports Done after the last copy, so the job stays locked in between.
 */
internal suspend fun printCopies(
    copies: Int,
    state: MutableStateFlow<PrintState?>,
    copy: MutableStateFlow<CopyProgress?>,
    one: suspend (first: Boolean, emit: (PrintState) -> Unit) -> Unit,
) {
    for (number in 1..copies) {
        copy.value = CopyProgress(number, copies).takeIf { copies > 1 }
        one(number == 1) { state.value = if (it == PrintState.Done && number < copies) PrintState.Checking else it }
        if (state.value is PrintState.Failed) return
    }
}
