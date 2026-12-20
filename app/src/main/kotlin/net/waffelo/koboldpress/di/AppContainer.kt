package net.waffelo.koboldpress.di

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import net.waffelo.koboldpress.bluetooth.pairing.BondMonitor
import net.waffelo.koboldpress.bluetooth.pairing.PrinterAssociation
import net.waffelo.koboldpress.bluetooth.store.SavedPrinterStore
import net.waffelo.koboldpress.printer.BluetoothPrinterRepository
import net.waffelo.koboldpress.printer.JobStore
import net.waffelo.koboldpress.printer.PrintQueue
import net.waffelo.koboldpress.printer.PrintService
import net.waffelo.koboldpress.printer.PrinterRepository
import net.waffelo.koboldpress.printer.ProtocolLog
import net.waffelo.koboldpress.ui.collage.AndroidCollagePhotos
import net.waffelo.koboldpress.ui.collage.CollagePhotos
import net.waffelo.koboldpress.ui.editor.HandOff

/** Manual DI: the process-wide singletons, created once by [net.waffelo.koboldpress.KoboldPressApp]. */
class AppContainer(
    context: Context,
) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Set by the collage screen for the editor that opens next. */
    var handOff: HandOff? = null

    /** Photos shared by another app, waiting for the editor or the collage to take them. */
    val shared = MutableStateFlow(emptyList<String>())

    val collagePhotos: CollagePhotos = AndroidCollagePhotos(context.applicationContext)

    private val bluetooth =
        BluetoothPrinterRepository(
            context = context,
            store = SavedPrinterStore.create(context),
            association = PrinterAssociation(context),
            bondMonitor = BondMonitor(context),
            scope = appScope,
            jobs = JobStore(context.filesDir.resolve("jobs")),
        )

    val printers: PrinterRepository = bluetooth

    val queue: PrintQueue = bluetooth.queue

    val protocolLog: ProtocolLog = bluetooth.protocolLog

    init {
        appScope.launch {
            queue.running.filter { it }.collect {
                // Refused if the app is already in the background; the print then runs without the service.
                runCatching { context.startForegroundService(Intent(context, PrintService::class.java)) }
            }
        }
    }
}
