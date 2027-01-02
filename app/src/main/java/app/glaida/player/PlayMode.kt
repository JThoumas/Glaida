package app.glaida.player

import androidx.annotation.StringRes
import androidx.media3.common.Player
import app.glaida.R

/**
 * What happens when a song ends (D18). The repeat button goes through these in this order. [allFolders] says whether
 * the queue holds every saved folder or only the current song's.
 */
enum class PlayMode(
    val id: String,
    @StringRes val label: Int,
    val allFolders: Boolean,
    val repeatMode: Int,
    val stopAfterSong: Boolean = false,
) {
    SONG_ONCE("song_once", R.string.play_song_once, false, Player.REPEAT_MODE_OFF, stopAfterSong = true),
    FOLDER_ONCE("folder_once", R.string.play_folder_once, false, Player.REPEAT_MODE_OFF),
    ALL_ONCE("all_once", R.string.play_all_once, true, Player.REPEAT_MODE_OFF),
    SONG_REPEAT("song_repeat", R.string.repeat_song, false, Player.REPEAT_MODE_ONE),
    FOLDER_REPEAT("folder_repeat", R.string.repeat_folder, false, Player.REPEAT_MODE_ALL),
    ALL_REPEAT("all_repeat", R.string.repeat_all, true, Player.REPEAT_MODE_ALL);

    val repeats: Boolean get() = repeatMode != Player.REPEAT_MODE_OFF

    fun next(): PlayMode = entries[(ordinal + 1) % entries.size]

    /** The closest one that plays all folders. */
    fun withAllFolders(): PlayMode = if (allFolders) this else if (repeats) ALL_REPEAT else ALL_ONCE

    companion object {
        val DEFAULT = FOLDER_ONCE
        fun of(id: String): PlayMode = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}
