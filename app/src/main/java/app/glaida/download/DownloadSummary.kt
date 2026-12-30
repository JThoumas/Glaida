package app.glaida.download

/** What the notification says while something is downloading. [folder] is what a tap opens, or null for just the app. */
internal data class Running(val title: String, val text: String, val percent: Int, val indeterminate: Boolean, val folder: Long?)

/** What the notification says once everything has ended. [details] is what it shows when it's unfolded. */
internal data class Summary(val title: String, val text: String, val details: String, val folder: Long?)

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
        return Running(now?.title ?: "Glaida", now?.line.orEmpty().ifEmpty { "Waiting…" }, now?.progress?.toInt() ?: 0, now?.indeterminate ?: true, folder(tasks))
    }
    val percent = tasks.map { if (it.active) it.progress else 100f }.average()
    return Running("${tasks.size} downloads", now?.title.orEmpty(), percent.toInt(), percent <= 0, folder(tasks))
}

/** How these downloads ended, or null when there's nothing to tell, because all of them were canceled. */
internal fun summary(tasks: List<TaskState>): Summary? {
    fun having(status: TaskStatus) = tasks.filter { it.status == status }
    val failed = having(TaskStatus.Failed)
    val saved = having(TaskStatus.Done)
    val skipped = having(TaskStatus.Skipped)
    val all = failed + saved + skipped
    val one = all.singleOrNull() ?: return if (all.isEmpty()) null else Summary(
        title = listOf(saved to "saved", skipped to (if (skipped.all { it.playlistId != null }) "up to date" else "already downloaded"), failed to "failed")
            .filter { it.first.isNotEmpty() }.joinToString { (some, what) -> "${some.size} $what" },
        text = all.joinToString { it.title },
        details = all.joinToString("\n") { t ->
            val more = if (t.status == TaskStatus.Failed) t.error else t.line.takeIf { t.isPlaylist || t.playlistId != null }
            if (more.isNullOrBlank()) t.title else "${t.title}: $more"
        },
        folder = folder(all),
    )
    val details = if ((one.isPlaylist || one.options.alsoTo.isNotEmpty()) && one.line.isNotBlank()) "${one.title}\n${one.line}" else one.title
    return when {
        one.status == TaskStatus.Failed -> Summary("Download failed", one.title, "${one.title}\n${one.error.orEmpty()}", folder(all))
        one.playlistId != null -> Summary(one.title, one.line, one.line, folder(all))
        one.status == TaskStatus.Done -> Summary("Saved to ${one.savedTo}", one.title, details, folder(all))
        else -> Summary("Already downloaded", one.title, details, folder(all))
    }
}
