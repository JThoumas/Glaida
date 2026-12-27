package app.glaida.data

import app.glaida.data.SongDetails.Tag
import app.glaida.update.Python
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

/** Writes with the mutagen that's in the app (see build.gradle.kts) and reads with what the app shows. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class TagWriterTest {
    @get:Rule val tmp = TemporaryFolder()
    private val env = mapOf("PYTHONPATH" to System.getProperty("glaida.mutagen")!!, "PYTHONDONTWRITEBYTECODE" to "1")
    private val writer = TagWriter(Python("python3", env))

    @After fun close() = writer.close()

    private fun song(name: String) = File(tmp.root, name).apply {
        writeBytes(TagWriterTest::class.java.getResourceAsStream("/tags/$name")!!.readBytes())
    }

    /** What [script] prints about [file], which is called f in it. */
    private fun python(file: File, script: String): String =
        Python("python3", env).start("-c", "import sys, mutagen\nf = mutagen.File(sys.argv[1])\n$script", file.path).inputStream.reader().readText().trim()

    private fun edit(file: File, vararg tags: Pair<Tag, String>, cover: NewCover? = null): Map<Tag, String> {
        writer.write(file, TagChanges(tags.toMap(), cover))
        return SongDetails.read(file).tags
    }

    private val names = listOf("song.m4a", "song.mp3", "song.opus", "song.flac")

    private val new = mapOf(
        Tag.Title to "Lied \"é\" 日本 🎵", Tag.Artist to "A & B", Tag.Album to "Other", Tag.AlbumArtist to "All", Tag.Genre to "Jazz",
        Tag.Year to "1999", Tag.Track to "7/9", Tag.Disc to "2/3", Tag.Composer to "C", Tag.Comment to "Good", Tag.Lyrics to "One\nTwo",
    )

    @Test fun `every tag can be changed in every format`() {
        assertEquals(TagWriter.EDITABLE.toSet(), new.keys)
        for (name in names) {
            val tags = edit(song(name), *new.toList().toTypedArray())
            assertEquals(name, new + mapOf(Tag.Track to "7 of 9", Tag.Disc to "2 of 3"), tags.filterKeys { it in new })
        }
    }

    @Test fun `what isn't changed stays`() {
        for (name in names) {
            val file = song(name)
            val before = SongDetails.read(file).tags
            assertEquals(name, before + (Tag.Title to "New"), edit(file, Tag.Title to "New"))
        }
    }

    @Test fun `an empty tag is removed`() {
        for (name in names) {
            val left = edit(song(name), *TagWriter.EDITABLE.map { it to " " }.toTypedArray())
            assertEquals(name, emptySet<Tag>(), left.keys.intersect(TagWriter.EDITABLE.toSet()))
            assertTrue(name, Tag.Description in left)
        }
    }

    @Test fun `a track without a total loses the old one`() {
        for (name in names) assertEquals(name, "4", edit(song(name), Tag.Track to "4")[Tag.Track])
    }

    @Test fun `a file without tags gets some`() = assertEquals(mapOf(Tag.Title to "New", Tag.Lyrics to "La"), edit(song("plain.m4a"), Tag.Title to "New", Tag.Lyrics to "La"))

    @Test fun `the cover is replaced and removed`() {
        val jpeg = File(tmp.root, "c.jpg").apply { writeBytes(byteArrayOf(-1, -40, -1) + ByteArray(5000) { it.toByte() }) }
        val count = """
            t = f.tags
            if hasattr(f, 'pictures'): p = [x.data for x in f.pictures]
            elif 'covr' in t: p = [bytes(x) for x in t['covr']]
            elif hasattr(t, 'getall'): p = [x.data for x in t.getall('APIC')]
            else:
                import base64
                from mutagen.flac import Picture
                p = [Picture(base64.b64decode(x)).data for x in t.get('metadata_block_picture', [])]
            print(len(p), sum(map(len, p)))
        """.trimIndent()
        for (name in names) {
            val file = song(name)
            val tags = SongDetails.read(file).tags
            repeat(2) { edit(file, cover = NewCover.Picture(jpeg, 10, 10)) }
            assertEquals(name, "1 5003", python(file, count))
            assertEquals(name, tags, edit(file, cover = NewCover.None))
            assertEquals(name, "0 0", python(file, count))
        }
    }

    @Test fun `an MP3 keeps the version of its tags`() {
        val old = song("song.mp3")
        python(old, "f.tags.update_to_v23(); f.save(v2_version=3)")
        edit(old, Tag.Title to "日本", Tag.Year to "1999")
        assertEquals("(2, 3, 0) 日本", python(old, "print(f.tags.version, f['TIT2'])"))
        assertEquals("1999", SongDetails.read(old).tags[Tag.Year])
        val new = song("song.mp3")
        edit(new, Tag.Title to "x")
        assertEquals("(2, 4, 0)", python(new, "print(f.tags.version)"))
    }

    @Test fun `a file that isn't a song gives an error, and the next one still works`() {
        val bad = File(tmp.root, "bad.mp3").apply { writeText("not a song") }
        assertThrows(IOException::class.java) { writer.write(bad, TagChanges(mapOf(Tag.Title to "x"))) }
        assertThrows(IOException::class.java) { writer.write(File(tmp.root, "gone.mp3"), TagChanges(mapOf(Tag.Title to "x"))) }
        assertEquals("x", edit(song("song.mp3"), Tag.Title to "x")[Tag.Title])
    }

    @Test fun `without a working Python there's an error`() {
        assertThrows(IOException::class.java) { TagWriter(Python("/none/python", emptyMap())).write(song("song.mp3"), TagChanges()) }
        // Isolated, so it doesn't find mutagen.
        val error = assertThrows(IOException::class.java) { TagWriter(Python("python3", mapOf("PYTHONPATH" to "/none"))).write(song("song.mp3"), TagChanges()) }
        assertTrue(error.message.orEmpty(), error.message.orEmpty().let { "mutagen" in it || "Broken pipe" in it || "Stream closed" in it })
    }

    @Test fun `a Python that hangs is stopped`() {
        val sleepy = File(tmp.root, "sleepy").apply { writeText("#!/bin/sh\nexec sleep 60\n"); setExecutable(true) }
        val start = System.nanoTime()
        assertThrows(IOException::class.java) { TagWriter(Python(sleepy.path, emptyMap()), timeoutMs = 300).write(song("song.mp3"), TagChanges()) }
        assertTrue((System.nanoTime() - start) / 1_000_000 < 20_000)
    }

    @Test fun `a description or link can't be changed`() {
        assertThrows(IllegalArgumentException::class.java) { edit(song("song.mp3"), Tag.Link to "x") }
    }

    @Test fun `only some formats can be edited`() {
        for (name in listOf("a.mp3", "a.M4A", "a.opus", "a.flac", "a.mp4")) assertTrue(name, TagWriter.canEdit(name))
        for (name in listOf("a.mkv", "a.webm", "a.aac", "a.wav", "mp3", "a.jpg")) assertFalse(name, TagWriter.canEdit(name))
    }

    @Test fun `the song itself is only replaced by a complete copy`() {
        val file = song("song.mp3")
        val before = file.readBytes()
        assertEquals(SongEdit.Result.Failed, SongEdit.run(file) { writer.write(File(tmp.root, "gone.mp3"), TagChanges(mapOf(Tag.Title to "x"))) })
        assertArrayEquals(before, file.readBytes())
        assertEquals(SongEdit.Result.Done, SongEdit.run(file) { writer.write(it, TagChanges(mapOf(Tag.Title to "x"))) })
        assertEquals("x", SongDetails.read(file).tags[Tag.Title])
        assertEquals(listOf("song.mp3"), tmp.root.list()!!.toList())
    }
}
