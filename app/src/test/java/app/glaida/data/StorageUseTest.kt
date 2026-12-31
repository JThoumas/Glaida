package app.glaida.data

import android.app.Application
import app.glaida.data.StorageUse.Media
import app.glaida.data.StorageUse.Part
import app.glaida.data.db.Destination
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class StorageUseTest {
    @get:Rule val tmp = TemporaryFolder()
    private val ctx = RuntimeEnvironment.getApplication()

    private fun file(path: String, bytes: Int, root: File = tmp.root) = File(root, path).apply { parentFile!!.mkdirs(); writeBytes(ByteArray(bytes)) }
    private fun cached(path: String, bytes: Int) = file(path, bytes, ctx.cacheDir)
    private fun folder(id: Long, path: String) = Destination(id = id, name = "$id", path = File(tmp.root, path).path)

    @Test fun `covers and subtitles count with their song or video, and other files don't`() = runTest {
        file("Music/Song.mp3", 100); file("Music/Song.jpg", 10); file("Music/Song.lrc", 1)
        file("Music/Clip.mp4", 1000); file("Music/Clip.en.srt", 5)
        file("Music/notes.txt", 7000); file("Music/holiday.jpg", 7000)
        assertEquals(mapOf(1L to Media(111, 1005)), StorageUse.media(listOf(folder(1, "Music"))))
    }

    @Test fun `subfolders count, but a saved one only for itself`() = runTest {
        file("Music/a.mp3", 1); file("Music/youtube/b.mp3", 10); file("Music/Rock/c.mp3", 100); file("Music/Rock/Live/d.mp3", 1000)
        val sizes = StorageUse.media(listOf(folder(1, "Music"), folder(2, "Music/Rock"), folder(3, "Gone")))
        assertEquals(mapOf(1L to Media(11, 0), 2L to Media(1100, 0), 3L to Media(0, 0)), sizes)
    }

    @Test fun `links aren't followed`() {
        val big = file("elsewhere/big", 5000)
        file("app/small", 3)
        Files.createSymbolicLink(File(tmp.root, "app/file").toPath(), big.toPath())
        Files.createSymbolicLink(File(tmp.root, "app/dir").toPath(), big.parentFile!!.toPath())
        assertEquals(3L, StorageUse.size(File(tmp.root, "app")))
        assertEquals(0L, StorageUse.size(File(tmp.root, "nothing")))
    }

    @Test fun `each cache is measured, and what isn't known counts as app data`() = runTest {
        val before = StorageUse.measure(ctx, emptyList(), emptyList(), 0)
        cached("artwork/a.jpg", 10); cached("waveform/a", 5); cached("tags/f.json", 1)
        cached("yt-dlp/challenge-solver/player,1", 150); cached("tmpe54o0q7c.js", 50); cached("ytdl-tmp/x/song.part", 3000)
        cached("updates/glaida-1.apk", 40_000); cached("covers/cover1.jpg", 500_000)
        val use = StorageUse.measure(ctx, emptyList(), emptyList(), 0)
        fun more(part: Part) = use[part] - before[part]
        assertEquals(listOf(16L, 200L, 3000L, 40_000L, 500_000L), listOf(Part.Covers, Part.EngineCache, Part.Unfinished, Part.Update, Part.AppData).map(::more))
        assertEquals(543_216L, use.total - before.total)
    }

    @Test fun `clearing covers keeps those of the queue and makes the others again`() = runTest {
        val playing = file("playing.mp3", 3)
        val other = file("other.mp3", 4)
        // As if they had covers. The picture itself doesn't matter here.
        val shown = cached("artwork/${MediaInfo.key(playing)}.jpg", 10)
        val large = cached("artwork/${MediaInfo.key(playing)}-full.jpg", 10)
        val gone = cached("artwork/${MediaInfo.key(other)}.jpg", 10)
        assertEquals(gone, MediaInfo.load(ctx, other).art)
        val version = MediaInfo.version(other.path)

        MediaInfo.clear(ctx, listOf(playing.path))
        assertTrue(shown.exists())
        assertTrue(large.exists())
        assertFalse(gone.exists())
        assertEquals(null, MediaInfo.peek(other))
        assertNotEquals(version, MediaInfo.version(other.path))
        assertEquals(null, MediaInfo.load(ctx, other).art)
        assertEquals(emptyList<File>(), MediaInfo.clearable(ctx, listOf(playing.path)).filter { it.name.startsWith(MediaInfo.key(playing)) })
    }

    @Test fun `a cover that Android deleted isn't used from memory`() = runTest {
        val song = file("song.mp3", 3)
        val art = cached("artwork/${MediaInfo.key(song)}.jpg", 10)
        assertEquals(art, MediaInfo.load(ctx, song).art)
        art.delete()
        assertEquals(null, MediaInfo.load(ctx, song).art)
    }
}
