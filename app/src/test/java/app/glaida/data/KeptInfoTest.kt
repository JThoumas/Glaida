package app.glaida.data

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaExtractor
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import org.robolectric.shadows.util.DataSource
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class KeptInfoTest {
    @get:Rule val tmp = TemporaryFolder()
    private val ctx get() = RuntimeEnvironment.getApplication()

    /** A song with [tags] and a track, or one that nothing can be read from. */
    private fun song(name: String, vararg tags: Pair<Int, String>, readable: Boolean = true) = File(tmp.root, name).apply {
        writeText("song")
        tags.forEach { (key, value) -> ShadowMediaMetadataRetriever.addMetadata(path, key, value) }
        if (readable) ShadowMediaExtractor.addTrack(DataSource.toDataSource(path), MediaFormat.createAudioFormat("audio/mpeg", 44100, 2), ByteArray(0))
    }

    private fun cached(f: File) = File(ctx.cacheDir, "artwork").listFiles { c -> c.name.startsWith(MediaInfo.key(f)) }.orEmpty()

    /** Gives [to] what's cached about [from], as if the app had read it before it was started again. */
    private fun keepAs(from: File, to: File) = cached(from).forEach { it.copyTo(File(it.parentFile, MediaInfo.key(to) + it.name.removePrefix(MediaInfo.key(from)))) }

    @Test fun `what was read from a file is kept for the next start`() = runTest {
        val one = song(
            "1.mp3", MediaMetadataRetriever.METADATA_KEY_TITLE to "One", MediaMetadataRetriever.METADATA_KEY_ARTIST to "Someone",
            MediaMetadataRetriever.METADATA_KEY_DURATION to "61000",
        )
        val read = MediaInfo.load(ctx, one)
        assertEquals("One", read.title)
        assertEquals(44100, read.quality?.sampleRateHz)

        val again = song("again.mp3", readable = false)
        keepAs(one, again)
        assertEquals(read, MediaInfo.load(ctx, again))
    }

    @Test fun `a song without a title is named after its file, also after that got another name`() = runTest {
        val one = song("1.mp3")
        assertEquals("1", MediaInfo.load(ctx, one).title)
        val two = song("2.mp3", readable = false)
        keepAs(one, two)
        assertEquals("2", MediaInfo.load(ctx, two).title)
    }

    @Test fun `a song that gets another name when it's moved is read again, because its title can be the same as its old name`() = runTest {
        val from = song("One.mp3", MediaMetadataRetriever.METADATA_KEY_TITLE to "One")
        MediaInfo.load(ctx, from)
        fun moved(name: String) = File(tmp.newFolder(), name).also { from.copyTo(it); it.setLastModified(from.lastModified()); MediaInfo.moved(ctx, from, it) }
        assertEquals(1, cached(moved("One.mp3")).count { it.name.endsWith(".json") })
        val renamed = cached(moved("One (1).mp3"))
        assertEquals(0, renamed.count { it.name.endsWith(".json") })
        // What's known about the cover still counts.
        assertEquals(1, renamed.size)
    }

    @Test fun `a file that couldn't be read is tried again`() = runTest {
        val bad = song("bad.mp3", readable = false)
        assertEquals(null, MediaInfo.load(ctx, bad).quality)
        assertFalse(cached(bad).any { it.name.endsWith(".json") })
    }

    @Test fun `a changed file is read again`() = runTest {
        val one = song("1.mp3", MediaMetadataRetriever.METADATA_KEY_TITLE to "One")
        assertEquals("One", MediaInfo.load(ctx, one).title)
        ShadowMediaMetadataRetriever.addMetadata(one.path, MediaMetadataRetriever.METADATA_KEY_TITLE, "Two")
        one.writeText("longer song")
        assertEquals("Two", MediaInfo.load(ctx, one).title)
    }

    @Test fun `the title and the cover of a row come from the same reading`() = runTest {
        val one = song("1.mp3", MediaMetadataRetriever.METADATA_KEY_TITLE to "One")
        val (a, b) = List(2) { async { MediaInfo.load(ctx, one) } }.awaitAll()
        assertSame(a, b)
    }

    /** The cover that was made for a song with a picture next to it. */
    private suspend fun coverOf(song: File): File {
        val picture = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        File(song.parentFile, song.nameWithoutExtension + ".jpg").outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return MediaInfo.load(ctx, song).art!!
    }

    @Test fun `a cover that was made again can be told from the one that Android deleted`() = runTest {
        val song = song("1.mp3")
        val art = coverOf(song)
        val before = MediaInfo.load(ctx, song)
        assertSame("nothing changed", before, MediaInfo.load(ctx, song))
        art.delete()
        Thread.sleep(20) // The time of a file is in milliseconds at best.
        val after = MediaInfo.load(ctx, song)
        assertEquals(before.art, after.art)
        assertNotEquals(before.artMade, after.artMade)
    }

    @Test fun `a deleted cover is made again for the notification`() = runTest {
        val art = coverOf(song("1.mp3"))
        art.delete()
        MediaInfo.restore(ctx, art)
        assertDecodes(art)
    }

    @Test fun `a deleted cover is made again after the covers were cleared in the app`() = runTest {
        val art = coverOf(song("1.mp3"))
        MediaInfo.clear(ctx, emptyList())
        assertFalse(art.exists())
        MediaInfo.restore(ctx, art)
        assertDecodes(art)
    }

    @Test fun `a deleted cover is made again under the name the queue knows after its song was moved twice`() = runTest {
        val first = song("1.mp3")
        val art = coverOf(first)
        fun move(from: File, name: String) = File(tmp.newFolder(), name).also {
            from.renameTo(it)
            File(from.parentFile, from.nameWithoutExtension + ".jpg").renameTo(File(it.parentFile, it.nameWithoutExtension + ".jpg"))
            MediaInfo.moved(ctx, from, it)
        }
        val last = move(move(first, "2.mp3"), "3.mp3")
        for (clear in listOf(false, true)) {
            File(ctx.cacheDir, "artwork").listFiles().orEmpty().forEach { it.delete() }
            if (clear) MediaInfo.clear(ctx, emptyList())
            MediaInfo.restore(ctx, art)
            assertDecodes(art)
            assertNotEquals("the song has its own", art, MediaInfo.load(ctx, last).art)
        }
    }

    @Test fun `a song that can't be read for a moment keeps its title and gets its cover back`() = runTest {
        val song = song("1.mp3", MediaMetadataRetriever.METADATA_KEY_TITLE to "One")
        val art = coverOf(song)
        art.delete()
        unreadable(song)
        val during = MediaInfo.load(ctx, song)
        assertEquals("One", during.title)
        assertEquals(null, during.art)
        ShadowMediaMetadataRetriever.reset()
        MediaInfo.restore(ctx, art)
        assertDecodes(art)
        assertEquals(art, MediaInfo.load(ctx, song).art)
    }

    @Test fun `a song that couldn't be read the first time is read again`() = runTest {
        val song = song("1.mp3")
        unreadable(song)
        assertEquals(0L, MediaInfo.load(ctx, song).durationMs)
        ShadowMediaMetadataRetriever.reset()
        ShadowMediaMetadataRetriever.addMetadata(song.path, MediaMetadataRetriever.METADATA_KEY_DURATION, "61000")
        assertEquals(61000L, MediaInfo.load(ctx, song).durationMs)
    }

    private fun unreadable(song: File) = ShadowMediaMetadataRetriever.addException(DataSource.toDataSource(song.path), RuntimeException("busy"))

    private fun assertDecodes(picture: File) = assertTrue(picture.exists() && BitmapFactory.decodeFile(picture.path) != null)

    @Test fun `a picture that belongs to no song is left alone`() = runTest {
        val other = File(tmp.root, "other.jpg")
        MediaInfo.restore(ctx, other)
        assertFalse(other.exists())
    }
}
