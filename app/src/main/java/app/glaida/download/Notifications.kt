package app.glaida.download

import android.Manifest
import android.app.Notification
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

/**
 * Two kinds: the quiet one Android asks for while downloads run in the background, and one per download that pops up
 * when it starts and when it ends.
 */
object Notifications {
    private const val CH_PROGRESS = "progress"
    /** Pops up without a sound, because it answers a tap. */
    private const val CH_STARTED = "started"
    private const val CH_FINISHED = "finished"
    /** Up to 1.4.0. It couldn't pop up, and Android doesn't let an app change that later. */
    private const val CH_OLD_DONE = "done"
    const val FOREGROUND_ID = 1

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_PROGRESS, "Active downloads", NotificationManager.IMPORTANCE_LOW))
        // Someone who had turned the old channel off doesn't want its replacements either.
        val off = nm.getNotificationChannel(CH_OLD_DONE)?.importance == NotificationManager.IMPORTANCE_NONE
        val importance = if (off) NotificationManager.IMPORTANCE_NONE else NotificationManager.IMPORTANCE_HIGH
        nm.createNotificationChannel(NotificationChannel(CH_STARTED, "Started downloads", importance).apply { setSound(null, null) })
        nm.createNotificationChannel(NotificationChannel(CH_FINISHED, "Finished downloads", importance))
        nm.deleteNotificationChannel(CH_OLD_DONE)
    }

    private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    /** Opens the folder with this id, or just the app when it's null. */
    private fun open(ctx: Context, folder: Long?): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        // The action has to differ per folder, because Android doesn't tell intents apart by their extras.
        if (folder != null) intent.setAction("${MainActivity.ACTION_OPEN_FOLDER}.$folder").putExtra(MainActivity.EXTRA_FOLDER, folder)
        return PendingIntent.getActivity(ctx, 0, intent, FLAGS)
    }

    /** The quiet one. */
    fun progress(ctx: Context, tasks: List<TaskState>): Notification {
        val first = tasks.firstOrNull { it.status == TaskStatus.Running }
        val cancel = PendingIntent.getService(
            ctx, 1, Intent(ctx, DownloadService::class.java).setAction(DownloadService.ACTION_CANCEL_ALL), FLAGS,
        )
        return NotificationCompat.Builder(ctx, CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(first?.title ?: "Glaida")
            .setContentText(if (tasks.size > 1) "${tasks.size} downloads" else first?.line ?: "Waiting…")
            .setContentIntent(open(ctx, null))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, "Cancel all", cancel)
            .setProgress(100, first?.progress?.toInt() ?: 0, first?.indeterminate ?: true)
            .build()
    }

    private fun id(task: String) = task.hashCode()

    private fun post(ctx: Context, task: TaskState, n: NotificationCompat.Builder) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        NotificationManagerCompat.from(ctx).notify(id(task.id), n.build())
    }

    private fun builder(ctx: Context, channel: String, task: TaskState) = NotificationCompat.Builder(ctx, channel)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentIntent(open(ctx, task.options.destinationId.takeIf { it > 0 }))
        .setAutoCancel(true)

    /** Pops up that [task] has started. */
    fun started(ctx: Context, task: TaskState) {
        // After a retry, how it ended last time may still be shown, and an update of that wouldn't pop up.
        remove(ctx, task.id)
        postRunning(ctx, task)
    }

    /** Brings the pop-up up to date without showing it again, unless it was swiped away. */
    fun update(ctx: Context, task: TaskState) {
        val shown = ctx.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == id(task.id) }
        if (shown) postRunning(ctx, task)
    }

    private fun postRunning(ctx: Context, task: TaskState) = post(
        ctx, task,
        builder(ctx, CH_STARTED, task)
            .setContentTitle(task.title)
            .setContentText(task.line)
            // Next to the title, because the text is hidden behind the progress bar until it's unfolded.
            .setSubText(if (task.indeterminate) null else "${task.progress.toInt()}%")
            .setOnlyAlertOnce(true)
            .setProgress(100, task.progress.toInt(), task.indeterminate),
    )

    /** Pops up how [task] ended. */
    fun finished(ctx: Context, task: TaskState) {
        val (title, text) = when (task.status) {
            TaskStatus.Done -> if (task.playlistId != null) task.title to task.line else "Saved to ${task.options.destinationName}" to task.title
            TaskStatus.Skipped -> if (task.playlistId != null) task.title to task.line else "Already downloaded" to task.title
            TaskStatus.Failed -> "Download failed" to "${task.title}\n${task.error.orEmpty()}"
            else -> return
        }
        // Not an update of the running one, or Android wouldn't pop it up again.
        remove(ctx, task.id)
        post(
            ctx, task,
            builder(ctx, CH_FINISHED, task)
                .setContentTitle(title)
                .setContentText(text.lines().first())
                .setStyle(NotificationCompat.BigTextStyle().bigText(text)),
        )
    }

    fun remove(ctx: Context, task: String) = NotificationManagerCompat.from(ctx).cancel(id(task))
}
