package com.dskmusic.vidgrid.export

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.dskmusic.vidgrid.R
import com.dskmusic.vidgrid.VidGridApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.concurrent.thread

data class ExportState(
    val running: Boolean = false,
    val progress: Float = 0f,
    val projectId: String? = null,
    val result: Uri? = null,
    val error: String? = null,
    val cancelled: Boolean = false,
)

object ExportManager {
    val state = MutableStateFlow(ExportState())
    @Volatile var cancel = false

    fun start(ctx: Context, projectId: String, opt: ExportOptions) {
        if (state.value.running) return
        state.value = ExportState(running = true, projectId = projectId)
        cancel = false
        ContextCompat.startForegroundService(
            ctx,
            Intent(ctx, ExportService::class.java).putExtra("id", projectId).putExtra("res", opt.shortSide).putExtra("mbps", opt.bitrateMbps),
        )
    }

    fun requestCancel(ctx: Context) {
        cancel = true
        ctx.startService(Intent(ctx, ExportService::class.java).setAction(ExportService.ACTION_CANCEL))
    }

    fun clear() {
        if (!state.value.running) state.value = ExportState()
    }
}

/** Servicio en primer plano que mantiene viva la exportación (notificación con progreso y botón cancelar). */
class ExportService : Service() {
    companion object {
        const val ACTION_CANCEL = "com.dskmusic.vidgrid.CANCEL"
        const val CHANNEL = "export"
        private const val NID = 41
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notif(text: String, progress: Float, ongoing: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this, 0, packageManager.getLaunchIntentForPackage(packageName), PendingIntent.FLAG_IMMUTABLE,
        )
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
        if (ongoing) {
            b.setProgress(100, (progress * 100).toInt(), false)
            b.addAction(
                0, getString(R.string.cancel),
                PendingIntent.getService(this, 1, Intent(this, ExportService::class.java).setAction(ACTION_CANCEL), PendingIntent.FLAG_IMMUTABLE),
            )
        }
        return b.build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            ExportManager.cancel = true
            return START_NOT_STICKY
        }
        val id = intent?.getStringExtra("id")
        if (id == null) { stopSelf(); return START_NOT_STICKY }
        val opt = ExportOptions(intent.getIntExtra("res", 720), intent.getIntExtra("mbps", 8))
        ServiceCompat.startForeground(this, NID, notif(getString(R.string.exporting), 0f, true), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        val wl = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "vidgrid:export")
        wl.acquire(60 * 60 * 1000L)
        thread(name = "vg-export") {
            val nm = NotificationManagerCompat.from(this)
            var last = 0
            try {
                val store = VidGridApp.store
                val p = store.load(id) ?: error("Project not found")
                val uri = Exporter.export(this, p, store.mediaDir(id), opt, { pr ->
                    ExportManager.state.value = ExportManager.state.value.copy(progress = pr)
                    val pct = (pr * 100).toInt()
                    if (pct != last) {
                        last = pct
                        try { nm.notify(NID, notif(getString(R.string.exporting) + " $pct%", pr, true)) } catch (_: SecurityException) {}
                    }
                }, { ExportManager.cancel })
                ExportManager.state.value = ExportState(projectId = id, progress = 1f, result = uri)
                finish(getString(R.string.export_done))
            } catch (e: ExportCancelled) {
                ExportManager.state.value = ExportState(projectId = id, cancelled = true)
                finish(null)
            } catch (e: Throwable) {
                ExportManager.state.value = ExportState(projectId = id, error = e.message ?: e.javaClass.simpleName)
                finish(getString(R.string.export_failed))
            } finally {
                if (wl.isHeld) wl.release()
            }
        }
        return START_NOT_STICKY
    }

    private fun finish(msg: String?) {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        if (msg != null) {
            try { NotificationManagerCompat.from(this).notify(NID + 1, notif(msg, 1f, false).also { }) } catch (_: SecurityException) {}
        }
        stopSelf()
    }
}
