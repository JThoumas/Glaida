package app.glaida.download

import android.content.Context
import android.media.MediaScannerConnection
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import app.glaida.data.P
import app.glaida.data.SettingsRepository
import app.glaida.data.Storage
import app.glaida.data.db.AppDatabase
import app.glaida.data.db.HistoryItem
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File

/** Owns the download queue. Lives as long as the process; the service just keeps it alive. */
class DownloadManager(
    private val ctx: Context,
    private val settings: SettingsRepository,
    private val db: AppDatabase,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val semaphore = Semaphore(2)
    private val jobs = mutableMapOf<String, Job>()

    private val _tasks = MutableStateFlow<List<TaskState>>(emptyList())
    val tasks: StateFlow<List<TaskState>> = _tasks

    fun enqueue(url: String, info: MediaInfo?, options: DownloadOptions): String {
        val task = TaskState(
            url = url,
            title = info?.title ?: url,
            thumbnail = info?.thumbnail,
            options = options,
            isPlaylist = info?.isPlaylist == true,
        )
        _tasks.update { it + task }
        DownloadService.start(ctx)
        launch(task)
        return task.id
    }

    fun retry(id: String) {
        val t = _tasks.value.firstOrNull { it.id == id } ?: return
        patch(id) { it.copy(status = TaskStatus.Queued, progress = 0f, error = null, line = "") }
        launch(t)
        DownloadService.start(ctx)
    }

    fun cancel(id: String) {
        YoutubeDL.getInstance().destroyProcessById(id)
        jobs[id]?.cancel()
        patch(id) { if (it.active) it.copy(status = TaskStatus.Canceled, line = "Canceled") else it }
    }

    fun cancelAll() = _tasks.value.filter { it.active }.forEach { cancel(it.id) }

    fun clearFinished() = _tasks.update { list -> list.filter { it.active } }

    fun dismiss(id: String) = _tasks.update { list -> list.filter { it.id != id } }

    private fun patch(id: String, f: (TaskState) -> TaskState) =
        _tasks.update { list -> list.map { if (it.id == id) f(it) else it } }

    private fun launch(task: TaskState) {
        jobs[task.id] = scope.launch {
            semaphore.withPermit {
                if (_tasks.value.firstOrNull { it.id == task.id }?.status == TaskStatus.Canceled) return@withPermit
                try {
                    run(task)
                } catch (e: CancellationException) {
                    patch(task.id) { it.copy(status = TaskStatus.Canceled, line = "Canceled") }
                } catch (e: Throwable) {
                    fail(task.id, e)
                }
            }
        }
    }

    private suspend fun fail(id: String, e: Throwable) {
        if (e is YoutubeDL.CanceledException) {
            patch(id) { it.copy(status = TaskStatus.Canceled, line = "Canceled") }
            return
        }
        val msg = friendlyError(e.message ?: e.javaClass.simpleName)
        patch(id) { it.copy(status = TaskStatus.Failed, error = msg) }
        notifyFinished(id)
    }

    /** Posts the finished/failed notification unless the user turned notifications off. */
    private suspend fun notifyFinished(id: String) {
        if (!settings.snapshot()[P.notifications]) return
        _tasks.value.firstOrNull { it.id == id }?.let { Notifications.finished(ctx, it) }
    }

    private fun friendlyError(raw: String): String {
        val line = raw.lines().lastOrNull { it.contains("ERROR", true) } ?: raw.lines().lastOrNull { it.isNotBlank() } ?: raw
        return line.substringAfter("ERROR:").trim().take(300)
    }

    private fun onMobileData(): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private suspend fun run(task: TaskState) {
        val s = settings.snapshot()
        // Resolve the folder by id now, so a retry after a path edit uses the new path.
        val o = db.destinations().get(task.options.destinationId)
            ?.let { task.options.copy(destinationName = it.name, destinationPath = it.path) } ?: task.options
        patch(task.id) { it.copy(status = TaskStatus.Running, line = "Starting…") }

        if (!s[P.allowCellular] && onMobileData()) error("Downloads over mobile data are turned off in Settings.")
        if (!Storage.hasAllFilesAccess(ctx)) error("Glaida needs storage access to save into ${o.destinationName}. Grant it in the Folders tab.")
        if (!Storage.ensureDir(o.destinationPath)) error("Couldn't create or open ${o.destinationPath}")

        // A playlist subfolder only makes sense for playlists, so find out if this URL is one.
        var isPlaylist = task.isPlaylist
        if (!isPlaylist && o.type != "command" && o.downloadPlaylist &&
            (o.playlistSubfolder || s[P.playlistIndexPrefix])
        ) {
            isPlaylist = runCatching { InfoFetcher.fetch(ctx, task.url, s).isPlaylist }.getOrDefault(false)
        }

        val started = System.currentTimeMillis()
        val printed = linkedSetOf<String>()
        val request = RequestBuilder.build(ctx, task.url, o, s, isPlaylist)

        var failure: Throwable? = null
        var out = ""
        try {
            val resp = YoutubeDL.getInstance().execute(request, task.id) { progress, eta, line ->
                if (line.startsWith("/") && File(line.trim()).exists()) printed += line.trim()
                patch(task.id) {
                    it.copy(
                        progress = if (progress >= 0) progress else it.progress,
                        etaSec = eta,
                        line = line.takeIf { l -> l.isNotBlank() && !l.startsWith("/") } ?: it.line,
                    )
                }
            }
            out = resp.out
        } catch (e: YoutubeDL.CanceledException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            failure = e
        }

        out.lines().map { it.trim() }.filter { it.startsWith("/") && File(it).exists() }.forEach { printed += it }
        val produced = producedFiles(o.type, printed.toList()) { newestFiles(o.destinationPath, started) }

        if (produced.isEmpty()) {
            val skipped = out.contains("has already been recorded in the archive", true) ||
                (failure?.message?.contains("already been recorded", true) == true)
            if (failure != null && !skipped) throw failure
            patch(task.id) {
                it.copy(status = TaskStatus.Skipped, progress = 100f, line = "Already in your download archive")
            }
            notifyFinished(task.id)
            return
        }

        scanForMedia(produced)
        if (!s[P.privateMode]) record(task, o, produced)
        patch(task.id) {
            it.copy(
                status = TaskStatus.Done, progress = 100f, files = produced,
                line = if (failure != null) "Finished with some items skipped" else "Saved",
            )
        }
        notifyFinished(task.id)
    }

    /** Fallback when yt-dlp printed no paths (custom commands): files touched since the download began. */
    private fun newestFiles(dir: String, since: Long): List<String> =
        File(dir).walkTopDown().maxDepth(3).filter { it.isFile && it.lastModified() >= since - 2000 && !it.name.endsWith(".part") }
            .map { it.absolutePath }.toList()

    /** Tell Android's media index (and so Poweramp) about every new file and its thumbnail/subtitle siblings. */
    private fun scanForMedia(files: List<String>) {
        val all = linkedSetOf<String>()
        files.forEach { path ->
            val f = File(path)
            all += path
            val stem = f.nameWithoutExtension
            f.parentFile?.listFiles()?.filter { it.isFile && it.name.startsWith(stem) && it.absolutePath != path }
                ?.forEach { all += it.absolutePath }
        }
        MediaScannerConnection.scanFile(ctx, all.toTypedArray(), null, null)
    }

    private suspend fun record(task: TaskState, o: DownloadOptions, files: List<String>) {
        val mediaExt = setOf("mp3", "m4a", "opus", "ogg", "flac", "wav", "aac", "mp4", "mkv", "webm", "mov", "avi", "3gp")
        files.filter { File(it).extension.lowercase() in mediaExt }.ifEmpty { files.take(1) }.forEach { path ->
            val f = File(path)
            db.history().insert(
                HistoryItem(
                    title = if (files.size > 1) f.nameWithoutExtension else task.title,
                    url = task.url,
                    thumbnail = if (files.size > 1) null else task.thumbnail,
                    filePath = path,
                    destinationName = o.destinationName,
                    destinationId = o.destinationId.takeIf { it > 0 },
                    isAudio = o.isAudio,
                    sizeBytes = f.length(),
                    createdAt = System.currentTimeMillis(),
                )
            )
        }
    }
}

/**
 * The files a download produced: the paths yt-dlp printed, or, only for custom commands, a guess from the
 * folder. Normal downloads never guess, because the folder can hold files from another parallel task.
 */
internal fun producedFiles(type: String, printed: List<String>, guess: () -> List<String>): List<String> =
    printed.ifEmpty { if (type == "command") guess() else emptyList() }
