package app.glaida.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.TypeConverters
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

    @Query("SELECT * FROM destinations WHERE path = :path")
    suspend fun findByPath(path: String): Destination?

    /** Returns the new id, or -1 when a folder with this path is already saved. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(d: Destination): Long

    @Update
    suspend fun update(d: Destination)

    @Query("UPDATE destinations SET sortOrder = :order WHERE id = :id")
    suspend fun setOrder(id: Long, order: Int)

    @Query("UPDATE destinations SET name = :name WHERE id = :id")
    suspend fun setName(id: Long, name: String)

    /** Renames folders by id, all or none. */
    @Transaction
    suspend fun rename(names: Map<Long, String>) = names.forEach { (id, name) -> setName(id, name) }

    /** Puts the folders in the order of [ids]. One that isn't in it, because it was just added, goes last. */
    @Transaction
    suspend fun reorder(ids: List<Long>) {
        val place = ids.withIndex().associate { (i, id) -> id to i }
        getAll().sortedBy { place[it.id] ?: Int.MAX_VALUE }.forEachIndexed { i, d -> if (d.sortOrder != i) setOrder(d.id, i) }
    }

    /** Moves one folder by [delta] places, reading the current order inside the transaction. */
    @Transaction
    suspend fun move(id: Long, delta: Int) {
        val list = getAll().toMutableList()
        val from = list.indexOfFirst { it.id == id }
        val to = from + delta
        if (from < 0 || to !in list.indices) return
        list.add(to, list.removeAt(from))
        list.forEachIndexed { i, d -> if (d.sortOrder != i) setOrder(d.id, i) }
    }

    @Delete
    suspend fun delete(d: Destination)

    @Query("UPDATE history SET destinationId = NULL WHERE destinationId = :id")
    suspend fun unlinkHistory(id: Long)

    @Query("DELETE FROM linked_playlists WHERE destinationId = :id")
    suspend fun deletePlaylists(id: Long)

    @Query("DELETE FROM song_orders WHERE destinationId = :id")
    suspend fun deleteOrder(id: Long)

    /** Removes the folder shortcut, its playlist links and its own order of songs; its history stays, unlinked. */
    @Transaction
    suspend fun remove(d: Destination) {
        unlinkHistory(d.id)
        deletePlaylists(d.id)
        deleteOrder(d.id)
        delete(d)
    }
}

@Dao
@TypeConverters(NameList::class)
interface FolderOrderDao {
    @Query("SELECT * FROM song_orders ORDER BY destinationId")
    fun observeAll(): Flow<List<FolderOrder>>

    @Query("SELECT * FROM song_orders ORDER BY destinationId")
    suspend fun getAll(): List<FolderOrder>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(o: FolderOrder)

    @Query("UPDATE song_orders SET active = :active WHERE destinationId = :id")
    suspend fun setActive(id: Long, active: Boolean): Int

    @Update
    suspend fun update(o: FolderOrder)

    /** Sorts a folder by its own order again. The first time, that's the one of [names]. */
    @Transaction
    suspend fun activate(id: Long, names: List<String>) { if (setActive(id, true) == 0) insert(FolderOrder(id, true, names)) }
}

@Dao
@TypeConverters(LinkedSongList::class)
interface LinkedPlaylistDao {
    @Query("SELECT * FROM linked_playlists ORDER BY sortOrder, id")
    fun observeAll(): Flow<List<LinkedPlaylist>>

    @Query("SELECT * FROM linked_playlists ORDER BY sortOrder, id")
    suspend fun getAll(): List<LinkedPlaylist>

    @Query("SELECT * FROM linked_playlists WHERE destinationId = :id ORDER BY sortOrder, id")
    fun observeFor(id: Long): Flow<List<LinkedPlaylist>>

    @Query("SELECT * FROM linked_playlists WHERE destinationId = :id ORDER BY sortOrder, id")
    suspend fun forDestination(id: Long): List<LinkedPlaylist>

    @Query("SELECT * FROM linked_playlists WHERE id = :id")
    suspend fun get(id: Long): LinkedPlaylist?

    @Query("SELECT * FROM linked_playlists WHERE destinationId = :destinationId AND url = :url")
    suspend fun find(destinationId: Long, url: String): LinkedPlaylist?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM linked_playlists WHERE destinationId = :destinationId")
    suspend fun nextOrder(destinationId: Long): Int

    @Query("UPDATE linked_playlists SET sortOrder = :order WHERE id = :id")
    suspend fun setOrder(id: Long, order: Int)

    /** Puts the playlists of a folder in the order of [ids], as [DestinationDao.reorder] does with folders. */
    @Transaction
    suspend fun reorder(destinationId: Long, ids: List<Long>) {
        val place = ids.withIndex().associate { (i, id) -> id to i }
        forDestination(destinationId).sortedBy { place[it.id] ?: Int.MAX_VALUE }.forEachIndexed { i, p -> if (p.sortOrder != i) setOrder(p.id, i) }
    }

    @Insert
    suspend fun insert(p: LinkedPlaylist): Long

    @Update
    suspend fun update(p: LinkedPlaylist)

    /** Links [url] to a folder, after its other playlists, or updates the title and options when it's already linked there. */
    @Transaction
    suspend fun save(destinationId: Long, url: String, title: String, options: String): LinkedPlaylist {
        val old = find(destinationId, url)
        if (old != null) return old.copy(title = title, options = options).also { update(it) }
        val new = LinkedPlaylist(destinationId = destinationId, url = url, title = title, options = options, sortOrder = nextOrder(destinationId))
        return new.copy(id = insert(new))
    }

    @Query("UPDATE linked_playlists SET title = :title, lastSyncedAt = :at, songs = :songs WHERE id = :id")
    suspend fun setSynced(id: Long, title: String, at: Long, songs: List<LinkedSong>)

    /** Only the options, because a sync can save the rest at the same time. */
    @Query("UPDATE linked_playlists SET options = :options WHERE id = :id")
    suspend fun setOptions(id: Long, options: String)

    /** For a sync that didn't get through, but knows more about the songs than before. */
    @Query("UPDATE linked_playlists SET songs = :songs WHERE id = :id")
    suspend fun setSongs(id: Long, songs: List<LinkedSong>)

    @Query("DELETE FROM linked_playlists WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<HistoryItem>>

    /** The first [count] of [observeAll]. A long history takes a while to load. */
    @Query("SELECT * FROM history ORDER BY createdAt DESC LIMIT :count")
    fun observeLatest(count: Int): Flow<List<HistoryItem>>

    /** When each file was downloaded last. */
    @Query("SELECT filePath AS path, MAX(createdAt) AS at FROM history WHERE filePath IS NOT NULL GROUP BY filePath")
    suspend fun savedAt(): List<SavedAt>

    @Insert
    suspend fun insert(item: HistoryItem): Long

    /** All of the [items] or, if one fails, none. */
    @Insert
    suspend fun insertAll(items: List<HistoryItem>)

    @Query("SELECT * FROM history WHERE destinationId = :id")
    suspend fun forDestination(id: Long): List<HistoryItem>

    /** What was saved in a folder or the ones inside it. substr, not LIKE, so _ and % are literal. */
    @Query("SELECT * FROM history WHERE substr(filePath, 1, length(:dir) + 1) = :dir || '/'")
    suspend fun inDir(dir: String): List<HistoryItem>

    @Query("UPDATE history SET filePath = :newPath WHERE filePath = :oldPath")
    suspend fun updatePath(oldPath: String, newPath: String)

    /** Rewrites paths inside a moved folder: "<oldDir>/x" becomes "<newDir>/x". substr, not LIKE, so _ and % are literal. */
    @Query(
        "UPDATE history SET filePath = :newDir || substr(filePath, length(:oldDir) + 1) " +
            "WHERE substr(filePath, 1, length(:oldDir) + 1) = :oldDir || '/'"
    )
    suspend fun updateDir(oldDir: String, newDir: String)

    @Delete
    suspend fun delete(item: HistoryItem)

    @Query("DELETE FROM history WHERE id IN (:ids)")
    suspend fun deleteIds(ids: List<Long>)

    @Query("DELETE FROM history WHERE filePath IN (:paths)")
    suspend fun deletePaths(paths: List<String>)

    // SQLite on older phones takes at most 999 values at once.
    @Transaction
    suspend fun deleteAll(ids: Collection<Long>) = ids.chunked(900).forEach { deleteIds(it) }

    @Transaction
    suspend fun deleteFiles(paths: Collection<String>) = paths.chunked(900).forEach { deletePaths(it) }

    @Query("DELETE FROM history")
    suspend fun clear()
}

@Dao
interface PlayDao {
    @Query("SELECT * FROM plays ORDER BY playedAt DESC")
    fun observeAll(): Flow<List<Play>>

    /** Null for a file that wasn't played yet. */
    @Query("SELECT * FROM plays WHERE path = :path")
    fun observe(path: String): Flow<Play?>

    @Insert
    suspend fun insert(play: Play)

    @Query("UPDATE plays SET playedAt = :at, count = count + 1 WHERE path = :path")
    suspend fun addOne(path: String, at: Long): Int

    /** A file has one entry, with the last time and how often it was played. */
    @Transaction
    suspend fun save(path: String, at: Long) { if (addOne(path, at) == 0) insert(Play(path, at)) }

    @Query("UPDATE OR REPLACE plays SET path = :newPath WHERE path = :oldPath")
    suspend fun updatePath(oldPath: String, newPath: String)

    /** As in [HistoryDao.updateDir]. */
    @Query(
        "UPDATE OR REPLACE plays SET path = :newDir || substr(path, length(:oldDir) + 1) " +
            "WHERE substr(path, 1, length(:oldDir) + 1) = :oldDir || '/'"
    )
    suspend fun updateDir(oldDir: String, newDir: String)

    @Query("DELETE FROM plays WHERE path IN (:paths)")
    suspend fun deletePaths(paths: List<String>)

    @Transaction
    suspend fun deleteFiles(paths: Collection<String>) = paths.chunked(900).forEach { deletePaths(it) }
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

@Dao
interface EqPresetDao {
    @Query("SELECT * FROM eq_presets ORDER BY name COLLATE NOCASE, id")
    fun observeAll(): Flow<List<EqPreset>>

    /** Adds a preset, or replaces the one with the same id. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(p: EqPreset): Long

    /** Unlike [save], this doesn't bring back a preset that was deleted. */
    @Query("UPDATE eq_presets SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM eq_presets WHERE id = :id")
    suspend fun delete(id: Long)
}
