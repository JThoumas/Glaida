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

@Entity(tableName = "command_templates")
data class CommandTemplate(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val template: String,
)
