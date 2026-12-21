package app.glaida.update

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.glaida.GlaidaApp
import app.glaida.data.P
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

object YtDlpUpdater {
    private const val WORK = "ytdlp-update"
    private const val TAG = "YtDlpUpdater"
    private val lock = Mutex()

    fun channel(name: String): YoutubeDL.UpdateChannel = when (name) {
        "stable" -> YoutubeDL.UpdateChannel._STABLE
        "master" -> YoutubeDL.UpdateChannel._MASTER
        else -> YoutubeDL.UpdateChannel._NIGHTLY
    }

    /** Runs an update off the main thread. Never throws, except for cancellation. */
    suspend fun updateNow(app: GlaidaApp, channelName: String): UpdateResult = lock.withLock {
        withContext(Dispatchers.IO) {
            try {
                app.awaitReady()
                val status = YoutubeDL.getInstance().updateYoutubeDL(app, channel(channelName))
                app.settings.set(P.ytdlpLastUpdate, System.currentTimeMillis())
                val version = YoutubeDL.getInstance().versionName(app) ?: "unknown"
                if (status == YoutubeDL.UpdateStatus.DONE) UpdateResult.Updated(version) else UpdateResult.UpToDate(version)
            } catch (t: Throwable) {
                UpdateResult.classify(t).also { Log.w(TAG, "yt-dlp update: $it", t) }
            }
        }
    }

    /** (Re)schedules the periodic check to match the user's interval, or cancels it if auto-update is off. */
    fun schedule(ctx: Context, enabled: Boolean, interval: String) {
        val wm = WorkManager.getInstance(ctx)
        if (!enabled) { wm.cancelUniqueWork(WORK); return }
        val days = when (interval) { "daily" -> 1L; "monthly" -> 30L; else -> 7L }
        val req = PeriodicWorkRequestBuilder<Worker>(days, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    class Worker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
        override suspend fun doWork(): Result {
            val app = applicationContext as GlaidaApp
            val s = app.settings.snapshot()
            if (!s[P.ytdlpAutoUpdate]) return Result.success()
            return when (val r = updateNow(app, s[P.ytdlpChannel])) {
                is UpdateResult.Updated, is UpdateResult.UpToDate -> Result.success()
                else -> if (r.retryable) Result.retry() else Result.failure()
            }
        }
    }
}
