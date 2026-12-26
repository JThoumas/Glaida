package app.glaida.data

import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.CommentFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import androidx.annotation.OptIn
import app.glaida.data.SongDetails.Tag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The songs in resources/tags were made with ffmpeg, which yt-dlp uses for the tags too. */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class SongDetailsTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun song(name: String) = File(tmp.root, name).apply {
        writeBytes(SongDetailsTest::class.java.getResourceAsStream("/tags/$name")!!.readBytes())
    }

    private val all = mapOf(
        Tag.Title to "One", Tag.Track to "3 of 12", Tag.Disc to "1 of 2", Tag.Year to "2005", Tag.Genre to "Rock",
        Tag.Artist to "Someone", Tag.Album to "An album", Tag.AlbumArtist to "Everyone", Tag.Composer to "Nobody",
        Tag.Comment to "https://example.com/one", Tag.Description to "Longer text\nhttps://example.com/two", Tag.Lyrics to "La la\nla",
    )

    /** ffmpeg puts the comment of these in the description, which has a longer text already. */
    private val vorbis = all - Tag.Comment + (Tag.Link to "https://example.com/one")

    @Test fun `an M4A file has all its tags, also those that Media3 leaves out`() {
        val d = SongDetails.read(song("song.m4a"))
        assertEquals(all, d.tags)
        assertEquals(listOf("AAC LC", 2, null, true), listOf(d.codec, d.channels, d.bitDepth, d.gapless))
    }

    @Test fun `an MP3 file has all its tags`() {
        val d = SongDetails.read(song("song.mp3"))
        assertEquals(all, d.tags)
        assertEquals(listOf("MP3", 1, null, true), listOf(d.codec, d.channels, d.bitDepth, d.gapless))
    }

    @Test fun `an Opus file has all its tags`() {
        val d = SongDetails.read(song("song.opus"))
        assertEquals(vorbis, d.tags)
        assertEquals(listOf("Opus", 1, null, true), listOf(d.codec, d.channels, d.bitDepth, d.gapless))
    }

    @Test fun `a FLAC file has a bit depth too`() {
        val d = SongDetails.read(song("song.flac"))
        assertEquals(vorbis, d.tags)
        assertEquals(listOf("FLAC", 1, 24, true), listOf(d.codec, d.channels, d.bitDepth, d.gapless))
    }

    @Test fun `without tags there are none`() = assertEquals(emptyMap<Tag, String>(), SongDetails.read(song("plain.m4a")).tags)

    @Test fun `a file that isn't media or is cut off has nothing, or what's left`() {
        assertEquals(SongDetails(), SongDetails.read(File(tmp.root, "x.mp3").apply { writeText("not a song") }))
        assertEquals(SongDetails(), SongDetails.read(File(tmp.root, "gone.mp3")))
        for (name in listOf("song.m4a", "song.mp3", "song.opus", "song.flac")) {
            val whole = song(name).readBytes()
            for (n in 0 until whole.size step 97) SongDetails.read(File(tmp.root, name).apply { writeBytes(whole.copyOf(n)) })
        }
    }

    @Test fun `a description that claims to be larger than the file is left out`() {
        val bytes = song("song.m4a").readBytes()
        val at = String(bytes, Charsets.ISO_8859_1).indexOf("ldes")
        for (i in 1..4) bytes[at - i] = 0x7f
        assertEquals("Short", Mp4Description.read(File(tmp.root, "song.m4a").apply { writeBytes(bytes) }))
        assertNull(Mp4Description.read(File(tmp.root, "x.m4a").apply { writeText("not a song") }))
    }

    @Test fun `several values are joined, and one isn't repeated`() = assertEquals(
        mapOf(Tag.Artist to "A, B", Tag.Title to "First"),
        SongDetails.tags(
            listOf(
                VorbisComment("ARTIST", "A"), VorbisComment("artist", "B"), VorbisComment("ARTIST", "A"),
                VorbisComment("TITLE", "First"), VorbisComment("TITLE", "Second"), VorbisComment("ENCODER", "x"), VorbisComment("ALBUM", " "),
            ),
        ),
    )

    @Test fun `a description that is only the link isn't shown twice`() = assertEquals(
        mapOf(Tag.Link to "https://a.b"),
        SongDetails.tags(listOf(VorbisComment("purl", "https://a.b"), VorbisComment("DESCRIPTION", "https://a.b"))),
    )

    @Test fun `ID3 oddities are understood`() = assertEquals(
        mapOf(Tag.Track to "4", Tag.Genre to "Rock", Tag.Comment to "Nice", Tag.Lyrics to "Là", Tag.Link to "https://a.b"),
        SongDetails.tags(
            listOf(
                TextInformationFrame("TRCK", null, listOf("4/0")), TextInformationFrame("TPOS", null, listOf("0")),
                TextInformationFrame("TCON", null, listOf("(17)")),
                CommentFrame("eng", "iTunNORM", "0001"), CommentFrame("eng", "", "Nice"),
                BinaryFrame("USLT", byteArrayOf(3) + "eng".toByteArray() + "d\u0000Là".toByteArray()), BinaryFrame("USLT", byteArrayOf(1)),
                TextInformationFrame("TXXX", "purl", listOf("https://a.b")),
            ),
        ),
    )

    @Test fun `lyrics in UTF-16 are read`() = assertEquals(
        mapOf(Tag.Lyrics to "La"),
        SongDetails.tags(listOf(BinaryFrame("USLT", byteArrayOf(1) + "eng".toByteArray() + "d\u0000".toByteArray(Charsets.UTF_16) + "La".toByteArray(Charsets.UTF_16)))),
    )
}
