package app.glaida.player

import androidx.annotation.StringRes
import app.glaida.R

/**
 * What shuffle mixes. Holding the shuffle button shows these in this order. Those with [allFolders] make no sense for the
 * current song's folder alone.
 */
enum class ShuffleMode(
    val id: String,
    @StringRes val label: Int,
    @StringRes val note: Int?,
    val mixesSongs: Boolean,
    val mixesFolders: Boolean,
    val allFolders: Boolean,
) {
    OFF("off", R.string.shuffle_off, null, false, false, false),
    ALL("all", R.string.shuffle_all, R.string.shuffle_all_note, true, false, true),
    SONGS("songs", R.string.shuffle_songs, R.string.shuffle_songs_note, true, false, false),
    FOLDERS("folders", R.string.shuffle_folders, R.string.shuffle_folders_note, false, true, true),
    SONGS_AND_FOLDERS("songs_folders", R.string.shuffle_songs_folders, R.string.shuffle_songs_folders_note, true, true, true);

    /** Whether the songs of a folder stay together. */
    val keepsFolders: Boolean get() = this != OFF && this != ALL

    companion object {
        /** The one last picked from its [id]. Never [OFF], which isn't saved as one. */
        fun of(id: String): ShuffleMode = entries.firstOrNull { it.id == id && it != OFF } ?: ALL

        /** What the one last [picked] means while it's [on]. With only one folder in the queue, there are only its songs to mix. */
        fun now(on: Boolean, picked: ShuffleMode, mode: PlayMode): ShuffleMode = when {
            !on -> OFF
            picked.allFolders && !mode.allFolders -> SONGS
            else -> picked
        }
    }
}
