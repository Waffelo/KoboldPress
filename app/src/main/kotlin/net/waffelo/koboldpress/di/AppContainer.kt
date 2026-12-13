package net.waffelo.koboldpress.di

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import net.waffelo.koboldpress.bluetooth.pairing.BondMonitor
import net.waffelo.koboldpress.bluetooth.pairing.PrinterAssociation
import net.waffelo.koboldpress.bluetooth.store.SavedPrinterStore
import net.waffelo.koboldpress.printer.BluetoothPrinterRepository
import net.waffelo.koboldpress.printer.PrinterRepository
import net.waffelo.koboldpress.ui.collage.AndroidCollagePhotos
import net.waffelo.koboldpress.ui.collage.CollagePhotos
import net.waffelo.koboldpress.ui.print.AndroidPageSource
import net.waffelo.koboldpress.ui.print.PageSource

/** Manual DI: the process-wide singletons, created once by [net.waffelo.koboldpress.KoboldPressApp]. */
class AppContainer(
    context: Context,
) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val photos: PageSource = AndroidPageSource(context.applicationContext)

    val collagePhotos: CollagePhotos = AndroidCollagePhotos(context.applicationContext)

    val printers: PrinterRepository =
        BluetoothPrinterRepository(
            context = context,
            store = SavedPrinterStore.create(context),
            association = PrinterAssociation(context),
            bondMonitor = BondMonitor(context),
            scope = appScope,
        )
}
