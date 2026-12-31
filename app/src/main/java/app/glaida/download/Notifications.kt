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
import app.glaida.data.AppLanguage

/** Never more than one: how far the downloads are while they run, and how they went once all of them have ended. */
object Notifications {
    /** Quiet, for when the one that pops up is turned off. */
    private const val CH_PROGRESS = "progress"
    /** Pops up without a sound, because it answers a tap. */
    private const val CH_STARTED = "started"
    private const val CH_FINISHED = "finished"
    /** Up to 1.4.0. It couldn't pop up, and Android doesn't let an app change that later. */
    private const val CH_OLD_DONE = "done"
    const val FOREGROUND_ID = 1
    private const val SUMMARY_ID = 2

    /** Also names them again after a change of the language. Android ignores the rest if they exist. */
    fun createChannels(ctx: Context) {
        val nm = manager(ctx)
        val texts = AppLanguage.context(ctx)
        nm.createNotificationChannel(NotificationChannel(CH_PROGRESS, texts.getString(R.string.channel_active), NotificationManager.IMPORTANCE_LOW))
        // Someone who had turned the old channel off doesn't want its replacements either.
        val off = nm.getNotificationChannel(CH_OLD_DONE)?.importance == NotificationManager.IMPORTANCE_NONE
        val importance = if (off) NotificationManager.IMPORTANCE_NONE else NotificationManager.IMPORTANCE_HIGH
        nm.createNotificationChannel(NotificationChannel(CH_STARTED, texts.getString(R.string.channel_started), importance).apply { setSound(null, null) })
        nm.createNotificationChannel(NotificationChannel(CH_FINISHED, texts.getString(R.string.channel_finished), importance))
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

    private fun manager(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)

    /**
     * For [tasks], those that are active and those that ended in the meantime. It pops up once, unless [popUp] is false or
     * its channel is turned off. Android wants a notification for the service in any case, so then it's a quiet one.
     */
    fun progress(ctx: Context, tasks: List<TaskState>, popUp: Boolean): Notification {
        val r = running(tasks)
        val texts = AppLanguage.context(ctx)
        val off = manager(ctx).getNotificationChannel(CH_STARTED)?.importance == NotificationManager.IMPORTANCE_NONE
        val cancel = PendingIntent.getService(
            ctx, 1, Intent(ctx, DownloadService::class.java).setAction(DownloadService.ACTION_CANCEL_ALL), FLAGS,
        )
        return NotificationCompat.Builder(ctx, if (popUp && !off) CH_STARTED else CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(r.title.text(ctx))
            .setContentText(r.text.text(ctx))
            // Next to the title, because the text is hidden behind the progress bar until it's unfolded.
            .setSubText(if (r.indeterminate) null else texts.getString(R.string.percent, r.percent.toString()))
            .setContentIntent(open(ctx, r.folder))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, texts.getString(R.string.cancel_all), cancel)
            .setProgress(100, r.percent, r.indeterminate)
            .build()
    }

    /** Shows the current progress, unless nothing is running any more. Then the service is about to remove the notification. */
    fun updateProgress(ctx: Context, downloads: DownloadManager) {
        if (downloads.tasks.value.none { it.active }) return
        manager(ctx).notify(FOREGROUND_ID, progress(ctx, downloads.current(), downloads.notify.value))
    }

    /** False once it was swiped away. */
    fun isRunningShown(ctx: Context) = manager(ctx).activeNotifications.any { it.id == FOREGROUND_ID }

    /** Pops up how the downloads ended. */
    internal fun finished(ctx: Context, s: Summary) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val n = NotificationCompat.Builder(ctx, CH_FINISHED)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(s.title.text(ctx))
            .setContentText(s.text.text(ctx))
            .setStyle(NotificationCompat.BigTextStyle().bigText(s.details.text(ctx)))
            .setContentIntent(open(ctx, s.folder))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(SUMMARY_ID, n)
    }

    fun removeSummary(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(SUMMARY_ID)
}
