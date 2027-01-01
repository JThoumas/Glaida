package app.glaida.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/**
 * Goes on with another song when one can't be played, because its file is gone or damaged. The player alone stops for good
 * then. [tell] gets each song that is passed over.
 */
@OptIn(UnstableApi::class) // Pausing after a song isn't marked stable yet.
internal class BrokenSongs(private val player: ExoPlayer, private val tell: (MediaItem) -> Unit) : Player.Listener {
    /** The ones since a song last played, so that a queue with nothing else isn't tried forever. */
    private val failed = hashSetOf<String>()

    /** The song that this went on with. */
    private var target: String? = null

    /** Whether the last change was to the song before, or "previous" could never get past a broken one. */
    private var back = false

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (mediaItem == null || mediaItem.mediaId != target) failed.clear()
        target = null
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        val old = oldPosition.mediaItemIndex
        val new = newPosition.mediaItemIndex
        if (old == new) return
        back = reason == Player.DISCONTINUITY_REASON_SEEK && new == neighbor(old, before = true) && new != neighbor(old, before = false)
    }

    override fun onPlayerError(error: PlaybackException) {
        val song = player.currentMediaItem ?: return
        // Anything else, such as no sound output, isn't about the song and would happen with every other one too.
        if (error.errorCode !in PlaybackException.ERROR_CODE_IO_UNSPECIFIED until PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED) return
        val at = player.currentMediaItemIndex
        val one = player.repeatMode == Player.REPEAT_MODE_ONE || player.pauseAtEndOfMediaItems
        val next = neighbor(at, before = false)
        // The next song is opened while this one plays its last moment, and its error comes then.
        if (isEnding() && next != C.INDEX_UNSET && next != at) {
            if (one) player.pause()
            return goTo(next)
        }
        if (failed.add(song.mediaId)) tell(song)
        val other = listOfNotNull(neighbor(at, before = true).takeIf { back }, next)
            .firstOrNull { it != C.INDEX_UNSET && player.getMediaItemAt(it).mediaId !in failed }
        // The next try, when the user taps play, starts over.
        if (one || other == null) failed.clear() else goTo(other)
    }

    private fun goTo(index: Int) {
        target = player.getMediaItemAt(index).mediaId
        player.seekToDefaultPosition(index)
        player.prepare()
    }

    private fun isEnding(): Boolean {
        val length = player.duration
        return length != C.TIME_UNSET && player.currentPosition > 0 && length - player.currentPosition < LAST_MOMENT_MS
    }

    private fun neighbor(index: Int, before: Boolean): Int {
        val t = player.currentTimeline
        if (index !in 0 until t.windowCount) return C.INDEX_UNSET
        // Repeating one song doesn't keep the buttons from changing it either.
        val repeat = if (player.repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else player.repeatMode
        return if (before) t.getPreviousWindowIndex(index, repeat, player.shuffleModeEnabled)
        else t.getNextWindowIndex(index, repeat, player.shuffleModeEnabled)
    }

    private companion object {
        /** More than the sound that is read ahead for the speaker. */
        const val LAST_MOMENT_MS = 3_000L
    }
}
