package net.waffelo.koboldpress.ui.printer

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.waffelo.koboldpress.bluetooth.store.SavedPrinter

/** The saved printers, which one prints, and the way to change it. */
class PrinterChoice(
    val printers: List<SavedPrinter>,
    val defaultAddress: String?,
    val select: (String) -> Unit,
)

val LocalPrinterChoice = compositionLocalOf<PrinterChoice?> { null }

/** Chips to pick the printer for the next print; nothing is shown for fewer than two printers. */
@Composable
internal fun PrinterChoiceRow(
    choice: PrinterChoice?,
    modifier: Modifier = Modifier,
) {
    if (choice == null || choice.printers.size < 2) return
    Row(
        modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        choice.printers.forEach {
            FilterChip(
                selected = it.address == choice.defaultAddress,
                onClick = { choice.select(it.address) },
                label = { Text(it.displayName) },
            )
        }
    }
}
