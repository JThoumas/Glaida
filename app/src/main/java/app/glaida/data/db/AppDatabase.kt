package app.glaida.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [Destination::class, HistoryItem::class, CommandTemplate::class],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun destinations(): DestinationDao
    abstract fun history(): HistoryDao
    abstract fun commands(): CommandDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "glaida.db")
                .fallbackToDestructiveMigration(true)
                .build()
    }
}
