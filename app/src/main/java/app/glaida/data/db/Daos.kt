package app.glaida.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DestinationDao {
    @Query("SELECT * FROM destinations ORDER BY sortOrder, id")
    fun observeAll(): Flow<List<Destination>>

    @Query("SELECT * FROM destinations ORDER BY sortOrder, id")
    suspend fun getAll(): List<Destination>

    @Query("SELECT * FROM destinations WHERE id = :id")
    suspend fun get(id: Long): Destination?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM destinations")
    suspend fun nextOrder(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(d: Destination): Long

    @Update
    suspend fun update(d: Destination)

    @Update
    suspend fun updateAll(list: List<Destination>)

    @Delete
    suspend fun delete(d: Destination)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<HistoryItem>>

    @Insert
    suspend fun insert(item: HistoryItem): Long

    @Delete
    suspend fun delete(item: HistoryItem)

    @Query("DELETE FROM history")
    suspend fun clear()
}

@Dao
interface CommandDao {
    @Query("SELECT * FROM command_templates ORDER BY id")
    fun observeAll(): Flow<List<CommandTemplate>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(t: CommandTemplate): Long

    @Delete
    suspend fun delete(t: CommandTemplate)
}
