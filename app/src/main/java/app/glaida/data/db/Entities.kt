package app.glaida.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** A saved target folder. [kind] is "audio", "video" or "any". Each path is saved at most once. */
@Entity(tableName = "destinations", indices = [Index(value = ["path"], unique = true)])
data class Destination(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val path: String,
    val kind: String = "any",
    val playlistSubfolder: Boolean = false,
    val sortOrder: Int = 0,
)

/** A finished download. [destinationId] links to the folder it went to; null once that folder is removed. */
@Entity(tableName = "history", indices = [Index(value = ["destinationId"])])
data class HistoryItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val thumbnail: String?,
    val filePath: String?,
    val destinationName: String,
    val isAudio: Boolean,
    val sizeBytes: Long,
    val createdAt: Long,
    val destinationId: Long? = null,
)

/** A downloaded file and [at] what time it was saved. */
data class SavedAt(val path: String, val at: Long)

/**
 * A playlist kept up to date in a folder by the Sync button. [options] is the DownloadOptions as JSON, and
 * [lastSyncedAt] is null until a sync has finished. Ids are never reused, because each names an archive file.
 */
@Entity(tableName = "linked_playlists", indices = [Index(value = ["destinationId", "url"], unique = true)])
data class LinkedPlaylist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val destinationId: Long,
    val url: String,
    val title: String,
    val options: String,
    val lastSyncedAt: Long? = null,
)

/** When a file was last played in Glaida, also one it didn't download. */
@Entity(tableName = "plays")
data class Play(@PrimaryKey val path: String, val playedAt: Long)

@Entity(tableName = "command_templates")
data class CommandTemplate(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val template: String,
)
