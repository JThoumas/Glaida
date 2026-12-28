package app.glaida.data.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import app.glaida.player.eq.EqBand
import app.glaida.player.eq.EqBandType
import app.glaida.player.eq.EqProfile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * Builds a database exactly as the exported schema of an old version describes it, then opens it with
 * Room. Room runs the migrations and fails the open if the result does not match the current entities.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class MigrationTest {
    private val context = RuntimeEnvironment.getApplication()
    private val dbName = "migration-test.db"
    private var room: AppDatabase? = null

    @After fun close() {
        room?.close()
        context.deleteDatabase(dbName)
    }

    /** Creates [dbName] at [version] from schemas/<db>/<version>.json (tests run in the module directory). */
    private fun createFromSchema(version: Int, seed: SQLiteDatabase.() -> Unit) {
        val json = JSONObject(File("schemas/${AppDatabase::class.java.name}/$version.json").readText())
            .getJSONObject("database")
        val db = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(dbName).apply { parentFile?.mkdirs() }, null)
        val entities = json.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val e = entities.getJSONObject(i)
            val table = e.getString("tableName")
            db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", table))
            val indices = e.optJSONArray("indices") ?: continue
            for (j in 0 until indices.length()) {
                db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
            }
        }
        val setup = json.getJSONArray("setupQueries")
        for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
        db.seed()
        db.version = version
        db.close()
    }

    private fun openWithRoom(): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(*AppDatabase.MIGRATIONS)
            .allowMainThreadQueries()
            .build()
            .also { room = it }

    @Test fun `1 to 2 dedupes folder paths and links history`() {
        createFromSchema(1) {
            execSQL("INSERT INTO destinations VALUES (1, 'Music', '/s/Music', 'audio', 0, 0)")
            execSQL("INSERT INTO destinations VALUES (2, 'Music again', '/s/Music', 'any', 0, 1)")
            execSQL("INSERT INTO destinations VALUES (3, 'Podcasts', '/s/Music/Podcasts', 'audio', 0, 2)")
            execSQL("INSERT INTO destinations VALUES (4, 'Mus', '/s/Mus', 'any', 0, 3)")
            fun history(id: Int, path: String?) = execSQL(
                "INSERT INTO history VALUES ($id, 't$id', 'u', NULL, ${path?.let { "'$it'" } ?: "NULL"}, 'n', 1, 0, 0)"
            )
            history(1, "/s/Music/a.mp3")
            history(2, "/s/Music/Podcasts/ep.mp3") // the deepest folder wins
            history(3, "/s/Musical/b.mp3") // a prefix that is not a parent folder
            history(4, null)
            history(5, "/other/c.mp3")
        }

        val db = openWithRoom().openHelper.writableDatabase
        assertEquals(8, db.version)
        db.query("SELECT id FROM destinations ORDER BY id").use { c ->
            assertEquals(listOf(1L, 3L, 4L), buildList { while (c.moveToNext()) add(c.getLong(0)) })
        }
        db.query("SELECT id, destinationId FROM history ORDER BY id").use { c ->
            val links = buildMap { while (c.moveToNext()) put(c.getLong(0), if (c.isNull(1)) null else c.getLong(1)) }
            assertEquals(mapOf(1L to 1L, 2L to 3L, 3L to null, 4L to null, 5L to null), links)
        }
    }

    @Test fun `migrated database refuses a duplicate path`() {
        createFromSchema(1) {}
        val db = openWithRoom().openHelper.writableDatabase
        db.execSQL("INSERT INTO destinations (name, path, kind, playlistSubfolder, sortOrder) VALUES ('a', '/p', 'any', 0, 0)")
        val failed = runCatching {
            db.execSQL("INSERT INTO destinations (name, path, kind, playlistSubfolder, sortOrder) VALUES ('b', '/p', 'any', 0, 1)")
        }.isFailure
        assertEquals(true, failed)
    }

    @Test fun `migrations form one chain from version 1`() {
        val steps = AppDatabase.MIGRATIONS.map { it.startVersion to it.endVersion }
        assertEquals(1, steps.first().first)
        steps.forEach { (from, to) -> assertEquals(from + 1, to) }
        steps.zipWithNext().forEach { (a, b) -> assertEquals(a.second, b.first) }
    }

    @Test fun `2 to 3 keeps folders and history and adds an empty table for links`() {
        createFromSchema(2) {
            execSQL("INSERT INTO destinations (id, name, path, kind, playlistSubfolder, sortOrder) VALUES (4, 'Music', '/s/Music', 'audio', 1, 2)")
            execSQL(
                "INSERT INTO history (id, title, url, filePath, destinationName, isAudio, sizeBytes, createdAt, destinationId) " +
                    "VALUES (9, 't', 'u', '/s/Music/a.mp3', 'Music', 1, 5, 6, 4)"
            )
        }
        val db = openWithRoom()
        runBlocking {
            assertEquals(listOf(Destination(4, "Music", "/s/Music", "audio", true, 2)), db.destinations().getAll())
            assertEquals(listOf(9L), db.history().forDestination(4).map { it.id })
            assertEquals(emptyList<LinkedPlaylist>(), db.playlists().forDestination(4))
            val link = db.playlists().save(4, "u", "t", "{}")
            assertEquals(link, db.playlists().get(link.id))
        }
    }

    @Test fun `3 to 4 keeps links and history and adds an empty table for plays`() {
        createFromSchema(3) {
            execSQL("INSERT INTO destinations (id, name, path, kind, playlistSubfolder, sortOrder) VALUES (4, 'Music', '/s/Music', 'audio', 1, 2)")
            execSQL(
                "INSERT INTO history (id, title, url, filePath, destinationName, isAudio, sizeBytes, createdAt, destinationId) " +
                    "VALUES (9, 't', 'u', '/s/Music/a.mp3', 'Music', 1, 5, 6, 4)"
            )
            execSQL("INSERT INTO linked_playlists (id, destinationId, url, title, options, lastSyncedAt) VALUES (7, 4, 'u', 't', '{}', 8)")
        }
        val db = openWithRoom()
        runBlocking {
            assertEquals(listOf(9L), db.history().forDestination(4).map { it.id })
            assertEquals(LinkedPlaylist(7, 4, "u", "t", "{}", 8), db.playlists().get(7))
            assertEquals(emptyList<Play>(), db.plays().observeAll().first())
            db.plays().save("/s/Music/a.mp3", 1)
            assertEquals(1, db.plays().observeAll().first().size)
        }
    }

    @Test fun `4 to 5 keeps folders and plays and adds an empty table for orders`() {
        createFromSchema(4) {
            execSQL("INSERT INTO destinations (id, name, path, kind, playlistSubfolder, sortOrder) VALUES (4, 'Music', '/s/Music', 'audio', 1, 2)")
            execSQL("INSERT INTO plays (path, playedAt) VALUES ('/s/Music/a.mp3', 3)")
        }
        val db = openWithRoom()
        runBlocking {
            assertEquals(listOf(Destination(4, "Music", "/s/Music", "audio", true, 2)), db.destinations().getAll())
            assertEquals(listOf(Play("/s/Music/a.mp3", 3)), db.plays().observeAll().first())
            assertEquals(emptyList<FolderOrder>(), db.orders().getAll())
            db.orders().activate(4, listOf("a.mp3"))
            assertEquals(listOf(FolderOrder(4, true, listOf("a.mp3"))), db.orders().getAll())
        }
    }

    @Test fun `5 to 6 keeps plays, and each counts as one`() {
        createFromSchema(5) {
            execSQL("INSERT INTO plays (path, playedAt) VALUES ('/s/Music/a.mp3', 3)")
            execSQL("INSERT INTO song_orders (destinationId, active, names) VALUES (4, 1, '[\"a.mp3\"]')")
        }
        val db = openWithRoom()
        runBlocking {
            assertEquals(listOf(Play("/s/Music/a.mp3", 3, 1)), db.plays().observeAll().first())
            assertEquals(listOf(FolderOrder(4, true, listOf("a.mp3"))), db.orders().getAll())
            db.plays().save("/s/Music/a.mp3", 5)
            assertEquals(listOf(Play("/s/Music/a.mp3", 5, 2)), db.plays().observeAll().first())
        }
    }

    @Test fun `6 to 7 keeps the playlists in their order, and without songs until the next sync`() {
        createFromSchema(6) {
            listOf(3 to "c", 1 to "a").forEach { (id, url) ->
                execSQL("INSERT INTO linked_playlists (id, destinationId, url, title, options, lastSyncedAt) VALUES ($id, 4, '$url', 't', '{}', 9)")
            }
        }
        val dao = openWithRoom().playlists()
        runBlocking {
            assertEquals(listOf(LinkedPlaylist(1, 4, "a", "t", "{}", 9), LinkedPlaylist(3, 4, "c", "t", "{}", 9)), dao.forDestination(4))
            assertEquals("a new one goes last", listOf("a", "c", "b"), dao.save(4, "b", "t", "{}").let { dao.forDestination(4) }.map { it.url })
        }
    }

    @Test fun `7 to 8 keeps the playlists and adds an empty table for equalizer presets`() {
        createFromSchema(7) {
            execSQL("INSERT INTO linked_playlists (id, destinationId, url, title, options, lastSyncedAt, sortOrder, songs) VALUES (1, 4, 'u', 't', '{}', 9, 2, '[]')")
        }
        val db = openWithRoom()
        runBlocking {
            assertEquals(LinkedPlaylist(1, 4, "u", "t", "{}", 9, 2), db.playlists().get(1))
            val dao = db.eqPresets()
            assertEquals(emptyList<EqPreset>(), dao.observeAll().first())
            val profile = EqProfile(listOf(EqBand(EqBandType.PEAK, 62.5, -2.5, 1.41)), -3.0)
            val id = dao.save(EqPreset(name = "b", advanced = true, profile = profile))
            dao.save(EqPreset(name = "A", advanced = false, profile = EqProfile()))
            assertEquals(listOf(EqPreset(id + 1, "A", false, EqProfile()), EqPreset(id, "b", true, profile)), dao.observeAll().first())
            dao.save(EqPreset(id, "c", true, profile))
            dao.delete(id + 1)
            assertEquals(listOf(EqPreset(id, "c", true, profile)), dao.observeAll().first())
            dao.rename(id, "d")
            dao.rename(id + 1, "deleted before")
            assertEquals(listOf(EqPreset(id, "d", true, profile)), dao.observeAll().first())
        }
    }
}
