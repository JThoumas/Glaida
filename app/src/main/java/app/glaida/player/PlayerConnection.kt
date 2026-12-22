package app.glaida.player

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.glaida.data.MediaFiles
import app.glaida.data.MediaInfo
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** What the mini player and the player sheet show. [path] is null when nothing is queued. */
data class NowPlaying(
    val path: String? = null,
    val title: String = "",
    val artist: String? = null,
    val isPlaying: Boolean = false,
    val durationMs: Long = 0L,
    val hasNext: Boolean = false,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    /** Goes up whenever the position jumps (a seek, from here or the notification), so the UI reads it again. */
    val jumps: Int = 0,
)

/**
 * The UI's link to [PlaybackService] through a [MediaController]. Calls made before the controller has
 * connected are dropped; that window is a few milliseconds after the activity starts.
 */
class PlayerConnection(private val context: Context) {
    private val _state = MutableStateFlow(NowPlaying())
    val state: StateFlow<NowPlaying> = _state.asStateFlow()

    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    private var jumps = 0

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_POSITION_DISCONTINUITY)) jumps++
            publish(player)
        }
    }

    fun connect() {
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val f = MediaController.Builder(context, token).buildAsync()
        future = f
        f.addListener({
            val c = runCatching { f.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(listener)
            publish(c)
        }, ContextCompat.getMainExecutor(context))
    }

    fun release() {
        controller?.removeListener(listener)
        future?.let { MediaController.releaseFuture(it) }
        future = null; controller = null
        _state.value = NowPlaying()
    }

    /** Current position in ms, read on demand because it changes continuously. */
    val positionMs: Long get() = controller?.currentPosition ?: 0L

    /** Queues all of [files] and starts playing at [start]. */
    fun playFolder(files: List<File>, start: Int) {
        val c = controller ?: return
        c.setMediaItems(files.map(::itemFor), start.coerceIn(0, (files.size - 1).coerceAtLeast(0)), 0L)
        c.prepare()
        c.play()
    }

    fun togglePlay() { controller?.run { if (isPlaying) pause() else { if (playbackState == Player.STATE_ENDED) seekTo(0); play() } } }
    fun next() { controller?.seekToNextMediaItem() }
    fun previous() { controller?.seekToPrevious() }
    fun seekTo(ms: Long) { controller?.seekTo(ms) }
    fun toggleShuffle() { controller?.run { shuffleModeEnabled = !shuffleModeEnabled } }
    fun cycleRepeat() {
        controller?.run {
            repeatMode = when (repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    private fun publish(p: Player) {
        val item = p.currentMediaItem
        if (item == null) { _state.value = NowPlaying(); return }
        val m = p.mediaMetadata
        _state.value = NowPlaying(
            path = item.mediaId,
            title = m.title?.toString() ?: MediaFiles.baseName(File(item.mediaId).name),
            artist = m.artist?.toString(),
            isPlaying = p.isPlaying,
            durationMs = p.duration.takeIf { it > 0 } ?: 0L,
            hasNext = p.hasNextMediaItem(),
            shuffle = p.shuffleModeEnabled,
            repeatMode = p.repeatMode,
            jumps = jumps,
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
            .setArtworkUri(info?.art?.let { android.net.Uri.fromFile(it) })
            .build()
        return MediaItem.Builder().setMediaId(f.path).setMediaMetadata(meta).build()
    }
}
