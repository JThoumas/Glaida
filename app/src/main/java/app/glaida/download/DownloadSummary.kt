package app.glaida.download

import app.glaida.R
import app.glaida.data.UiText

/** What the notification says while something is downloading. [folder] is what a tap opens, or null for just the app. */
internal data class Running(val title: UiText, val text: UiText, val percent: Int, val indeterminate: Boolean, val folder: Long?)

/** What the notification says once everything has ended. [details] is what it shows when it's unfolded. */
internal data class Summary(val title: UiText, val text: UiText, val details: UiText, val folder: Long?)

/** The downloads that ended since nothing was active, for the total progress and the summary at the end. */
internal class Batch {
    private val ended = linkedMapOf<String, TaskState>()

    fun end(task: TaskState) { ended[task.id] = task }

    /** Returns all of them and starts over. */
    fun take(): List<TaskState> = ended.values.toList().also { ended.clear() }

    /** These run again, or something newer takes their place. */
    fun forget(ids: Collection<String>) { ended.keys.removeAll(ids.toSet()) }

    /** Files of them were moved or deleted. */
    fun change(how: (List<TaskState>) -> List<TaskState>) {
        val left = how(ended.values.toList())
        ended.clear()
        left.forEach(::end)
    }

    fun done(): List<TaskState> = ended.values.filter { it.status != TaskStatus.Canceled }
}

private fun folder(tasks: List<TaskState>): Long? = tasks.map { it.options.destinationId }.distinct().singleOrNull()?.takeIf { it > 0 }

/** For the downloads that are active and those that ended in the meantime. */
internal fun running(tasks: List<TaskState>): Running {
    val now = tasks.firstOrNull { it.status == TaskStatus.Running } ?: tasks.firstOrNull { it.active }
    if (tasks.size <= 1) {
        return Running(
            now?.let { UiText.Plain(it.title) } ?: UiText(R.string.app_name), now?.line ?: UiText(R.string.download_waiting),
            now?.progress?.toInt() ?: 0, now?.indeterminate ?: true, folder(tasks),
        )
    }
    val percent = tasks.map { if (it.active) it.progress else 100f }.average()
    return Running(UiText.count(R.plurals.downloads_running, tasks.size), UiText.Plain(now?.title.orEmpty()), percent.toInt(), percent <= 0, folder(tasks))
}

/** How these downloads ended, or null when there's nothing to tell, because all of them were canceled. */
internal fun summary(tasks: List<TaskState>): Summary? {
    fun having(status: TaskStatus) = tasks.filter { it.status == status }
    val failed = having(TaskStatus.Failed)
    val saved = having(TaskStatus.Done)
    val skipped = having(TaskStatus.Skipped)
    val all = failed + saved + skipped
    val one = all.singleOrNull() ?: return if (all.isEmpty()) null else Summary(
        title = UiText.Joined(
            listOf(
                saved to R.plurals.downloads_saved,
                skipped to if (skipped.all { it.playlistId != null }) R.plurals.downloads_up_to_date else R.plurals.downloads_already_there,
                failed to R.plurals.downloads_failed,
            ).filter { it.first.isNotEmpty() }.map { (some, what) -> UiText.count(what, some.size) },
            ", ",
        ),
        text = UiText.Plain(all.joinToString { it.title }),
        details = UiText.Joined(
            all.map { t ->
                val more = if (t.status == TaskStatus.Failed) t.error else t.said.takeIf { t.isPlaylist || t.playlistId != null }
                // yt-dlp can fail without saying why.
                if (more == null || more == UiText.Plain("")) UiText.Plain(t.title) else UiText(R.string.title_and_text, t.title, more)
            },
            "\n",
        ),
        folder = folder(all),
    )
    val title = UiText.Plain(one.title)
    fun titleAnd(more: UiText?): UiText = if (more == null || more == UiText.Plain("")) title else UiText.Joined(listOf(title, more), "\n")
    val details = if (one.isPlaylist || one.options.alsoTo.isNotEmpty()) titleAnd(one.said) else title
    return when {
        one.status == TaskStatus.Failed -> Summary(UiText(R.string.download_failed), title, titleAnd(one.error), folder(all))
        one.playlistId != null -> (one.said ?: UiText.Plain("")).let { Summary(title, it, it, folder(all)) }
        one.status == TaskStatus.Done -> Summary(UiText(R.string.saved_to, one.savedTo), title, details, folder(all))
        else -> Summary(UiText(R.string.already_downloaded), title, details, folder(all))
    }
}
