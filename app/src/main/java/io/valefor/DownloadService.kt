package io.valefor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.valefor.data.DlProgress
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Mantiene viva la app mientras hay descargas en cola, con una notificación de progreso. La cola en sí
 * está en [io.valefor.data.DownloadCenter]; este servicio solo la acompaña y se cierra cuando acaba.
 */
class DownloadService : Service() {
    private val scope = MainScope()
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val center = (application as ValeforApp).container.downloadCenter
        ensureChannel(this)
        val first = notification(this, center.progress.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(ONGOING_ID, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(ONGOING_ID, first)
        }
        if (job == null) {
            job = scope.launch {
                center.progress.collect { p ->
                    if (p == null) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        runCatching { NotificationManagerCompat.from(this@DownloadService).notify(ONGOING_ID, notification(this@DownloadService, p)) }
                        delay(600)
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "descargas"
        private const val ONGOING_ID = 1
        private const val SUMMARY_ID = 2

        fun start(context: Context) {
            // Si Android no deja arrancarlo (app en segundo plano), la cola sigue igual mientras viva el proceso.
            runCatching { ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java)) }
        }

        /** Aviso final, solo si Valefor no está a la vista (si lo está, sale el mensaje en pantalla). */
        fun notifyDone(context: Context, text: String) {
            ensureChannel(context)
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_valefor)
                .setContentTitle("Descarga terminada")
                .setContentText(text)
                .setContentIntent(openApp(context))
                .setAutoCancel(true)
                .build()
            runCatching { NotificationManagerCompat.from(context).notify(SUMMARY_ID, n) }
        }

        private fun notification(context: Context, p: DlProgress?): Notification {
            val b = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_valefor)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(openApp(context))
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            if (p == null || p.total == 0) {
                return b.setContentTitle("Llevando al botín…").setProgress(0, 0, true).build()
            }
            val finished = p.done + p.failed
            val overall = ((finished + p.fraction.coerceIn(0f, 1f)) / p.total * 1000).toInt()
            return b.setContentTitle("Llevando al botín · ${minOf(finished + 1, p.total)} de ${p.total}")
                .setContentText(p.current ?: "")
                .setProgress(1000, overall, false)
                .build()
        }

        private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private fun ensureChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Descargas", NotificationManager.IMPORTANCE_LOW).apply {
                        description = "Progreso de lo que Valefor está guardando en la galería"
                        setShowBadge(false)
                    },
                )
            }
        }
    }
}
