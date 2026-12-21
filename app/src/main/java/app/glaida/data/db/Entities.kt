package app.glaida.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/** A saved target folder. [kind] is "audio", "video" or "any". */
@Entity(tableName = "destinations")
data class Destination(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val path: String,
    val kind: String = "any",
    val playlistSubfolder: Boolean = false,
    val sortOrder: Int = 0,
)

@Entity(tableName = "history")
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
)

@Entity(tableName = "command_templates")
data class CommandTemplate(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val template: String,
)
