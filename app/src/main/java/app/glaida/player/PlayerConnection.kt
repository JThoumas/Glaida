package app.glaida.player

import android.content.ComponentName
import android.media.AudioManager
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.glaida.GlaidaApp
import app.glaida.data.MediaFiles
import app.glaida.data.MediaInfo
import app.glaida.data.P
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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
    val shuffle: Boolean = false,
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

    private val audio = app.getSystemService(AudioManager::class.java)
    private val scope = MainScope()
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var requeue: Job? = null

    private var jumps = 0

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
        // The service follows the saved mode; see PlaybackService.
        scope.launch { _mode.drop(1).collect { withContext(NonCancellable) { app.settings.set(P.playMode, it.id) } } }
    }

    fun release() {
        scope.cancel()
        controller?.removeListener(listener)
        future?.let { MediaController.releaseFuture(it) }
        future = null; controller = null
        _state.value = NowPlaying()
    }

    /** Current position in ms, read on demand because it changes continuously. */
    val positionMs: Long get() = controller?.currentPosition ?: 0L

    /** Queues all of [files] and starts playing at [start]. The other folders follow if the mode plays them too. */
    fun playFolder(files: List<File>, start: Int) {
        val c = controller ?: return
        requeue?.cancel()
        c.setMediaItems(files.map(::itemFor), start.coerceIn(0, (files.size - 1).coerceAtLeast(0)), 0L)
        c.prepare()
        c.play()
        if (mode.value.allFolders) matchQueueToMode()
    }

    /** Stops playing and empties the queue, which also takes the notification away. */
    fun close() {
        requeue?.cancel()
        controller?.run { stop(); clearMediaItems() }
    }

    fun togglePlay() { controller?.run { if (isPlaying) pause() else { if (playbackState == Player.STATE_ENDED) seekTo(0); recover(); play() } } }
    fun next() { controller?.run { seekToNextMediaItem(); recover() } }
    /** Goes back to the start of the song, or to the previous one when it has only just started. */
    fun previous() { controller?.run { seekToPrevious(); recover() } }
    fun previousSong() { controller?.run { seekToPreviousMediaItem(); recover() } }
    fun seekTo(ms: Long) { controller?.seekTo(ms) }
    fun toggleShuffle() { controller?.run { shuffleModeEnabled = !shuffleModeEnabled } }

    /** A file that can't be played stops the player until it's prepared again, also for the songs after it. */
    private fun MediaController.recover() { if (playbackState == Player.STATE_IDLE) prepare() }

    /** Media3 only lets controllers read the phone's volume, not set it. */
    fun setVolume(level: Int) { audio.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0) }

    fun nextMode() {
        _mode.value = mode.value.next()
        matchQueueToMode()
    }

    /** Adds or removes the other folders' files around the current song, which keeps playing. */
    private fun matchQueueToMode() {
        requeue?.cancel()
        requeue = scope.launch {
            while (true) {
                val folder = currentFolder() ?: return@launch
                val target = withContext(Dispatchers.IO) { queueFor(folder) }
                // The song may have changed to one in another folder in the meantime.
                if (currentFolder() == folder) return@launch apply(target)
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

    private fun currentFolder(): File? = controller?.currentMediaItem?.let { File(it.mediaId).parentFile }

    private suspend fun queueFor(folder: File): List<String> {
        val own = MediaFiles.list(folder).map { it.path }
        if (!mode.value.allFolders) return own
        val saved = app.db.destinations().getAll().map { File(it.path) }
        val all = saved.map { dir -> if (dir == folder) own else MediaFiles.list(dir).map { it.path } }
        // Playing from a folder that is no longer saved: it goes first.
        return PlayQueue.allFolders(if (folder in saved) all else listOf(own) + all)
    }

    private fun apply(target: List<String>) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        val change = PlayQueue.change((0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }, c.currentMediaItemIndex, target)
        if (change.keep.last < c.mediaItemCount - 1) c.removeMediaItems(change.keep.last + 1, c.mediaItemCount)
        if (change.keep.first > 0) c.removeMediaItems(0, change.keep.first)
        if (change.after.isNotEmpty()) c.addMediaItems(change.after.map { itemFor(File(it)) })
        if (change.before.isNotEmpty()) c.addMediaItems(0, change.before.map { itemFor(File(it)) })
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
            shuffle = p.shuffleModeEnabled,
            jumps = jumps,
            connected = true,
        )
    }

    /**
     * The id carries the path (the service turns it back into a URI). Title and artwork come from what's
     * already cached; anything missing is filled in by the player from the file's own tags.
     */
    private fun itemFor(f: File): MediaItem {
        val info = MediaInfo.peek(f)
        val meta = MediaMetadata.Builder()
            .setTitle(info?.title)
            .setArtist(info?.artist)
            .setArtworkUri(info?.art?.let(Uri::fromFile))
            .build()
        return MediaItem.Builder().setMediaId(f.path).setMediaMetadata(meta).build()
    }
}
