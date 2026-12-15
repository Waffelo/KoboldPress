package net.waffelo.koboldpress.printer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import net.waffelo.koboldpress.KoboldPressApp
import net.waffelo.koboldpress.MainActivity
import net.waffelo.koboldpress.R
import net.waffelo.koboldpress.protocol.BlockingReason
import net.waffelo.koboldpress.protocol.PrintFailure
import net.waffelo.koboldpress.protocol.PrintState

private const val CHANNEL = "printing"
private const val PROGRESS_ID = 1
private const val RESULT_ID = 2
private const val STAGE = 100
private const val STEPS = 4

/** Keeps the process alive while the queue prints and shows how far it is. */
class PrintService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.notification_channel), NotificationManager.IMPORTANCE_LOW),
        )
        startForeground(PROGRESS_ID, progress(null, null), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        if (!watching) {
            watching = true
            watch(manager)
        }
        return START_NOT_STICKY
    }

    private fun watch(manager: NotificationManager) {
        val queue = (application as KoboldPressApp).container.queue
        // Saving sheets runs the service too; a failure from before it started was already reported.
        val old = queue.state.value
        scope.launch {
            combine(queue.state, queue.copy, queue.running, ::Triple).collect { (seen, copy, running) ->
                if (running) {
                    manager.notify(PROGRESS_ID, progress(seen, copy))
                } else {
                    // The end of the run may be seen before its last state.
                    val state = queue.state.value
                    if (state is PrintState.Failed && state !== old) manager.notify(RESULT_ID, failure(state))
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    private fun builder(): Notification.Builder =
        Notification
            .Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_print)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )

    private fun progress(
        state: PrintState?,
        copy: CopyProgress?,
    ): Notification {
        // Sending fills the first stage, the printer's own steps the second.
        val done =
            when (state) {
                is PrintState.Sending -> STAGE * state.sentBytes / state.totalBytes
                is PrintState.Printing -> STAGE + state.percent
                else -> 0
            }
        val text =
            when (state) {
                is PrintState.Sending -> getString(R.string.print_sending, done)
                is PrintState.Printing -> getString(R.string.print_printing)
                null -> null
                else -> getString(R.string.print_checking)
            }
        val builder =
            builder()
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentTitle(
                    copy?.let { getString(R.string.print_copy, it.number, it.total) } ?: getString(R.string.app_name),
                ).setContentText(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            val segments = List(2) { Notification.ProgressStyle.Segment(STAGE) }
            val points = (1 until STEPS).map { Notification.ProgressStyle.Point(STAGE + STAGE * it / STEPS) }
            builder.style =
                Notification
                    .ProgressStyle()
                    .setProgressSegments(segments)
                    .setProgressPoints(points)
                    .setProgress(done)
        } else {
            builder.setProgress(2 * STAGE, done, false)
        }
        return builder.build()
    }

    private fun failure(state: PrintState.Failed): Notification {
        val noPaper = state.reason == PrintFailure.Blocked(BlockingReason.OutOfPaper)
        return builder()
            .setContentTitle(getString(R.string.notification_stopped))
            .setContentText(getString(if (noPaper) R.string.notification_load_paper else R.string.notification_check))
            .setAutoCancel(true)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
