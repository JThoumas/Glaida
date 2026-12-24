package app.glaida.download

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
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
    private var lastStart = 0
    /** When a download last asked for the notification. */
    private var shownAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = (application as GlaidaApp).downloads
        lastStart = startId
        if (intent?.action == ACTION_CANCEL_ALL) {
            manager.cancelAll()
            if (watcher == null) stopSelf(startId)
            return START_NOT_STICKY // The watcher takes the notification away.
        }

        val notification = Notifications.progress(this, manager.current(), manager.notify.value)
        shownAt = SystemClock.elapsedRealtime()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(this, Notifications.FOREGROUND_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else startForeground(Notifications.FOREGROUND_ID, notification)

        if (watcher == null) {
            watcher = scope.launch {
                var lastPost = 0L
                var lastQueue: List<Pair<String, TaskStatus>>? = null
                manager.tasks.collect { all ->
                    val active = all.filter { it.active }
                    if (active.isEmpty()) finish(manager)
                    else {
                        // yt-dlp reports every output line; repost at most once a second unless the queue
                        // changed (a task added, finished or started running).
                        val now = SystemClock.elapsedRealtime()
                        val queue = active.map { it.id to it.status }
                        if (queue == lastQueue && now - lastPost < 1000) return@collect
                        // An update would bring it back after it was swiped away. Right after the start it may not be listed yet.
                        if (now - shownAt > 1000 && !Notifications.isRunningShown(this@DownloadService)) return@collect
                        lastPost = now; lastQueue = queue
                        val nm = getSystemService(NotificationManager::class.java)
                        nm.notify(Notifications.FOREGROUND_ID, Notifications.progress(this@DownloadService, manager.current(), manager.notify.value))
                    }
                }
            }
        } else if (manager.tasks.value.none { it.active }) finish(manager) // Canceled before this got its turn.
        return START_NOT_STICKY
    }

    private fun finish(manager: DownloadManager) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        manager.sumUp()
        stopSelf(lastStart) // Goes on if another download has just asked for it.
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
