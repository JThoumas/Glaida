package app.glaida.player

import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import app.glaida.data.MediaInfo
import java.io.File
import kotlin.random.Random

/**
 * Changes the queue inside the service, where the shuffle order can be set too. Media3 gives added songs a random place in
 * it, so with shuffle on, "Play next" wouldn't be next. All of it runs on the player's thread.
 */
@OptIn(UnstableApi::class) // The shuffle order isn't marked stable yet.
class QueueEditor(private val player: ExoPlayer) {
    private val items get() = (0 until player.mediaItemCount).map(player::getMediaItemAt)

    /** Puts [songs] right after the current one or at the end. Those already queued move there. With nothing playing, they start. */
    fun add(songs: List<MediaItem>, next: Boolean) {
        val current = player.currentMediaItem?.mediaId
        val new = songs.distinctBy { it.mediaId }.filter { it.mediaId != current }.map(::marked)
        if (new.isEmpty()) return
        val ids = new.map { it.mediaId }
        if (current == null) {
            player.setMediaItems(new, 0, 0L)
            shuffleTo(ids)
            player.prepare()
            player.play()
            return
        }
        val ended = player.playbackState == Player.STATE_ENDED
        val order = shuffled()
        for (i in player.mediaItemCount - 1 downTo 0) if (player.getMediaItemAt(i).mediaId in ids) player.removeMediaItem(i)
        val at = if (next) player.currentMediaItemIndex + 1 else player.mediaItemCount
        player.addMediaItems(at, new)
        shuffleTo(if (next) PlayQueue.arrange(order, current, ids, emptyList()) else PlayQueue.arrange(order, current, emptyList(), ids))
        if (ended) { player.seekTo(at, 0L); player.play() }
    }

    /**
     * Turns the queue into [target] around the current song, which keeps playing. Songs added by hand stay. False if the
     * queue doesn't come from [folder] any more, because something else was played in the meantime.
     */
    fun change(target: List<MediaItem>, folder: String): Boolean {
        if (folderOf(player)?.path != folder) return false
        val current = player.currentMediaItem?.mediaId ?: return false
        val now = items
        val ids = now.map { it.mediaId }
        val added = now.filter(::isAdded)
        val hand = added.mapTo(hashSetOf()) { it.mediaId }
        val order = shuffled()
        val (next, last) = PlayQueue.handPlaced(order, current, hand)
        val byId = (target + added).associateBy { it.mediaId }
        val change = PlayQueue.change(ids, player.currentMediaItemIndex, PlayQueue.withAdded(ids, hand, target.map { it.mediaId }))
        if (change.keep.last < player.mediaItemCount - 1) player.removeMediaItems(change.keep.last + 1, player.mediaItemCount)
        if (change.keep.first > 0) player.removeMediaItems(0, change.keep.first)
        if (change.after.isNotEmpty()) player.addMediaItems(change.after.map(byId::getValue))
        if (change.before.isNotEmpty()) player.addMediaItems(0, change.before.map(byId::getValue))
        shuffleTo(PlayQueue.arrange(PlayQueue.reshuffle(order, current, items.map { it.mediaId }), current, next, last))
        return true
    }

    /** Follows files to their new places. The player opens a file again when it seeks, so the current song has to change too. */
    fun moved(paths: Map<String, String>) = replace(paths.keys) { old ->
        val path = paths.getValue(old.mediaId)
        // Without a title in the file it's the file's name, which can have changed.
        val meta = old.mediaMetadata.buildUpon().setTitle(MediaInfo.peek(File(path))?.title ?: old.mediaMetadata.title).build()
        old.buildUpon().setMediaId(path).setUri(Uri.fromFile(File(path))).setMediaMetadata(meta).build()
    }

    /**
     * Shows the new tags of the files at [paths]. Their audio is in another place in the file now, so the player has to read
     * them from the start. It only does that when the address or the cache key is another one.
     */
    fun changed(paths: Set<String>) = replace(paths) { old ->
        val info = MediaInfo.peek(File(old.mediaId))
        val meta = old.mediaMetadata.buildUpon().setTitle(info?.title).setArtist(info?.artist).setArtworkUri(info?.art?.let(Uri::fromFile)).build()
        old.buildUpon().setCustomCacheKey("${old.mediaId}#${++changes}").setMediaMetadata(meta).build()
    }

    private var changes = 0

    /** Puts a new item in the place of each one with an id in [ids]. The current song goes on where it is. */
    private fun replace(ids: Set<String>, new: (MediaItem) -> MediaItem) {
        if (items.none { it.mediaId in ids }) return
        val by = items.filter { it.mediaId in ids }.associate { it.mediaId to new(it) }
        val order = shuffled().map { by[it]?.mediaId ?: it }
        items.forEachIndexed { i, old ->
            val item = by[old.mediaId] ?: return@forEachIndexed
            val position = player.currentPosition.takeIf { i == player.currentMediaItemIndex }
            player.replaceMediaItem(i, item)
            if (position != null) player.seekTo(i, position)
        }
        shuffleTo(order)
    }

    /** The queue in the order that shuffle plays it, also while shuffle is off. */
    private fun shuffled(): List<String> {
        val order = player.shuffleOrder
        return generateSequence(order.firstIndex.takeIf { it != C.INDEX_UNSET }) { i -> order.getNextIndex(i).takeIf { it != C.INDEX_UNSET } }
            .map { player.getMediaItemAt(it).mediaId }.toList()
    }

    private fun shuffleTo(order: List<String>) {
        val places = items.withIndex().associate { (i, item) -> item.mediaId to i }
        val indices = order.mapNotNull(places::get).distinct()
        // Media3 refuses an order that doesn't have every song once.
        if (indices.size == player.mediaItemCount) player.shuffleOrder = DefaultShuffleOrder(indices.toIntArray(), Random.nextLong())
    }

    companion object {
        private const val ADDED = "app.glaida.added"

        /** Whether [item] was put in the queue by hand, and doesn't come from the folder that's playing. */
        fun isAdded(item: MediaItem): Boolean = item.mediaMetadata.extras?.getBoolean(ADDED) == true

        /** The folder the queue was made from, or null when every song in it was added by hand. */
        fun folderOf(player: Player): File? {
            if (player.mediaItemCount == 0) return null
            val items = (0 until player.mediaItemCount).map(player::getMediaItemAt)
            val added = items.filter(::isAdded).mapTo(hashSetOf()) { it.mediaId }
            return PlayQueue.folderSong(items.map { it.mediaId }, added, player.currentMediaItemIndex)?.let { File(it).parentFile }
        }

        private fun marked(item: MediaItem): MediaItem {
            val extras = Bundle(item.mediaMetadata.extras ?: Bundle.EMPTY).apply { putBoolean(ADDED, true) }
            return item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(extras).build()).build()
        }

        /**
         * The id carries the path (the service turns it back into a URI). Title and artwork come from what's
         * already cached; anything missing is filled in by the player from the file's own tags.
         */
        fun itemFor(path: String): MediaItem {
            val info = MediaInfo.peek(File(path))
            val meta = MediaMetadata.Builder()
                .setTitle(info?.title)
                .setArtist(info?.artist)
                .setArtworkUri(info?.art?.let(Uri::fromFile))
                .build()
            return MediaItem.Builder().setMediaId(path).setMediaMetadata(meta).build()
        }
    }
}
