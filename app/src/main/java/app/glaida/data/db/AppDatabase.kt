package app.glaida.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Destination::class, HistoryItem::class, CommandTemplate::class, LinkedPlaylist::class],
    version = 3,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun destinations(): DestinationDao
    abstract fun history(): HistoryDao
    abstract fun commands(): CommandDao
    abstract fun playlists(): LinkedPlaylistDao

    companion object {
        const val NAME = "glaida.db"

        /** Every migration, in order. Never fall back to wiping the user's folders and history. */
        val MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3)

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .addMigrations(*MIGRATIONS)
                .build()
    }
}

/** v2: unique folder paths, and history rows linked to their folder. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Keep the oldest folder for each duplicated path, then make paths unique.
        db.execSQL("DELETE FROM destinations WHERE id NOT IN (SELECT MIN(id) FROM destinations GROUP BY path)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_destinations_path` ON `destinations` (`path`)")

        db.execSQL("ALTER TABLE history ADD COLUMN destinationId INTEGER DEFAULT NULL")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_history_destinationId` ON `history` (`destinationId`)")
        // Link each file to the deepest saved folder that contains it.
        db.execSQL(
            """
            UPDATE history SET destinationId = (
                SELECT d.id FROM destinations d
                WHERE history.filePath IS NOT NULL
                  AND substr(history.filePath, 1, length(d.path) + 1) = d.path || '/'
                ORDER BY length(d.path) DESC LIMIT 1
            )
            """.trimIndent()
        )
    }
}

/** v3: playlists linked to a folder. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `linked_playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`destinationId` INTEGER NOT NULL, `url` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`options` TEXT NOT NULL, `lastSyncedAt` INTEGER)"
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_linked_playlists_destinationId_url` " +
                "ON `linked_playlists` (`destinationId`, `url`)"
        )
    }
}
