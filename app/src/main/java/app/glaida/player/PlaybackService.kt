package app.glaida.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import app.glaida.GlaidaApp
import app.glaida.MainActivity
import app.glaida.R
import app.glaida.data.MediaFiles
import app.glaida.data.MediaInfo
import app.glaida.data.P
import app.glaida.data.UiText
import app.glaida.player.eq.EqAudioProcessor
import app.glaida.player.eq.EqRenderersFactory
import app.glaida.player.eq.EqSetup
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/** Loads the covers for the notification and the lock screen. Android can delete them from the cache, and then they're made again. */
@OptIn(UnstableApi::class)
private class CoverLoader(
    private val ctx: Context,
    private val loader: BitmapLoader = DataSourceBitmapLoader.Builder(ctx).setMaximumOutputDimension(1920).build(),
) : BitmapLoader by loader {
    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val file = uri.takeIf { it.scheme == "file" }?.path?.let(::File) ?: return loader.loadBitmap(uri)
        return Futures.submitAsync({ runBlocking { MediaInfo.restore(ctx, file) }; loader.loadBitmap(uri) }, Dispatchers.IO.asExecutor())
    }
}

/**
 * Plays folder queues in the background (D5). Media3 handles audio focus, the media notification and
 * lock-screen controls; this adds pause on headphone unplug and plays video files as audio only.
 */
@OptIn(UnstableApi::class) // Volume reports, pausing after a song and limiting controllers aren't marked stable yet.
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val scope = MainScope()
    private val fileChecks = Executors.newSingleThreadExecutor()

    override fun onCreate() {
        super.onCreate()
        val equalizer = EqAudioProcessor()
        val player = ExoPlayer.Builder(this, EqRenderersFactory(this, equalizer))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            // Reports the phone's volume to the full player's slider.
            .setDeviceVolumeControlEnabled(true)
            .build()
        // Video files join the queue as audio, so skip decoding their picture.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
        // Followed here rather than set by the UI, so the saved mode also holds when the service starts on its own.
        scope.launch {
            (application as GlaidaApp).settings.flow.map { PlayMode.of(it[P.playMode]) }.distinctUntilChanged().collect {
                player.repeatMode = it.repeatMode
                player.pauseAtEndOfMediaItems = it.stopAfterSong
            }
        }
        scope.launch {
            (application as GlaidaApp).settings.flow.map { if (it[P.eqOn]) it[P.eqSetup] else null }.distinctUntilChanged()
                .collect { equalizer.profile = it?.let(EqSetup::decode)?.profile }
        }

        // Here and not in the UI, so songs that start in the background count too.
        val app = application as GlaidaApp
        val counter = PlayCounter(scope) { path ->
            // A full phone must not stop the music. A file can be moved or deleted while it plays.
            runCatching {
                val exists = withContext(Dispatchers.IO) { File(path).isFile }
                if (exists && !app.settings.snapshot()[P.privateMode]) app.db.plays().save(path, System.currentTimeMillis())
            }.onFailure { if (it is CancellationException) throw it }
        }
        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED)) {
                    counter.update(player.currentMediaItem?.mediaId, player.isPlaying)
                }
            }
        })

        player.addListener(BrokenSongs(player, ::tellBroken))

        val queue = QueueEditor(player)
        scope.launch {
            app.settings.flow.map { ShuffleMode.now(it[P.shuffle], ShuffleMode.of(it[P.shufflePicked]), PlayMode.of(it[P.playMode])) }
                .distinctUntilChanged().collect(queue::shuffle)
        }
        player.addListener(object : Player.Listener {
            // A car or a headset can change it too. Then it's saved, which comes back here as what shuffle does when it's on.
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                if (shuffleModeEnabled != (queue.mode != ShuffleMode.OFF)) scope.launch { app.settings.set(P.shuffle, shuffleModeEnabled) }
            }
        })
        scope.launch { app.movedFiles.collect(queue::moved) }
        scope.launch { app.changedFiles.collect(queue::changed) }

        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setBitmapLoader(CoverLoader(this))
            .setCallback(Callback(packageName, queue, fileChecks, ContextCompat.getMainExecutor(this), ::tellBroken))
            .build()
    }

    private var toast: Toast? = null

    /** Several can follow each other at once, so a new one takes the place of the last. */
    private fun tellBroken(song: MediaItem) {
        val title = song.mediaMetadata.title ?: MediaFiles.baseName(File(song.mediaId).name)
        toast?.cancel()
        toast = Toast.makeText(this, UiText(R.string.could_not_open, title.toString()).text(this), Toast.LENGTH_SHORT).also { it.show() }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** Swiping the app away stops the service unless something is playing. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0 || p.playbackState == Player.STATE_ENDED) stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        fileChecks.shutdown()
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }

    /**
     * The service is exported so system media controls and Bluetooth can connect and control playback.
     * Media3 strips the URI from every item a controller sends and routes it through [onAddMediaItems], so
     * refusing other packages there means only Glaida itself can put files in the queue.
     */
    private class Callback(
        private val ownPackage: String, private val queue: QueueEditor, private val fileChecks: Executor, private val main: Executor,
        private val tellBroken: (MediaItem) -> Unit,
    ) : MediaSession.Callback {
        /** Repeating is set by the saved [PlayMode] alone, or the player's repeat button would show the wrong mode. */
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            // Media3's defaults for this controller: read-only unless it's trusted. (super.onConnect only returns a marker.)
            val defaults = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
            val commands = defaults.build().availablePlayerCommands.buildUpon().remove(Player.COMMAND_SET_REPEAT_MODE).build()
            if (controller.packageName == ownPackage) {
                val own = defaults.build().availableSessionCommands.buildUpon()
                QueueCommands.ALL.forEach(own::add)
                defaults.setAvailableSessionCommands(own.build())
            }
            return defaults.setAvailablePlayerCommands(commands).build()
        }

        /** Checks the files like [onAddMediaItems] does, and on the same thread, so a queue that was set just before is there first. */
        override fun onCustomCommand(
            session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle,
        ): ListenableFuture<SessionResult> {
            val paths = args.getStringArrayList(QueueCommands.PATHS)
            if (controller.packageName != ownPackage || paths == null || customCommand !in QueueCommands.ALL) {
                return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            val songs = Futures.submit<List<MediaItem>>({ paths.mapNotNull { playable(QueueEditor.itemFor(it)) } }, fileChecks)
            return Futures.transform(songs, { found ->
                when (customCommand) {
                    QueueCommands.CHANGE -> if (!queue.change(found, args.getString(QueueCommands.FOLDER).orEmpty())) {
                        return@transform SessionResult(SessionError.ERROR_INVALID_STATE)
                    }
                    else -> if (found.isEmpty()) return@transform SessionResult(SessionError.ERROR_BAD_VALUE)
                    else queue.add(found, next = customCommand == QueueCommands.PLAY_NEXT)
                }
                SessionResult(SessionResult.RESULT_SUCCESS)
            }, main)
        }

        private fun playable(item: MediaItem): MediaItem? =
            MediaFiles.playable(item.mediaId)?.let { item.buildUpon().setUri(Uri.fromFile(it)).build() }

        /**
         * Items arrive with only an id, the file's path. Anything that isn't an existing media file (see
         * [MediaFiles.playable]) is dropped, so the player never opens an arbitrary URI. The files are checked on
         * another thread, because every folder together can be thousands of them.
         */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            if (controller.packageName != ownPackage) return Futures.immediateFuture(mutableListOf())
            return Futures.submit<MutableList<MediaItem>>({
                mediaItems.mapNotNull(::playable).toMutableList()
            }, fileChecks)
        }

        /** Checks the files like [onAddMediaItems] does. Those that are dropped must not change which song starts. */
        override fun onSetMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            if (controller.packageName != ownPackage || startIndex == C.INDEX_UNSET) {
                return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            }
            return Futures.submit<MediaSession.MediaItemsWithStartPosition>({
                val found = mediaItems.map(::playable)
                if (found.getOrNull(startIndex) == null) mediaItems.getOrNull(startIndex)?.let { main.execute { tellBroken(it) } }
                queue.expect(found.mapNotNull { it?.mediaId })
                MediaSession.MediaItemsWithStartPosition(found.filterNotNull(), PlayQueue.startAmong(found.map { it != null }, startIndex), startPositionMs)
            }, fileChecks)
        }
    }
}
