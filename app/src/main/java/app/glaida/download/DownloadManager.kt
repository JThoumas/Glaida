package app.glaida.download

import android.content.Context
import android.media.MediaScannerConnection
import android.os.SystemClock
import android.util.Log
import app.glaida.GlaidaApp
import app.glaida.R
import app.glaida.data.CopySongs
import app.glaida.data.Folders
import app.glaida.data.LrcLib
import app.glaida.data.Lyrics
import app.glaida.data.MediaFiles
import app.glaida.data.P
import app.glaida.data.UiException
import app.glaida.data.UiText
import app.glaida.data.MediaInfo as FileInfo
import app.glaida.data.Settings
import app.glaida.data.SettingsRepository
import app.glaida.data.Storage
import app.glaida.data.addLyrics
import app.glaida.data.addToCopies
import app.glaida.data.db.AppDatabase
import app.glaida.data.db.Destination
import app.glaida.data.db.HistoryItem
import app.glaida.data.db.LinkedPlaylist
import app.glaida.data.db.LinkedSong
import app.glaida.data.fileWork
import app.glaida.data.notCopiedText
import app.glaida.update.YtDlpEngine
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Owns the download queue. Lives as long as the process; the service just keeps it alive. */
class DownloadManager(
    private val ctx: Context,
    private val settings: SettingsRepository,
    private val db: AppDatabase,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val semaphore = Semaphore(2)
    private val jobs = ConcurrentHashMap<String, Job>()

    /** The jobs that use the archive of a linked playlist, by its id. A canceled one uses it until it has stopped. */
    private val syncJobs = ConcurrentHashMap<Long, List<Job>>()

    /** The file names that yt-dlp told running syncs, by playlist and archive key. The links only get them at the end. */
    internal val syncNames = ConcurrentHashMap<Long, Map<String, String>>()

    private val noLyrics = NoLyrics(Files.noLyrics(ctx))

    private val _tasks = MutableStateFlow<List<TaskState>>(emptyList())
    val tasks: StateFlow<List<TaskState>> = _tasks

    /** Also the lock for ending a download, so that none is missing here once nothing is active. */
    private val batch = Batch()

    /** Whether notifications are turned on in Settings. */
    val notify: StateFlow<Boolean> = settings.flow.map { it[P.notifications] }.stateIn(scope, SharingStarted.Eagerly, true)

    /** Everything that's active, after what ended since the first of it started. */
    fun current(): List<TaskState> = synchronized(batch) { batch.done() + _tasks.value.filter { it.active } }

    fun enqueue(url: String, info: MediaInfo?, options: DownloadOptions): String {
        val items = itemsOf(info, options)
        val task = TaskState(
            url = url,
            title = info?.title ?: url,
            thumbnail = info?.thumbnail,
            options = options,
            isPlaylist = info?.isPlaylist == true,
            lookedUp = info != null,
            items = items,
            itemsKnown = items.isNotEmpty(),
        )
        _tasks.update { it + task }
        begin(task)
        return task.id
    }

    private fun itemsOf(info: MediaInfo?, o: DownloadOptions): List<TaskItem> =
        if (info?.isPlaylist == true && o.downloadPlaylist && o.type != "command") taskItems(info.entries, o.playlistItems) else emptyList()

    /** Which songs of the playlist the folder in [options] already has. Leaves out those an earlier link knows about. */
    suspend fun findExisting(info: MediaInfo, options: DownloadOptions): ExistingSongs.Matches = withContext(Dispatchers.IO) {
        val sites = info.entries.mapNotNullTo(hashSetOf()) { it.archiveKey?.substringBefore(' ') }
        val files = ExistingSongs.dirs(File(options.destinationPath), info.title, sites, options.playlistSubfolder, settings.snapshot()[P.subdirExtractor])
            .flatMap(MediaFiles::list)
            // A song isn't replaced by its video, or the other way around.
            .filter { MediaFiles.isVideo(it.name) != options.isAudio }
            .map { savedFile(it) }
        // Matched with all songs, so a file that belongs to a known one isn't offered for another.
        val found = ExistingSongs.match(info.entries, files)
        val known = db.playlists().find(options.destinationId, info.url)?.let { archived(Files.playlistArchive(ctx, it.id)) }.orEmpty()
        ExistingSongs.Matches(found.sure - known, found.near.filter { it.song.archiveKey !in known })
    }

    private suspend fun savedFile(f: File) = FileInfo.load(ctx, f).let { ExistingSongs.SavedFile(f, it.title, it.artist, it.durationMs) }

    /** The files that songs of the playlist may be in, also from before the link's options were changed. */
    private suspend fun filesFor(info: MediaInfo, o: DownloadOptions): List<File> {
        val sites = info.entries.mapNotNullTo(hashSetOf()) { it.archiveKey?.substringBefore(' ') }
        val others = db.destinations().getAll().mapTo(hashSetOf()) { it.path }
        // Songs and videos, because the link may have saved the other kind before.
        return ExistingSongs.dirsEver(File(o.destinationPath), info.title, sites, o.playlistSubfolder, others).flatMap(MediaFiles::list)
    }

    /** The songs of the playlist that the link once had in its folder and that aren't there any more. [inFolder] are the [filesFor] it. */
    private suspend fun deleted(info: MediaInfo, o: DownloadOptions, link: LinkedPlaylist, inFolder: List<File>): List<PlaylistEntry> {
        val saved = PlaylistSync.saved(info.entries, archived(Files.playlistArchive(ctx, link.id)))
        if (saved.isEmpty()) return emptyList()
        val files = ExistingSongs.withMoved(inFolder, db.history().forDestination(o.destinationId).map { it.filePath })
        // The names are mostly enough. Reading the tags of a big folder takes a while.
        val unnamed = ExistingSongs.missing(saved, info.entries, files.map { ExistingSongs.SavedFile(it, null, null, 0) })
        return if (unnamed.isEmpty()) unnamed else ExistingSongs.missing(unnamed, info.entries, files.map { savedFile(it) })
    }

    /**
     * The songs of the playlist that are in the folder, with their files. [printed] are the names yt-dlp has just told, by
     * archive key. Without [readTags] it's quick, but doesn't find files that are named differently.
     */
    private suspend fun songs(
        info: MediaInfo, link: LinkedPlaylist, inFolder: List<File>, printed: Map<String, String>, readTags: Boolean = true,
    ): List<LinkedSong> {
        val archive = archived(Files.playlistArchive(ctx, link.id))
        val others = db.playlists().forDestination(link.destinationId).filter { it.id != link.id }.flatMap { it.songs }
        return PlaylistSync.songs(info.entries, archive, printed, link.songs, others, inFolder, if (readTags) ::savedFile else null)
    }

    /** Keeps the [names] that yt-dlp told before a sync was canceled. It doesn't tell them again. */
    private suspend fun saveNames(id: Long, info: MediaInfo, o: DownloadOptions, names: Map<String, String>) = withContext(NonCancellable) {
        if (names.isEmpty()) return@withContext
        // What the cancel is about counts more than this.
        runCatching {
            val link = db.playlists().get(id) ?: return@withContext
            db.playlists().setSongs(id, songs(info, link, filesFor(info, o), names, readTags = false))
        }
        Unit
    }

    /** Looks [link] up and returns its deleted songs. What it throws is a [UiException]. */
    suspend fun findDeleted(link: LinkedPlaylist): List<PlaylistEntry> = withContext(Dispatchers.IO) {
        try {
            val o = optionsOf(link)
            checkFolder(o)
            (ctx.applicationContext as? GlaidaApp)?.awaitReady()
            val info = lookUp(link, settings.snapshot())
            deleted(info, o, link, filesFor(info, o))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw UiException(friendlyError(e), e)
        }
    }

    /** Syncs [link] and downloads the songs with these archive [keys] again. False if a sync of it is queued or running already. */
    fun restore(link: LinkedPlaylist, keys: Set<String>): Boolean {
        val (task, earlier) = addSync(link, again = keys) ?: return false
        begin(task, replaces = earlier)
        return true
    }

    /**
     * Links the playlist to a folder for each of the [links], or updates the link that's there, and syncs it. They have the
     * options for that folder and the archive keys of songs it already has. No sync downloads those.
     */
    suspend fun linkAndSync(info: MediaInfo, links: List<Pair<DownloadOptions, List<String>>>) {
        // The sheet that calls this can go away at any moment, which must not leave a link that was never synced.
        withContext(NonCancellable + Dispatchers.IO) {
            for ((options, existing) in links) {
                // Only the playlist's own options ask about sponsors, so what was chosen there stays.
                val before = db.playlists().find(options.destinationId, info.url)?.let { DownloadOptions.fromJson(it.options) }
                val kept = options.copy(syncSponsors = before?.syncSponsors)
                val link = db.playlists().save(options.destinationId, info.url, info.title, kept.toJson())
                if (existing.isNotEmpty()) Files.playlistArchive(ctx, link.id).appendText(PlaylistSync.linesForExisting(existing))
                sync(link, info.thumbnail, existing.size)
            }
        }
    }

    /** Downloads what's new in [link]. Does nothing while a sync of it is already queued or running. */
    fun sync(link: LinkedPlaylist, thumbnail: String? = null, existing: Int = 0) {
        val (task, earlier) = addSync(link, thumbnail, existing) ?: return
        begin(task, replaces = earlier)
    }

    /** Puts a sync of [link] in the list, and returns it with the ids of those it replaces. Null while one is queued or running. */
    private fun addSync(
        link: LinkedPlaylist, thumbnail: String? = null, existing: Int = 0, again: Set<String> = emptySet(),
    ): Pair<TaskState, List<String>>? {
        val options = DownloadOptions.fromJson(link.options)
        val task = TaskState(
            url = link.url, title = link.title, thumbnail = thumbnail, isPlaylist = true, playlistId = link.id, existing = existing, again = again,
            // Unreadable options are reported by run(), as a failed task the user can see.
            options = options ?: UNREADABLE_OPTIONS.copy(destinationId = link.destinationId),
        )
        // Its earlier results are replaced, so repeated syncs don't pile up on the home screen or in the notification.
        val earlier = _tasks.value.filter { it.isSyncOf(link.id) }
        _tasks.update { list -> if (list.any { it.isSyncOf(link.id) && it.active }) list else list.filterNot { it.isSyncOf(link.id) } + task }
        return if (_tasks.value.none { it.id == task.id }) null else task to earlier.map { it.id }
    }

    private fun TaskState.isSyncOf(playlistId: Long) = this.playlistId == playlistId

    /** What deleting [link] with its songs deletes. [made] are files of a canceled sync of it, which only its task knew. */
    suspend fun filesOf(link: LinkedPlaylist, made: List<File> = emptyList()): PlaylistFiles = withContext(Dispatchers.IO) {
        val folders = db.destinations().getAll()
        val root = folders.find { it.id == link.destinationId }?.let { File(it.path) } ?: return@withContext PlaylistFiles(emptyList(), 0)
        // Folders in this one that are saved in Glaida on their own. What was moved there isn't the playlist's any more.
        fun isHere(path: String) = Folders.holding(path, folders)?.let { File(it.path) } == root
        val links = db.playlists().forDestination(link.destinationId).map { l ->
            val sites = l.songs.mapTo(hashSetOf()) { it.key.substringBefore(' ') }
            val dirs = ExistingSongs.dirs(root, l.title, sites, subfolder = true, bySite = true).filter { isHere("${it.path}/") }
            val inSubfolder = DownloadOptions.fromJson(l.options)?.playlistSubfolder == true
            // What a sync of another playlist has found by now is that one's too.
            val found = if (l.id == link.id) emptyList() else syncNames[l.id].orEmpty().map { (key, name) -> LinkedSong(key, name) }
            PlaylistFiles.of(l.copy(songs = l.songs + found), (if (inSubfolder) dirs.reversed() else dirs).map(MediaFiles::list))
        }
        val (own, others) = links.partition { it.link.id == link.id }
        if (own.isEmpty()) return@withContext PlaylistFiles(emptyList(), 0)
        // A sync that's running only tells the history and the link at its end.
        val syncing = links.flatMap { l -> _tasks.value.filter { it.isSyncOf(l.link.id) }.flatMap { it.created }.map { File(it) to l.link.url } }
        val saved = (db.history().inDir(root.path).map { File(it.filePath!!) to it.url } + syncing + made.map { it to link.url })
            .filter { (f, _) -> isHere(f.path) && MediaFiles.isMedia(f.name) && f.isFile }
        PlaylistFiles.choose(own.single(), others, saved, PlaylistSync.hadBefore(archived(Files.playlistArchive(ctx, link.id))))
    }

    /** Unlinks [link] and has [delete] delete the songs that came from it. */
    suspend fun deleteWith(link: LinkedPlaylist, delete: suspend (List<File>) -> Unit) {
        // Not with the lock, because a sync takes it for its last steps.
        val made = stopSync(link)
        fileWork.withLock {
            delete(filesOf(link, made).files)
            // Last, because it forgets which ones they are. If the app is closed before, the playlist can be deleted again.
            unlink(link)
        }
    }

    /**
     * Cancels the syncs of [link] and returns the files they made. It waits until they have stopped, however long that takes, so
     * none saves a file afterwards.
     */
    suspend fun stopSync(link: LinkedPlaylist): List<File> {
        _tasks.value.filter { it.isSyncOf(link.id) && it.active }.forEach { cancel(it.id) }
        syncJobs[link.id].orEmpty().joinAll()
        val made = _tasks.value.filter { it.isSyncOf(link.id) }.flatMap { it.created }.map(::File)
        dropSyncs(listOf(link.id))
        return made
    }

    /** Stops syncing [link] and forgets what it downloaded. The files stay. */
    suspend fun unlink(link: LinkedPlaylist) {
        dropSyncs(listOf(link.id))
        db.playlists().delete(link.id)
        // One that's still stopping could write the archive again.
        syncsStopped(listOf(link.id))
        Files.playlistArchive(ctx, link.id).delete()
        dropUnfinished(listOf(link.id))
    }

    /** Removes a saved folder with its playlist links. The files stay. */
    suspend fun removeFolder(d: Destination) {
        val links = db.playlists().forDestination(d.id).map { it.id }
        dropSyncs(links)
        syncsStopped(links)
        Folders.remove(db, settings, d) { Files.playlistArchive(ctx, it) }
        dropUnfinished(links)
    }

    /** Linked again, a playlist gets another id, so nothing would go on with these. */
    private suspend fun dropUnfinished(playlists: List<Long>) =
        withContext(Dispatchers.IO) { playlists.forEach { Files.playlistTemp(ctx, it).deleteRecursively() } }

    /** Cancels the downloads into the folder with this [id] and waits until they have stopped, so none saves a file afterwards. */
    suspend fun stopInto(id: Long) {
        val active = _tasks.value.filter { it.active && it.options.folders.any { f -> f.id == id } }.map { it.id }
        val running = active.mapNotNull { jobs[it] }
        active.forEach(::cancel)
        withTimeoutOrNull(10_000) { running.joinAll() }
    }

    private fun dropSyncs(playlists: List<Long>) {
        val syncs = _tasks.value.filter { it.playlistId in playlists }
        syncs.filter { it.active }.forEach { cancel(it.id) }
        syncs.forEach { dismiss(it.id) }
    }

    private suspend fun syncsStopped(playlists: List<Long>) = withTimeoutOrNull(10_000) { playlists.flatMap { syncJobs[it].orEmpty() }.joinAll() }

    fun retry(id: String) {
        // A second tap finds it active already.
        val t = _tasks.value.firstOrNull { it.id == id && !it.active } ?: return
        patch(id, TaskState::restarted)
        begin(t)
    }

    fun cancel(id: String) {
        YoutubeDL.getInstance().destroyProcessById(id)
        jobs[id]?.cancel()
        canceled(id)
    }

    /**
     * Runs [block] and returns true, unless a download is queued, running or still stopping. One that is started meanwhile
     * waits until [block] is done, so it has to be quick.
     */
    fun whenIdle(block: () -> Unit): Boolean = synchronized(batch) {
        if (_tasks.value.any { it.active } || jobs.values.any { !it.isCompleted }) return false
        block()
        true
    }

    fun cancelAll() = _tasks.value.filter { it.active }.forEach { cancel(it.id) }

    fun clearFinished() = _tasks.update { list -> list.filter { it.active } }

    fun dismiss(id: String) = _tasks.update { list -> list.filter { it.id != id } }

    /** The files with these paths were deleted, so a download that has none left isn't shown any more. */
    fun forget(gone: Set<String>) = change { it.without(gone) }

    /** Files got a new path, from the old one to the new one. */
    fun moved(paths: Map<String, String>) = change { it.moved(paths) }

    /** The song at [path] got lyrics, or lost them if it [has] none now. */
    fun lyricsChanged(path: String, has: Boolean) = change { it.withLyrics(path, has) }

    /** Also for the ones that have ended and are still to be told in a notification. */
    private fun change(how: (List<TaskState>) -> List<TaskState>) = synchronized(batch) {
        _tasks.update(how)
        batch.change(how)
    }

    private fun patch(id: String, f: (TaskState) -> TaskState) =
        _tasks.update { list -> list.map { if (it.id == id) f(it) else it } }

    /** Starts [task], which is in the list already. */
    private fun begin(task: TaskState, replaces: List<String> = emptyList()) {
        synchronized(batch) {
            batch.forget(replaces + task.id)
            Notifications.removeSummary(ctx)
        }
        DownloadService.start(ctx)
        launch(task)
    }

    /** Every download ends here. */
    private fun end(id: String, change: (TaskState) -> TaskState) = synchronized(batch) {
        patch(id, change)
        _tasks.value.firstOrNull { it.id == id }?.let(batch::end)
        Unit
    }

    /** Shows how all of them went, unless another one has started. The service calls it once its own notification is gone. */
    fun sumUp(): Unit = synchronized(batch) {
        if (_tasks.value.any { it.active }) return
        val all = batch.take()
        if (notify.value) summary(all)?.let { Notifications.finished(ctx, it) }
    }

    private fun launch(task: TaskState) {
        val earlier = task.playlistId?.let { syncJobs[it].orEmpty() } ?: listOfNotNull(jobs[task.id])
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                // A canceled try, or a canceled sync of the same playlist, may still be stopping.
                earlier.joinAll()
                if (task.playlistId != null && task.again.isNotEmpty()) {
                    PlaylistSync.forget(Files.playlistArchive(ctx, task.playlistId), task.again)
                    // Done with, so a retry doesn't download those that it got.
                    patch(task.id) { it.copy(again = emptySet()) }
                }
                semaphore.withPermit {
                    try {
                        run(task)
                    } finally {
                        task.playlistId?.let(syncNames::remove)
                    }
                }
            } catch (e: Throwable) {
                // Once a retry has taken over, what's shown is about that one.
                if (jobs[task.id] !== coroutineContext.job) return@launch
                if (e is CancellationException) canceled(task.id) else fail(task.id, e)
            }
        }
        // Before it starts, because it looks itself up here.
        jobs[task.id] = job
        if (task.playlistId != null) syncJobs[task.playlistId] = earlier.filterNot { it.isCompleted } + job
        job.start()
    }

    /** Locked from the check on, or a download that gets done at this very moment would end up as canceled. */
    private fun canceled(id: String) = synchronized(batch) {
        // Usually twice: when it's asked for, and when it has stopped.
        if (_tasks.value.any { it.id == id && it.active }) end(id) { it.ended(TaskStatus.Canceled, UiText(R.string.canceled)) }
    }

    private fun fail(id: String, e: Throwable) {
        if (e is YoutubeDL.CanceledException) return canceled(id)
        val msg = friendlyError(e)
        end(id) { it.ended(TaskStatus.Failed, null).copy(error = msg) }
    }

    /**
     * Ends a sync. Only a sync that got through counts as one, so a failure keeps the old "last synced" time. [names] are
     * the names of the files yt-dlp told, by archive key.
     */
    private suspend fun finishSync(
        task: TaskState, link: LinkedPlaylist, info: MediaInfo, o: DownloadOptions, result: PlaylistSync.Outcome,
        names: Map<String, String> = emptyMap(),
    ) {
        val inFolder = filesFor(info, o)
        val songs = songs(info, link, inFolder, names)
        val failed = result is PlaylistSync.Outcome.Failed
        // One song that never works must not keep the others from their order, or from their lyrics.
        if (failed) db.playlists().setSongs(link.id, songs)
        val deleted = if (failed) 0 else deleted(info, o, link, inFolder).size
        // Before the lyrics, because those can take minutes, and the playlist is synced without them.
        if (!failed) db.playlists().setSynced(link.id, info.title, System.currentTimeMillis(), songs)
        val newLyrics = getMissingLyrics(task.id, o, info, songs, inFolder)
        if (failed) throw UiException(result.text)
        end(task.id) {
            it.copy(
                status = if (result is PlaylistSync.Outcome.UpToDate) TaskStatus.Skipped else TaskStatus.Done,
                title = info.title, progress = 100f,
                line = PlaylistSync.line(result, task.existing, deleted, newLyrics),
            )
        }
    }

    private fun archived(file: File): Set<String> = if (file.exists()) PlaylistSync.parseArchive(file.readText()) else emptySet()

    /** The app's own text for [e] if it has one, or else what yt-dlp said, which is always in English. */
    private fun friendlyError(e: Throwable): UiText {
        if (e is UiException) return e.text
        val raw = e.message ?: e.javaClass.simpleName
        if (PlaylistSync.isOffline(raw)) return UiText(R.string.no_internet)
        return ErrorLines.reason(raw)?.let { UiText.Plain(it.take(300)) } ?: UiText(R.string.unknown_error)
    }

    /** Resolves the folders by id now, so a retry after a path edit uses the new path. One that was removed gets no copy any more. */
    private suspend fun DownloadOptions.inFolder(): DownloadOptions {
        val others = alsoTo.mapNotNull { t -> db.destinations().get(t.id)?.let { t.copy(name = it.name, path = it.path) } }
        return (db.destinations().get(destinationId)?.let { copy(destinationName = it.name, destinationPath = it.path) } ?: this).copy(alsoTo = others)
    }

    private suspend fun optionsOf(link: LinkedPlaylist): DownloadOptions =
        (DownloadOptions.fromJson(link.options) ?: throw UiException(R.string.error_saved_options))
            .forSync(settings.snapshot()[P.sponsorBlock]).inFolder()

    private fun checkFolder(o: DownloadOptions) {
        if (!Storage.hasAllFilesAccess(ctx)) throw UiException(R.string.error_storage_access, o.destinationName)
        if (!Storage.ensureDir(o.destinationPath)) throw UiException(R.string.error_open_path, o.destinationPath)
    }

    private suspend fun lookUp(link: LinkedPlaylist, s: Settings, processId: String? = null): MediaInfo =
        InfoFetcher.fetch(ctx, link.url, s, processId).also { if (!it.isPlaylist) throw UiException(R.string.error_no_longer_playlist) }

    private suspend fun run(task: TaskState) {
        val s = settings.snapshot()
        patch(task.id) { it.copy(status = TaskStatus.Running, line = UiText(R.string.progress_starting)) }
        val link = task.playlistId?.let { db.playlists().get(it) ?: throw UiException(R.string.error_no_longer_linked) }
        // A sync uses what's saved with the link, so a retry after the playlist was linked again uses the new options.
        val o = if (link == null) task.options.inFolder() else optionsOf(link)
        patch(task.id) { it.copy(options = o) }

        if (!s[P.allowCellular] && ctx.onMobileData()) throw UiException(R.string.error_mobile_data)
        checkFolder(o)

        // A download can be queued while the engine is still being unpacked.
        (ctx.applicationContext as? GlaidaApp)?.awaitReady()

        val linkArchive = link?.let { Files.playlistArchive(ctx, it.id) }
        var plan: PlaylistSync.Plan? = null
        var playlist: MediaInfo? = null
        if (link != null && linkArchive != null) {
            patch(task.id) { it.copy(line = UiText(R.string.progress_checking)) }
            val info = lookUp(link, s, task.id)
            playlist = info
            patch(task.id) { it.copy(thumbnail = it.thumbnail ?: info.thumbnail) }
            plan = PlaylistSync.plan(info.entries, archived(linkArchive))
            if (plan.new.isEmpty()) return finishSync(task, link, info, o, PlaylistSync.upToDate(plan))
        }

        // A playlist subfolder only makes sense for playlists, so find out if this URL is one.
        var isPlaylist = task.isPlaylist
        var lookedUp = task.lookedUp
        var items = plan?.let { taskItems(it.new, o.playlistItems) } ?: if (task.itemsKnown) task.items.map(TaskItem::reset) else emptyList()
        if (needsLookup(task, o, s[P.playlistIndexPrefix])) {
            patch(task.id) { it.copy(line = UiText(R.string.progress_reading)) }
            val info = runCatching { InfoFetcher.fetch(ctx, task.url, s, task.id) }.getOrNull()
            isPlaylist = info?.isPlaylist == true
            lookedUp = info != null
            items = itemsOf(info, o)
            if (info != null) patch(task.id) { it.titled(info.title, info.thumbnail) }
        }
        patch(task.id) { it.copy(items = items, itemsKnown = items.isNotEmpty()) }

        val started = System.currentTimeMillis()
        val printed = linkedSetOf<String>()
        val names = ConcurrentHashMap<String, String>()
        if (link != null) syncNames[link.id] = names
        // The same files with their paths, because two folders can have one with the same name.
        val paths = hashMapOf<String, String>()
        // One playlist can be linked to two folders. Their own temp folders keep parallel syncs of it apart.
        fun request(o: DownloadOptions, short: Boolean) =
            if (link != null) RequestBuilder.build(ctx, task.url, o, s, isPlaylist, linkArchive, Files.playlistTemp(ctx, link.id), short)
            else RequestBuilder.build(ctx, task.url, o, s, isPlaylist, short = short)
        // yt-dlp also prints the path of a file it found already there, which isn't a new download. Lowercase,
        // because shared storage ignores case. Not for a single video, because listing a big folder takes a while.
        val several = mayBePlaylist(task.url, o, isPlaylist, lookedUp)
        val before = if (several) File(o.destinationPath).walkTopDown().filter { it.isFile }.mapTo(hashSetOf()) { it.path.lowercase() } else emptySet()
        // For a single video it's enough to look for its name, once yt-dlp has told that.
        var target: String? = null
        var there = emptySet<String>()
        val made = hashSetOf<String>()
        val told = hashSetOf<String>()

        // A cancel since the lookup had no yt-dlp process to stop, so don't start one now.
        currentCoroutineContext().ensureActive()

        // A custom command prints what it wants, so it's shown as it is.
        val tracker = if (o.type == "command") null else ProgressTracker(items, isVideo = !o.isAudio)
        val messages = StringBuilder()
        var shownAt = 0L
        fun show(everything: Boolean, change: (TaskState) -> TaskState) {
            val now = SystemClock.elapsedRealtime()
            // yt-dlp reports many times a second. Reading and drawing that costs more than it tells.
            if (!everything && now - shownAt < 250) return
            shownAt = now
            patch(task.id) { if (it.active) change(it) else it }
        }

        fun execute(request: YoutubeDLRequest): String {
            val errors = ErrorLines()
            // Errors come in between the rest here, and not at the end, so a song can be marked as soon as it fails.
            val resp = YtDlpEngine.execute(ctx, request, task.id, redirectErrorStream = tracker != null, keepBoth = link == null && tracker != null) { progress, _, raw ->
                val line = errors.next(raw).orEmpty()
                val saved = line.startsWith("/") && File(line).exists()
                if (saved) printed += line
                if (tracker == null) {
                    show(everything = progress < 0) {
                        val at = if (progress >= 0) progress else it.progress
                        it.copy(progress = at, indeterminate = at <= 0, line = line.takeIf { l -> l.isNotEmpty() && !saved }?.let(UiText::Plain) ?: it.line)
                    }
                } else {
                    if (saved) {
                        tracker.key?.let { names[it] = File(line).name; paths[it] = File(line).path }
                        if (target != null && line.lowercase() !in there) made += line
                        val isNew = line.lowercase().let { it !in before && it !in there }
                        // The rest of a playlist can take long, and the song can be deleted or moved meanwhile.
                        if (several && isNew && told.add(line)) saved(task.id, listOf(line), created = listOf(line))
                        tracker.saved(isNew)
                    } else if (!tracker.accept(line) && line.isNotEmpty() && !line.startsWith("frame=") && !line.startsWith("size=")) {
                        messages.appendLine(line)
                        if (line.startsWith("ERROR:")) tracker.error(line)
                    }
                    val file = tracker.file
                    if (!several && file != target) { target = file; there = file?.let { sameName(File(it)) }.orEmpty() }
                    show(everything = !tracker.onlyNumbers) { it.showing(tracker.view()) }
                }
            }
            // What yt-dlp says about itself is for the tracker.
            return if (tracker == null) resp.out else resp.out.lineSequence().filterNot { it.startsWith("[") }.joinToString("\n")
        }

        var failure: Throwable? = null
        var out = ""
        // The refused songs of a playlist are only known if the playlist is.
        val short = ShortRoute.fits(task.url, o, s) && (!several || items.isNotEmpty())
        try {
            out = try {
                execute(request(o, short))
            } catch (e: YoutubeDLException) {
                val (refused, rest) = messages.lines().filter { it.isNotBlank() }.partition(ShortRoute::isRefused)
                if (!short || refused.isEmpty()) throw e
                val again = tracker?.retryRefused().orEmpty()
                if (several && again.isEmpty()) throw e
                messages.clear()
                rest.forEach(messages::appendLine)
                // A cancel between the two has no process to stop.
                currentCoroutineContext().ensureActive()
                val out = execute(request(if (several) o.copy(playlistItems = again.joinToString(",")) else o, short = false))
                // The other songs that failed still did.
                if (rest.any { it.startsWith("ERROR:") }) throw e
                out
            }
        } catch (e: YoutubeDL.CanceledException) {
            if (link != null && playlist != null) saveNames(link.id, playlist, o, names)
            throw e
        } catch (e: CancellationException) {
            if (link != null && playlist != null) saveNames(link.id, playlist, o, names)
            throw e
        } catch (e: YoutubeDLException) {
            // Its own message is empty when the errors came with the output.
            failure = if (messages.isNotBlank()) YoutubeDLException(messages.toString()) else e
        } catch (e: Throwable) {
            failure = e
        }
        if (tracker != null) {
            tracker.finish()
            patch(task.id) { if (it.active) it.showing(tracker.view()) else it }
        }

        out.lines().map { it.trim() }.filter { it.startsWith("/") && File(it).exists() }.forEach { printed += it }
        val found = producedFiles(o.type, printed.toList()) { newestFiles(o.destinationPath, started) }
        val produced = found.filter { file -> file.lowercase().let { it !in before && it !in there } }

        if (link != null && linkArchive != null && plan != null && playlist != null) {
            if (produced.isNotEmpty()) {
                scanForMedia(produced)
                record(task, o, s, o.folders.first(), produced)
            }
            val error = failure?.let { it.message ?: it.javaClass.simpleName }
            val result = PlaylistSync.outcome(plan, archived(linkArchive), produced.size, !o.isAudio, error)
            (produced - told).let { saved(task.id, it, created = it) }
            try {
                getLyrics(task.id, o, produced.map { listOf(File(it)) }, paths)
                finishSync(task, link, playlist, o, result, names)
                return dropDeleted(task.id, produced)
            } catch (e: CancellationException) {
                saveNames(link.id, playlist, o, names)
                throw e
            }
        }

        if (found.isEmpty()) {
            val skipped = out.contains("has already been recorded in the archive", true) ||
                (failure?.message?.contains("already been recorded", true) == true)
            if (failure != null && !skipped) throw failure
            end(task.id) { it.copy(status = TaskStatus.Skipped, progress = 100f, line = UiText(R.string.already_in_archive)) }
            return
        }

        if (produced.isNotEmpty()) {
            scanForMedia(produced)
            record(task, o, s, o.folders.first(), produced)
        }
        val own = if (several) produced else produced.filter { it in made }
        saved(task.id, produced.ifEmpty { found } - told, created = own - told)
        val copies = copyToOthers(task, o, s, found, RequestBuilder.playlistDir(o, s, isPlaylist))
        // Each song with its new copies, which get the same lyrics.
        val new = found.map { path -> listOfNotNull(File(path).takeIf { path in produced }) + copies.files[path].orEmpty() }.filter { it.isNotEmpty() }
        getLyrics(task.id, o, new, paths)
        end(task.id) {
            val said = if (produced.isEmpty()) alreadyText(o.folders.map { f -> f.name }, copies.into, copies.failed.keys, failure != null)
            else savedText(produced.size, it.items, failure != null)
            it.copy(
                status = if (new.isEmpty()) TaskStatus.Skipped else TaskStatus.Done,
                progress = 100f,
                line = UiText.joined(said, notCopiedText(found.size, copies.failed)),
            )
        }
        dropDeleted(task.id, found, made = own + copies.files.values.flatten().map { it.path })
    }

    /** The new [files] by the path of their original, the names of the folders [into] which there are any, and how many [failed], by folder. */
    private class Copies(val files: Map<String, List<File>>, val into: Set<String>, val failed: Map<String, Int>)

    /**
     * Copies the [songs] in the first folder of [o] to the others, unless those have them already. [playlistDir] is where their
     * paths have the playlist's own subfolder. The songs are saved already, so a copy that fails doesn't make the download fail.
     * The history gets the new copies too, because each can be deleted on its own.
     */
    private suspend fun copyToOthers(task: TaskState, o: DownloadOptions, s: Settings, songs: List<String>, playlistDir: Int?): Copies {
        val id = task.id
        val files = hashMapOf<String, MutableList<File>>()
        val into = linkedSetOf<String>()
        val failed = linkedMapOf<String, Int>()
        if (o.alsoTo.isEmpty()) return Copies(files, emptySet(), failed)
        val job = currentCoroutineContext().job
        val siblings = hashMapOf<File?, List<String>>()
        val listed = historyFiles(songs.map(::File)).toSet()
        try {
            for (to in o.alsoTo) for ((i, path) in songs.withIndex()) {
                val line = if (songs.size > 1) UiText(R.string.copying_to_place, to.name, i + 1, songs.size) else UiText(R.string.copying_to, to.name)
                patch(id) { if (it.active) it.copy(line = line, indeterminate = true) else it }
                val song = File(path)
                val copy = CopySongs.place(song, File(o.destinationPath), File(to.path), playlistDir.takeUnless { to.playlistSubfolder })
                val near = siblings.getOrPut(song.parentFile) { song.parentFile?.list().orEmpty().toList() }
                val outcome = fileWork.withLock {
                    CopySongs.copy(song, copy, near) { job.isActive }.also {
                        // Before the copy can be moved, so its entry moves with it. Also after a cancel, because the copy stays.
                        if (it == CopySongs.Outcome.Copied && song in listed) withContext(NonCancellable) { record(task, o, s, to, listOf(copy.path), listed.size > 1) }
                    }
                }
                if (outcome == CopySongs.Outcome.Failed) failed.merge(to.name, 1, Int::plus)
                else saved(id, listOf(copy.path), created = if (outcome == CopySongs.Outcome.Copied) listOf(copy.path) else emptyList())
                if (outcome == CopySongs.Outcome.Copied) {
                    files.getOrPut(path) { mutableListOf() } += copy
                    into += to.name
                }
                // Only now, because a copy that got done stays, also after a cancel.
                job.ensureActive()
            }
        } finally {
            if (files.isNotEmpty()) scanForMedia(files.values.flatten().map { it.path })
        }
        return Copies(files, into, failed)
    }

    /** The [files] are there before the download ends, so they can be deleted or moved while it still looks for lyrics. */
    private fun saved(id: String, files: List<String>, created: List<String>) = patch(id) { it.saved(files, created) }

    /** Takes a download that just ended off the list if all its [files], or all of those that it [made], were deleted in the meantime. */
    private fun dropDeleted(id: String, files: List<String>, made: List<String> = files) {
        if (files.isNotEmpty()) change { list -> list.filterNot { it.id == id && it.nothingLeft(made) } }
    }

    /**
     * Adds lyrics to the new [files], if [o] asks for them, and shows what came of each song. Each song comes with all its files, and
     * [paths] are those that yt-dlp told, by archive key. They are saved already, so nothing that goes wrong here makes the download
     * fail. They can also be moved, deleted or edited meanwhile, so the task knows from the start on which ones it's about.
     */
    private suspend fun getLyrics(id: String, o: DownloadOptions, files: List<List<File>>, paths: Map<String, String>) {
        if (!o.isAudio || !o.getLyrics) return
        val app = ctx.applicationContext as? GlaidaApp ?: return
        val songs = files.filter { MediaFiles.isMedia(it[0].name) }.associate { all -> all[0].path to all.filter(File::exists) }.filterValues { it.isNotEmpty() }
        if (songs.isEmpty()) return
        // One that was downloaded before can still have its file with lyrics.
        val before = songs.mapValues { (_, all) ->
            SongLyrics(all.associate { f -> f.path to if (runCatching { Lyrics.load(f) }.getOrNull() != null) LyricsResult.Saved else null })
        }
        currentCoroutineContext().ensureActive()
        patch(id) { it.copy(lyrics = before, items = it.items.withFiles(paths, before.keys)) }
        lookUpLyrics(app, id, songs, before.filterValues { it.result == null }.keys.toList())
    }

    /**
     * Adds lyrics to the [songs] of a linked playlist that are [inFolder] without any, if that's turned on in Settings. Returns how
     * many got some. Those that were downloaded just now were looked up already, if [o] asks for it. The card lists the ones that
     * still have none, also those that LRCLIB isn't asked for again yet.
     */
    private suspend fun getMissingLyrics(id: String, o: DownloadOptions, info: MediaInfo, songs: List<LinkedSong>, inFolder: List<File>): Int {
        if (!o.isAudio || !settings.snapshot()[P.syncMissingLyrics]) return 0
        val app = ctx.applicationContext as? GlaidaApp ?: return 0
        val done = _tasks.value.firstOrNull { it.id == id }?.lyrics.orEmpty().values.flatMapTo(hashSetOf()) { l -> l.files.keys.map { it.lowercase() } }
        val without = withoutLyrics(songs, inFolder, done) { Lyrics.load(it) != null }
        currentCoroutineContext().ensureActive()
        if (without.isEmpty()) return 0
        val none = noLyrics.keys()
        val (known, new) = without.partition { FileInfo.key(it) in none }
        patch(id) { t ->
            t.copy(lyrics = t.lyrics + known.associate { it.path to SongLyrics(mapOf(it.path to LyricsResult.None)) } + new.associate { it.path to SongLyrics(mapOf(it.path to null)) })
        }
        val open = new.associate { it.path to listOf(it) }
        val got = if (open.isEmpty()) 0 else countSongs(lookUpLyrics(app, id, open, open.keys.toList()))
        patch(id) { t -> t.copy(items = t.items.withExisting(without.map { it.path }.filter { t.lyrics[it]?.without != null }, songs, info.entries)) }
        return got
    }

    /**
     * Looks up the lyrics of the [open] ones of these [songs], which the download with this [id] knows already, and saves them.
     * Returns those that got some.
     */
    private suspend fun lookUpLyrics(app: GlaidaApp, id: String, songs: Map<String, List<File>>, open: List<String>): List<String> {
        // Where they are now. A retry that was asked for after a cancel has emptied the list.
        fun now(song: String): List<File> =
            _tasks.value.firstOrNull { it.id == id }?.lyrics?.ifEmpty { null }?.let { l -> l[song]?.files?.keys.orEmpty().map(::File) } ?: songs.getValue(song)
        try {
            val texts = linkedMapOf<String, String>()
            // From before the lookup, because the songs can be edited, moved or downloaded again during it.
            val asked = hashMapOf<File, LrcLib.Song>()
            val keys = hashMapOf<String, List<String>>()
            val none = mutableListOf<String>()
            var unsaved = emptySet<File>()
            suspend fun about(song: String): LrcLib.Song {
                val files = now(song)
                keys[song] = files.map(FileInfo::key)
                return LrcLib.song(ctx, files.first()).also { asked[files.first()] = it }
            }
            val found = try {
                findLyrics(open, ::about, LrcLib::search, texts, { song, r -> if (r == LyricsResult.None) none += keys[song].orEmpty() }, RecentLyrics.shared) { n ->
                    val line = if (open.size > 1) UiText(R.string.looking_for_lyrics_place, n, open.size) else UiText(R.string.looking_for_lyrics)
                    patch(id) { if (it.active) it.copy(line = line, indeterminate = true) else it }
                }
            } finally {
                noLyrics.add(none)
                // Also when it's canceled, because the songs are there and aren't looked up again.
                if (texts.isNotEmpty()) {
                    unsaved = withContext(NonCancellable) {
                        val all = texts.flatMap { (song, text) -> now(song).map { it to text } }.toMap()
                        val right = stillFor(all, asked) { LrcLib.song(ctx, it) }
                        app.addLyrics(right) + (all.keys - right.keys)
                    }
                    // The download doesn't wait for the copies from earlier.
                    val done = texts.keys.mapNotNull { now(it).firstOrNull() }
                    app.appScope.launch { app.addToCopies(done) }
                }
            }
            patch(id) { it.withResults(found.results, unsaved.mapTo(hashSetOf()) { f -> f.path }) }
            // Not one that was deleted in the meantime.
            return texts.keys.filter { song -> now(song).any { it.exists() && it !in unsaved } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("DownloadManager", "Lyrics", e)
            // Those that got theirs before it went wrong are known already.
            patch(id) { it.withResults(emptyMap()) }
            return emptyList()
        }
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

    /** Adds the files with the paths in [saved], which are all in the folder [to], to the history. For [several], see [historyItems]. */
    private suspend fun record(task: TaskState, o: DownloadOptions, s: Settings, to: Target, saved: List<String>, several: Boolean = false) {
        if (s[P.privateMode]) return
        // yt-dlp may have told the title and the cover, and that it's a playlist, if this started from a bare link.
        val now = _tasks.value.firstOrNull { it.id == task.id } ?: task
        // One that was deleted while the others still downloaded doesn't belong in the history.
        db.history().insertAll(historyItems(now, o, to, saved.map(::File).filter { it.exists() }, System.currentTimeMillis(), several))
    }

    private companion object {
        val UNREADABLE_OPTIONS = DownloadOptions(
            type = "audio", destinationId = 0, destinationName = "", destinationPath = "", playlistSubfolder = false,
            saveThumbnail = false, embedThumbnail = false, sponsorBlock = false, subtitles = false, videoQuality = "",
            audioFormat = "", audioConvert = "", audioQuality = "", downloadPlaylist = true,
        )
    }
}

private val mediaExt = setOf("mp3", "m4a", "opus", "ogg", "flac", "wav", "aac", "mp4", "mkv", "webm", "mov", "avi", "3gp")

/** Those of the [files] of a download that the history lists: its songs and videos, or one file if it has none. */
internal fun historyFiles(files: List<File>) = files.filter { it.extension.lowercase() in mediaExt }.ifEmpty { files.take(1) }

/**
 * The entries of the history for the [files] that [task] saved in the folder [to]. Each has the name of its file as the title
 * if there are [several], which has to be told if [files] are only some of those that the download has.
 */
internal fun historyItems(task: TaskState, o: DownloadOptions, to: Target, files: List<File>, now: Long, several: Boolean = false): List<HistoryItem> {
    val media = historyFiles(files)
    val ownTitles = several || media.size > 1 || task.isPlaylist
    return media.map { f ->
        HistoryItem(
            title = if (ownTitles) f.nameWithoutExtension else task.title,
            url = task.url,
            thumbnail = if (ownTitles) null else task.thumbnail,
            filePath = f.path,
            destinationName = to.name,
            destinationId = to.id.takeIf { it > 0 },
            isAudio = o.isAudio,
            sizeBytes = f.length(),
            createdAt = now,
        )
    }
}

private fun TaskState.showing(v: ProgressView) = copy(
    progress = v.percent, indeterminate = v.indeterminate, line = v.text, items = v.items, isPlaylist = isPlaylist || v.isPlaylist,
).titled(v.title, v.thumbnail)

/** With a title and a cover, unless it has them already. It starts with its link as the title. */
private fun TaskState.titled(title: String?, thumbnail: String?) =
    copy(title = if (this.title == url) title ?: url else this.title, thumbnail = this.thumbnail ?: thumbnail)

/** Nothing more happens to it, so nor do songs that were still to come. */
private fun TaskState.ended(status: TaskStatus, line: UiText?) = copy(
    status = status, line = line, items = items.map { if (it.status.open) it.copy(status = ItemStatus.Skipped) else it },
)

/**
 * These downloads after the files with the paths in [gone] were deleted. One that ended goes away with its last song or
 * video, or with the last one that it made itself. Active ones stay, and so do those without files, such as failed ones.
 */
internal fun List<TaskState>.without(gone: Set<String>): List<TaskState> {
    // Shared storage ignores case.
    val paths = gone.mapTo(hashSetOf()) { it.lowercase() }
    fun List<String>.anyMedia() = any { MediaFiles.isMedia(File(it).name) }
    return mapNotNull { t ->
        // A song keeps its results as long as one of its copies is there.
        val lyrics = t.lyrics.mapValues { (_, l) -> SongLyrics(l.files.filterKeys { it.lowercase() !in paths }) }.filterValues { it.files.isNotEmpty() }
        val left = t.copy(files = t.files.filter { it.lowercase() !in paths }, created = t.created.filter { it.lowercase() !in paths }, lyrics = lyrics)
        when {
            left.files.size == t.files.size -> left
            t.active -> left
            !left.files.anyMedia() || (t.created.anyMedia() && !left.created.anyMedia()) -> null
            else -> left
        }
    }
}

/** These downloads after files got a new path, from the old one to the new one. */
internal fun List<TaskState>.moved(paths: Map<String, String>): List<TaskState> {
    // Shared storage ignores case.
    val new = paths.mapKeys { it.key.lowercase() }
    fun String.moved() = new[lowercase()] ?: this
    fun List<String>.moved() = map { it.moved() }
    return map { t ->
        t.copy(
            files = t.files.moved(), created = t.created.moved(), lyrics = t.lyrics.mapValues { (_, l) -> SongLyrics(l.files.mapKeys { it.key.moved() }) },
        )
    }
}

/** The paths, in lowercase, of the files next to [file] that have its name, whatever their ending is. */
internal fun sameName(file: File): Set<String> = file.parentFile?.list().orEmpty()
    .filter { it.startsWith("${file.nameWithoutExtension}.", ignoreCase = true) }.mapTo(hashSetOf()) { "${file.parent}/$it".lowercase() }

/**
 * How a download ended whose first folder already had everything. [folders] are the names of all its folders, [copied] of those that
 * got copies, and [failed] of those that some couldn't be copied to. The rest had everything too.
 */
internal fun alreadyText(folders: List<String>, copied: Set<String>, failed: Set<String>, errors: Boolean): UiText {
    val there = folders.take(1) + (folders.drop(1) - copied - failed)
    val said = UiText(if (errors) R.string.already_in_some_failed else R.string.already_in, UiText.Names(there))
    return if (copied.isEmpty()) said else UiText.Joined(listOf(said, UiText(R.string.also_copied_to, UiText.Names(copied.toList()))), " · ")
}

/**
 * The files a download produced: the paths yt-dlp printed, or, only for custom commands, a guess from the
 * folder. Normal downloads never guess, because the folder can hold files from another parallel task.
 */
internal fun producedFiles(type: String, printed: List<String>, guess: () -> List<String>): List<String> =
    printed.ifEmpty { if (type == "command") guess() else emptyList() }
