package net.waffelo.koboldpress

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import net.waffelo.koboldpress.bluetooth.store.SavedPrinter
import net.waffelo.koboldpress.di.AppContainer
import net.waffelo.koboldpress.document.editor.Document
import net.waffelo.koboldpress.navigation.KoboldPressNavDisplay
import net.waffelo.koboldpress.printer.Connection
import net.waffelo.koboldpress.ui.collage.CollageScreen
import net.waffelo.koboldpress.ui.collage.CollageViewModel
import net.waffelo.koboldpress.ui.editor.AndroidEditorPhotos
import net.waffelo.koboldpress.ui.editor.EditorScreen
import net.waffelo.koboldpress.ui.editor.EditorViewModel
import net.waffelo.koboldpress.ui.editor.handOff
import net.waffelo.koboldpress.ui.home.HomeUiState
import net.waffelo.koboldpress.ui.home.PrinterChipState
import net.waffelo.koboldpress.ui.printer.PrinterScreen
import net.waffelo.koboldpress.ui.printer.PrinterViewModel
import net.waffelo.koboldpress.ui.printer.messageRes
import net.waffelo.koboldpress.ui.theme.KoboldPressTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as KoboldPressApp).container
        val printers = container.printers
        setContent {
            KoboldPressTheme {
                val saved by printers.printer.collectAsStateWithLifecycle(initialValue = null)
                val connection by printers.connection.collectAsStateWithLifecycle()
                val resources = LocalResources.current
                val chip =
                    chipState(saved, connection) { resources.getString(it.messageRes()) }
                KoboldPressNavDisplay(
                    homeState = HomeUiState(printer = chip),
                    printContent = { onBack, onOpenPrinter ->
                        EditorScreen(
                            viewModel { application.editorViewModel(container) },
                            onBack,
                            onOpenPrinter,
                        )
                    },
                    collageContent = { onBack, onOpenPrinter, onOpenEditor ->
                        CollageScreen(
                            viewModel(factory = CollageViewModel.factory(printers, container.collagePhotos)),
                            onBack,
                            onOpenPrinter,
                            onEdit = {
                                container.handOff = handOff(it)
                                onOpenEditor()
                            },
                        )
                    },
                    printerContent = { onBack ->
                        PrinterScreen(viewModel(factory = PrinterViewModel.factory(printers)), onBack)
                    },
                )
            }
        }
    }
}

/** A blank page, or the collage that was just handed over. */
private fun Context.editorViewModel(container: AppContainer): EditorViewModel {
    val handOff = container.handOff.also { container.handOff = null }
    return EditorViewModel(
        container.printers,
        AndroidEditorPhotos(applicationContext, handOff?.bitmaps.orEmpty()),
        initial = handOff?.document ?: Document(),
    )
}

/** Home chip from the saved printer and the live link; falls back to the last battery level the store knows. */
private fun chipState(
    saved: SavedPrinter?,
    connection: Connection,
    message: (net.waffelo.koboldpress.printer.PrinterError) -> String,
): PrinterChipState {
    saved ?: return PrinterChipState.NoPrinter
    val name = saved.displayName
    return when (connection) {
        Connection.Connecting -> {
            PrinterChipState.Connecting(name)
        }

        is Connection.Connected -> {
            connection.snapshot.status.power
                .let { PrinterChipState.Connected(name, it.batteryPercent, it.charging) }
        }

        is Connection.Failed -> {
            PrinterChipState.Error(name, message(connection.error))
        }

        Connection.Disconnected -> {
            PrinterChipState.Disconnected(name, saved.lastBatteryPercent)
        }
    }
}
