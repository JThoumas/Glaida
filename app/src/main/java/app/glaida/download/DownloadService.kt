package app.glaida.download

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.glaida.GlaidaApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Keeps the process alive and shows a progress notification while downloads run. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watcher: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = (application as GlaidaApp).downloads
        if (intent?.action == ACTION_CANCEL_ALL) manager.cancelAll()

        val notification = Notifications.progress(this, manager.tasks.value.filter { it.active })
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(this, Notifications.FOREGROUND_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else startForeground(Notifications.FOREGROUND_ID, notification)

        if (watcher == null) {
            watcher = scope.launch {
                var lastPost = 0L
                var lastQueue: List<Pair<String, TaskStatus>>? = null
                manager.tasks.collect { all ->
                    val active = all.filter { it.active }
                    if (active.isEmpty()) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        // yt-dlp reports every output line; repost at most once a second unless the queue
                        // changed (a task added, finished or started running).
                        val now = android.os.SystemClock.elapsedRealtime()
                        val queue = active.map { it.id to it.status }
                        if (queue == lastQueue && now - lastPost < 1000) return@collect
                        lastPost = now; lastQueue = queue
                        val nm = getSystemService(android.app.NotificationManager::class.java)
                        nm.notify(Notifications.FOREGROUND_ID, Notifications.progress(this@DownloadService, active))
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
        const val ACTION_CANCEL_ALL = "app.glaida.CANCEL_ALL"
        fun start(ctx: Context) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, DownloadService::class.java))
        }
    }
}
