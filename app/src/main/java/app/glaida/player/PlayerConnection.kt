package app.glaida.player

import android.content.ComponentName
import android.media.AudioManager
import android.os.Bundle
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import app.glaida.GlaidaApp
import app.glaida.R
import app.glaida.data.Folders
import app.glaida.data.MediaFiles
import app.glaida.data.MediaInfo
import app.glaida.data.P
import app.glaida.data.SongOrder
import app.glaida.data.UiText
import com.google.common.util.concurrent.ListenableFuture
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the mini player and the full player show. [path] is null when nothing is queued. */
data class NowPlaying(
    val path: String? = null,
    val title: String = "",
    val artist: String? = null,
    val isPlaying: Boolean = false,
    val durationMs: Long = 0L,
    /** The songs that a swipe on the cover goes to. */
    val previousPath: String? = null,
    val nextPath: String? = null,
    /** Whether the player was asked for the previous song to get to this one. Only known if this app asked. */
    val wentBack: Boolean = false,
    /** Which song of the queue it is, counted from 1 in the order they play, and how many there are. */
    val place: Int = 0,
    val count: Int = 0,
    /** Goes up whenever the position jumps (a seek, from here or the notification), so the UI reads it again. */
    val jumps: Int = 0,
    /** False until the player service has answered, so no [path] doesn't mean yet that nothing is queued. */
    val connected: Boolean = false,
)

/** The phone's media volume, in the steps the phone has. */
data class DeviceVolume(val level: Int, val min: Int, val max: Int)

/**
 * The UI's link to [PlaybackService] through a [MediaController]. Calls made before the controller has
 * connected are dropped; that window is a few milliseconds after the activity starts.
 */
class PlayerConnection(private val app: GlaidaApp, mode: PlayMode) {
    private val _state = MutableStateFlow(NowPlaying())
    val state: StateFlow<NowPlaying> = _state.asStateFlow()

    /** Null when the phone's volume can't be changed from here. */
    private val _volume = MutableStateFlow<DeviceVolume?>(null)
    val volume: StateFlow<DeviceVolume?> = _volume.asStateFlow()

    private val _mode = MutableStateFlow(mode)
    val mode: StateFlow<PlayMode> = _mode.asStateFlow()

    private val shuffleOn = MutableStateFlow(false)
    private val shufflePicked = MutableStateFlow(ShuffleMode.ALL)

    private val audio = app.getSystemService(AudioManager::class.java)
    private val scope = MainScope()
    val shuffle: StateFlow<ShuffleMode> = combine(shuffleOn, shufflePicked, _mode, ShuffleMode::now).stateIn(scope, SharingStarted.Eagerly, ShuffleMode.OFF)
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var requeue: Job? = null
    /** The order that the service was last asked for, since a folder was played. */
    private var sent: List<String>? = null

    private var jumps = 0
    private var goingBack = false

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_POSITION_DISCONTINUITY)) jumps++
            publish(player)
        }
    }

    fun connect() {
        if (future != null) return
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val f = MediaController.Builder(app, token).buildAsync()
        future = f
        f.addListener({
            val c = runCatching { f.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(listener)
            publish(c)
        }, ContextCompat.getMainExecutor(app))
        scope.launch { app.deletedFiles.collect(::remove) }
        // Songs play in the order the folders show them in.
        scope.launch {
            combine(app.settings.flow, app.db.playlists().observeAll()) { s, links ->
                SongOrder.of(s) to links.groupBy { it.destinationId }.mapValues { SongOrder.of(s, links = it.value).names }.filterValues { it.isNotEmpty() }
            }.distinctUntilChanged().drop(1).collect { matchQueue() }
        }
        scope.launch { app.db.orders().observeAll().distinctUntilChanged().drop(1).collect { matchQueue() } }
        // A new title or artist can change the order.
        scope.launch { app.changedFiles.collect { matchQueue() } }
        // The service follows the saved mode; see PlaybackService.
        scope.launch { _mode.drop(1).collect { withContext(NonCancellable) { app.settings.set(P.playMode, it.id) } } }
        // The service changes it too, when a car or a headset does.
        scope.launch {
            app.settings.flow.map { it[P.shuffle] to ShuffleMode.of(it[P.shufflePicked]) }.distinctUntilChanged()
                .collect { (on, picked) -> shuffleOn.value = on; shufflePicked.value = picked }
        }
    }

    fun release() {
        scope.cancel()
        controller?.removeListener(listener)
        future?.let { MediaController.releaseFuture(it) }
        future = null; controller = null
        _state.value = NowPlaying()
    }

    /** The paths of all songs in the queue. */
    val queue: List<String> get() = controller?.let { c -> (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId } }.orEmpty()

    /** Current position in ms, read on demand because it changes continuously. */
    val positionMs: Long get() = controller?.currentPosition ?: 0L

    /** Queues all of [files] and starts playing at [start]. The other folders follow if the mode plays them too. */
    fun playFolder(files: List<File>, start: Int) {
        val c = controller ?: return
        requeue?.cancel()
        sent = null
        c.setMediaItems(files.map { QueueEditor.itemFor(it.path) }, start.coerceIn(0, (files.size - 1).coerceAtLeast(0)), 0L)
        c.prepare()
        c.play()
        // Also for one folder: from History, or tapped before the list was sorted, the files come by name.
        matchQueue()
    }

    /** Plays [files] after the current song. With nothing queued, they start right away. */
    fun playNext(files: List<File>) = add(files, next = true)

    /** Plays [files] after everything else in the queue. With nothing queued, they start right away. */
    fun addToQueue(files: List<File>) = add(files, next = false)

    private fun add(files: List<File>, next: Boolean) {
        val c = controller ?: return
        val starts = c.mediaItemCount == 0
        val args = Bundle().apply { putStringArrayList(QueueCommands.PATHS, ArrayList(files.map { it.path })) }
        val result = c.sendCustomCommand(if (next) QueueCommands.PLAY_NEXT else QueueCommands.ADD_TO_QUEUE, args)
        result.addListener({
            val ok = runCatching { result.get().resultCode == SessionResult.RESULT_SUCCESS }.getOrDefault(false)
            if (!ok || !starts) Toast.makeText(app, (if (ok) queuedText(files.size, next) else UiText(R.string.file_gone)).text(app), Toast.LENGTH_SHORT).show()
        }, ContextCompat.getMainExecutor(app))
    }

    /** Stops playing and empties the queue, which also takes the notification away. */
    fun close() {
        requeue?.cancel()
        controller?.run { stop(); clearMediaItems() }
    }

    fun togglePlay() { controller?.run { if (isPlaying) pause() else { if (playbackState == Player.STATE_ENDED) seekTo(0); recover(); play() } } }
    fun next() { controller?.run { goingBack = false; seekToNextMediaItem(); recover() } }
    /** Goes back to the start of the song, or to the previous one when it has only just started. */
    fun previous() { controller?.run { goingBack = true; seekToPrevious(); recover() } }
    fun previousSong() { controller?.run { goingBack = true; seekToPreviousMediaItem(); recover() } }
    fun seekTo(ms: Long) { controller?.seekTo(ms) }

    /** Turns shuffle off, or on as it was last picked. Returns what it does now. */
    fun toggleShuffle(): ShuffleMode {
        val on = !shuffleOn.value
        shuffleOn.value = on
        scope.launch { withContext(NonCancellable) { app.settings.setShuffle(on) } }
        return ShuffleMode.now(on, shufflePicked.value, mode.value)
    }

    /** One that mixes folders needs all of them in the queue. */
    fun setShuffle(new: ShuffleMode) {
        if (new.allFolders) setMode(mode.value.withAllFolders())
        val on = new != ShuffleMode.OFF
        shuffleOn.value = on
        if (on) shufflePicked.value = new
        scope.launch { withContext(NonCancellable) { app.settings.setShuffle(on, new.id.takeIf { on }) } }
    }

    /** After an error the player does nothing until it's prepared again. [BrokenSongs] does that only if there's a song to go on with. */
    private fun MediaController.recover() { if (playbackState == Player.STATE_IDLE) prepare() }

    /** Media3 only lets controllers read the phone's volume, not set it. */
    fun setVolume(level: Int) { audio.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0) }

    fun nextMode() = setMode(mode.value.next())

    fun setMode(new: PlayMode) {
        if (new == mode.value) return
        _mode.value = new
        matchQueue()
    }

    /** Makes the queue follow the mode and the order of the songs, around the current one, which keeps playing. */
    private fun matchQueue() {
        requeue?.cancel()
        requeue = scope.launch {
            while (true) {
                val folder = currentFolder() ?: return@launch
                val target = withContext(Dispatchers.IO) { queueFor(folder) }
                // The song may have changed to one in another folder in the meantime.
                if (currentFolder() == folder) return@launch change(target, folder)
            }
        }
    }

    /** Takes deleted files out of the queue. If one of them is playing, the next song that's left follows. */
    private fun remove(paths: Set<String>) {
        val c = controller ?: return
        val current = c.currentMediaItem?.mediaId
        for (i in c.mediaItemCount - 1 downTo 0) if (c.getMediaItemAt(i).mediaId in paths) c.removeMediaItem(i)
        if (current in paths) c.recover()
    }

    private fun currentFolder(): File? = controller?.let(QueueEditor::folderOf)

    private suspend fun queueFor(folder: File): List<String> {
        val settings = app.settings.snapshot()
        val orders = app.db.orders().getAll().associateBy { it.destinationId }
        val links = app.db.playlists().getAll().groupBy { it.destinationId }
        val folders = app.db.destinations().getAll()
        val saved = folders.associate { File(it.path) to SongOrder.of(settings, orders[it.id], links[it.id].orEmpty()) }
        // A playlist can have a subfolder of its own, which plays from History. The links are those of the folder it's in.
        fun inside(dir: File) = SongOrder.of(settings, links = Folders.holding(dir.path, folders)?.let { links[it.id] }.orEmpty())
        suspend fun list(dir: File) = (saved[dir] ?: inside(dir)).list(app, dir).map { it.path }
        val own = list(folder)
        if (!mode.value.allFolders) return own
        val all = saved.keys.map { dir -> if (dir == folder) own else list(dir) }
        // Playing from a folder that is no longer saved: it goes first.
        return PlayQueue.allFolders(if (folder in saved) all else listOf(own) + all)
    }

    private fun change(target: List<String>, folder: File) {
        val c = controller ?: return
        // The queue here is a little behind the service's, so right after another change it can still be the one from before.
        if ((sent ?: target) == target && (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId } == target) return
        sent = target
        val args = Bundle().apply { putStringArrayList(QueueCommands.PATHS, ArrayList(target)); putString(QueueCommands.FOLDER, folder.path) }
        val result = c.sendCustomCommand(QueueCommands.CHANGE, args)
        result.addListener({
            // Another folder was played in the meantime, so that one's files are needed.
            if (runCatching { result.get().resultCode }.getOrNull() == SessionError.ERROR_INVALID_STATE) matchQueue()
        }, ContextCompat.getMainExecutor(app))
    }

    private fun publish(p: Player) {
        _volume.value = if (p.isCommandAvailable(Player.COMMAND_GET_DEVICE_VOLUME) && !audio.isVolumeFixed) {
            DeviceVolume(p.deviceVolume, p.deviceInfo.minVolume, p.deviceInfo.maxVolume).takeIf { it.max > it.min }
        } else null
        val item = p.currentMediaItem
        if (item == null) { _state.value = NowPlaying(connected = true); return }
        val m = p.mediaMetadata
        fun pathAt(i: Int) = if (i in 0 until p.mediaItemCount) p.getMediaItemAt(i).mediaId else null
        _state.value = NowPlaying(
            path = item.mediaId,
            title = m.title?.toString() ?: MediaFiles.baseName(File(item.mediaId).name),
            artist = m.artist?.toString(),
            isPlaying = p.isPlaying,
            durationMs = p.duration.takeIf { it > 0 } ?: 0L,
            previousPath = pathAt(p.previousMediaItemIndex),
            nextPath = pathAt(p.nextMediaItemIndex),
            wentBack = if (item.mediaId == _state.value.path) _state.value.wentBack else goingBack,
            place = placeInQueue(p),
            count = p.mediaItemCount,
            jumps = jumps,
            connected = true,
        )
        goingBack = false // Also when it only went back to the start of the song.
    }
}

/** Counted from 1, in the order that shuffle plays the songs if it's on. */
internal fun placeInQueue(p: Player): Int {
    val t = p.currentTimeline
    return generateSequence(p.currentMediaItemIndex) { i -> t.getPreviousWindowIndex(i, Player.REPEAT_MODE_OFF, p.shuffleModeEnabled).takeIf { it != C.INDEX_UNSET } }
        .take(p.mediaItemCount).count()
}

/** Says what happened to [count] songs, because the queue itself is nowhere to be seen. */
internal fun queuedText(count: Int, next: Boolean): UiText = when {
    count == 1 -> UiText(if (next) R.string.plays_next else R.string.added_to_queue)
    else -> UiText.count(if (next) R.plurals.songs_play_next else R.plurals.added_songs_to_queue, count)
}
