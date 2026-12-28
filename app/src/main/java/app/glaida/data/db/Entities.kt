package app.glaida.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import app.glaida.player.eq.EqProfile
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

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
 * [songs] are those the folder had after the last sync, in the order of the playlist.
 */
@Entity(tableName = "linked_playlists", indices = [Index(value = ["destinationId", "url"], unique = true)])
@TypeConverters(LinkedSongList::class)
data class LinkedPlaylist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val destinationId: Long,
    val url: String,
    val title: String,
    val options: String,
    val lastSyncedAt: Long? = null,
    @ColumnInfo(defaultValue = "0") val sortOrder: Int = 0,
    @ColumnInfo(defaultValue = "[]") val songs: List<LinkedSong> = emptyList(),
)

/** A song of a linked playlist: the [key] it has in the archive, and the [name] of its file. No path, so the folder can move. */
@Serializable
data class LinkedSong(val key: String, val name: String)

/** The songs of a playlist in a column, as JSON. */
class LinkedSongList {
    @TypeConverter fun toJson(songs: List<LinkedSong>): String = Json.encodeToString(songs)
    @TypeConverter fun fromJson(json: String): List<LinkedSong> = Json.decodeFromString(json)
}

/** When a file was last played in Glaida and how often, also one it didn't download. */
@Entity(tableName = "plays")
data class Play(@PrimaryKey val path: String, val playedAt: Long, @ColumnInfo(defaultValue = "1") val count: Int = 1)

/**
 * The order that the songs in a folder were put in by hand. It's [active] while the folder is sorted by it, and kept for
 * the next time after that. [names] are those of the files and not their paths, so the folder can move.
 */
@Entity(tableName = "song_orders")
@TypeConverters(NameList::class)
data class FolderOrder(@PrimaryKey val destinationId: Long, val active: Boolean, val names: List<String>)

/** File names in a column, as JSON. */
class NameList {
    @TypeConverter fun toJson(names: List<String>): String = Json.encodeToString(names)
    @TypeConverter fun fromJson(json: String): List<String> = Json.decodeFromString(json)
}

@Entity(tableName = "command_templates")
data class CommandTemplate(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val template: String,
)

/** An equalizer preset that the user saved, for the [advanced] tab or the simple one. */
@Entity(tableName = "eq_presets")
@TypeConverters(EqProfileJson::class)
data class EqPreset(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val advanced: Boolean, val profile: EqProfile)

/** A profile in a column, as JSON. */
class EqProfileJson {
    @TypeConverter fun toJson(profile: EqProfile): String = profile.encode()
    @TypeConverter fun fromJson(json: String): EqProfile = EqProfile.decode(json) ?: EqProfile()
}
