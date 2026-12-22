package app.glaida.download

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.glaida.MainActivity
import app.glaida.R

object Notifications {
    const val CH_PROGRESS = "progress"
    const val CH_DONE = "done"
    const val FOREGROUND_ID = 1

    fun createChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_PROGRESS, "Active downloads", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_DONE, "Finished downloads", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    private fun openApp(ctx: Context) = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun progress(ctx: Context, tasks: List<TaskState>): android.app.Notification {
        val running = tasks.filter { it.status == TaskStatus.Running }
        val queued = tasks.count { it.status == TaskStatus.Queued }
        val first = running.firstOrNull()
        val cancel = PendingIntent.getService(
            ctx, 1, Intent(ctx, DownloadService::class.java).setAction(DownloadService.ACTION_CANCEL_ALL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = NotificationCompat.Builder(ctx, CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(first?.title ?: "Glaida")
            .setContentText(
                buildString {
                    append(if (running.size + queued > 1) "${running.size + queued} downloads" else "Downloading")
                    if (first != null && first.progress > 0) append(" · ${first.progress.toInt()}%")
                }
            )
            .setContentIntent(openApp(ctx))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, "Cancel all", cancel)
        if (first != null && first.progress > 0) b.setProgress(100, first.progress.toInt(), false)
        else b.setProgress(0, 0, true)
        return b.build()
    }

    fun finished(ctx: Context, task: TaskState) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val (title, text) = when (task.status) {
            TaskStatus.Done -> if (task.playlistId != null) task.title to task.line else "Saved to ${task.options.destinationName}" to task.title
            TaskStatus.Skipped -> if (task.playlistId != null) task.title to task.line else "Already downloaded" to task.title
            TaskStatus.Failed -> "Download failed" to "${task.title}\n${task.error.orEmpty()}"
            else -> return
        }
        val n = NotificationCompat.Builder(ctx, CH_DONE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text.lines().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(task.id.hashCode(), n)
    }
}
