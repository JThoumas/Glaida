package app.glaida.player

import androidx.media3.common.Player

/**
 * What happens when a song ends (D18). The repeat button goes through these in this order. [allFolders] says whether
 * the queue holds every saved folder or only the current song's.
 */
enum class PlayMode(
    val id: String,
    val label: String,
    val allFolders: Boolean,
    val repeatMode: Int,
    val stopAfterSong: Boolean = false,
) {
    SONG_ONCE("song_once", "Play song, then stop", false, Player.REPEAT_MODE_OFF, stopAfterSong = true),
    FOLDER_ONCE("folder_once", "Play folder, then stop", false, Player.REPEAT_MODE_OFF),
    ALL_ONCE("all_once", "Play all folders, then stop", true, Player.REPEAT_MODE_OFF),
    SONG_REPEAT("song_repeat", "Repeat song", false, Player.REPEAT_MODE_ONE),
    FOLDER_REPEAT("folder_repeat", "Repeat folder", false, Player.REPEAT_MODE_ALL),
    ALL_REPEAT("all_repeat", "Repeat all folders", true, Player.REPEAT_MODE_ALL);

    val repeats: Boolean get() = repeatMode != Player.REPEAT_MODE_OFF

    fun next(): PlayMode = entries[(ordinal + 1) % entries.size]

    companion object {
        val DEFAULT = FOLDER_ONCE
        fun of(id: String): PlayMode = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}
