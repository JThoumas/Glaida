package app.glaida.data

import app.glaida.data.Lyrics.Line
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class LyricsTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun lines(text: String) = Lyrics.parse(text)?.lines.orEmpty().map { it.timeMs to it.text }

    @Test fun `times have up to three decimals`() {
        assertEquals(
            listOf(1_000L to "a", 62_500L to "b", 63_250L to "c", 64_125L to "d", 65_070L to "e"),
            lines("[00:01]a\n[01:02.5]b\n[01:03.25] c \n[1:04.125]d\n[01:05:07]e"),
        )
        assertTrue(Lyrics.parse("[00:01]a\n[00:02]b")!!.timed)
    }

    @Test fun `a line with several times comes up at each of them`() {
        assertEquals(listOf(1_000L to "la", 2_000L to "other", 9_000L to "la"), lines("[00:01.00][00:09.00]la\n[00:02.00]other"))
    }

    @Test fun `a positive offset brings the lines sooner, but not before the start`() {
        assertEquals(listOf(0L to "a", 1_500L to "b"), lines("[offset:+500]\n[00:00.20]a\n[00:02.00]b"))
        assertEquals(listOf(1_500L to "a"), lines("[00:01.00]a\n[offset: -500]"))
        assertEquals("not a number", listOf(1_000L to "a"), lines("[offset:soon]\n[00:01.00]a"))
    }

    @Test fun `information about the song isn't a line`() {
        assertEquals(listOf(1_000L to "a"), lines("[ar:Someone]\n[ti:One]\n[length: 03:00]\n[#:note]\n[00:01.00]a"))
        assertEquals(listOf(0L to "a"), lines("[ar:Someone]\n[by:Nobody]\n\na"))
    }

    @Test fun `the times of single words are left out`() {
        assertEquals(listOf(1_000L to "la la la"), lines("[00:01.00]<00:01.00> la <00:01.50> la [00:02.00]la"))
    }

    @Test fun `an empty line with a time is a pause`() {
        assertEquals(listOf(1_000L to "a", 2_000L to "", 3_000L to "b"), lines("[00:01.00]a\n[00:02.00]\n\n[00:03.00]b"))
    }

    @Test fun `text without a time belongs to the line above it`() {
        assertEquals(listOf(1_000L to "a\nmore", 2_000L to "b"), lines("intro\n[00:01.00]a\nmore\n[00:02.00]b"))
    }

    @Test fun `a heading between timed lines stays, information about the song doesn't`() {
        assertEquals(
            listOf(1_000L to "a\n[Chorus: Someone]", 2_000L to "b"),
            lines("[00:01.00]a\n[Chorus: Someone]\n[by:Nobody]\n[00:02.00]b"),
        )
    }

    @Test fun `text without any times is plain, with its headings and gaps`() {
        val l = Lyrics.parse("\uFEFF\n[Verse 1]\r\nla la  \r\n\r\n[Chorus: Everyone]\rla\n\n")!!
        assertFalse(l.timed)
        assertEquals(listOf("[Verse 1]", "la la", "", "[Chorus: Everyone]", "la"), l.lines.map { it.text })
        assertEquals("never a current line", -1, l.lineAt(5_000))
    }

    @Test fun `times that are all the same say nothing`() {
        val l = Lyrics.parse("[00:00.00]a\n[00:00.00]b")!!
        assertFalse(l.timed)
        assertEquals(listOf("a", "b"), l.lines.map { it.text })
    }

    @Test fun `nothing to show is no lyrics`() {
        for (text in listOf("", " \n\t\n", "[ar:Someone]\n[ti:One]", "[00:01.00]\n[00:02.00]  ", "\uFEFF")) assertNull(text, Lyrics.parse(text))
    }

    @Test fun `broken times don't stop the rest`() {
        assertEquals(listOf(1_000L to "a\n[00:xx]b\n[99999999999:00]c", 2_000L to "d"), lines("[00:01.00]a\n[00:xx]b\n[99999999999:00]c\n[00:02.00]d"))
    }

    @Test fun `the current line is the last one that has started`() {
        val l = Lyrics(listOf(Line(1_000, "a"), Line(2_000, "b"), Line(2_000, "b in another language"), Line(3_000, "c")), timed = true)
        assertEquals(listOf(-1, 0, 0, 1, 1, 3, 3), listOf(0L, 1_000L, 1_999L, 2_000L, 2_999L, 3_000L, 99_000L).map(l::lineAt))
    }

    @Test fun `it knows the usual encodings`() {
        val text = "[00:01.00]Größe é"
        for (c in listOf(Charsets.UTF_8, Charsets.UTF_16LE, Charsets.UTF_16BE, Charsets.UTF_16, charset("windows-1252"))) {
            assertEquals("$c", text, Lyrics.decode(text.toByteArray(c)))
        }
        for (c in listOf(Charsets.UTF_8, Charsets.UTF_16LE, Charsets.UTF_16BE)) {
            assertEquals("$c with a mark", text, Lyrics.decode("\uFEFF$text".toByteArray(c)))
        }
        assertEquals("", Lyrics.decode(ByteArray(0)))
    }

    @Test fun `the file with the song's own name goes first, then the phone's language, then the others`() {
        fun find(vararg siblings: String, language: String = "en") = Lyrics.find("One.mp3", siblings.toList(), language)
        assertEquals(listOf("One.LRC", "One.en.lrc"), find("One.en.lrc", "One.LRC", "One.mp3", "Two.lrc"))
        assertEquals(listOf("One.en.lrc", "One.de.lrc", "One.fr.lrc"), find("One.fr.lrc", "One.en.lrc", "One.de.lrc", "One.srt", "One.mp3"))
        assertEquals(listOf("One.pt-BR.lrc", "One.en.lrc"), find("One.en.lrc", "One.pt-BR.lrc", "One.mp3", language = "pt"))
        assertEquals("none in the phone's language", listOf("One.de.lrc", "One.fr.lrc"), find("One.fr.lrc", "One.de.lrc", "One.mp3"))
        assertEquals(emptyList<String>(), find("One.mp3", "One.jpg", "One more.lrc", "Two.lrc"))
        assertEquals("another song's", emptyList<String>(), find("One.mp3", "One.en.mp3", "One.en.lrc"))
    }

    private fun song(name: String = "song.mp3") = File(tmp.root, name).apply {
        writeBytes(LyricsTest::class.java.getResourceAsStream("/tags/$name")!!.readBytes())
    }

    private fun load(f: File) = runBlocking { Lyrics.load(f) }

    @Test fun `timed lyrics in a file win over plain ones in the song, which win over a plain file`() {
        val f = song()
        assertEquals(listOf("La la", "la"), load(f)!!.lines.map { it.text })
        val lrc = File(tmp.root, "song.lrc")
        lrc.writeText("plain")
        assertEquals(listOf("La la", "la"), load(f)!!.lines.map { it.text })
        lrc.writeText("[00:01.00]timed")
        assertEquals(listOf(Line(1_000, "timed")), load(f)!!.lines)
    }

    @Test fun `a timed file with a language wins over a plain one with the song's name`() {
        val f = File(tmp.root, "none.mp3").apply { writeText("not a song") }
        File(tmp.root, "none.lrc").writeText("plain")
        val other = File(tmp.root, "none.en.lrc").apply { writeText("also plain") }
        assertEquals(listOf("plain"), load(f)!!.lines.map { it.text })
        other.writeText("[00:01.00]timed")
        assertEquals(listOf(Line(1_000, "timed")), load(f)!!.lines)
    }

    @Test fun `a file that's too large isn't read`() {
        val f = File(tmp.root, "none.mp3").apply { writeText("not a song") }
        val lrc = File(tmp.root, "none.lrc")
        lrc.writeText("[00:01.00]a")
        assertEquals(1, load(f)!!.lines.size)
        lrc.writeText("[00:01.00]" + "a".repeat(1_100_000))
        assertNull(load(f))
    }

    @Test fun `a song that's gone has no lyrics`() = assertNull(load(File(tmp.root, "gone.mp3")))

    private fun source(f: File) = runBlocking { Lyrics.source(f) }

    @Test fun `for editing, there's the text as it's written and the file it's from`() {
        val f = song()
        assertEquals("La la\nla" to null, source(f)!!.let { it.text to it.file })
        val lrc = File(tmp.root, "song.lrc").apply { writeText("\uFEFF[ar:Someone]\r\n[00:01.00]timed\r\n") }
        assertEquals(Lyrics.Source("[ar:Someone]\n[00:01.00]timed\n", lrc), source(f))
        assertNull(source(File(tmp.root, "gone.mp3")))
    }

    @Test fun `text that shows nothing can still be edited`() {
        val f = File(tmp.root, "none.wav").apply { writeText("not a song") }
        assertNull(source(f))
        val lrc = File(tmp.root, "none.lrc").apply { writeText("[ar:Someone]") }
        assertNull(load(f))
        assertEquals(Lyrics.Source("[ar:Someone]", lrc), source(f))
    }

    @Test fun `new lyrics go to the tags, or to a file if the tags can't be changed`() {
        val (mp3, wav) = listOf("One.mp3", "One.wav").map { File(tmp.root, it) }
        val lrc = File(tmp.root, "One.lrc")
        val other = File(tmp.root, "One.en.lrc")
        assertNull(Lyrics.target(mp3, null))
        assertNull(Lyrics.target(mp3, Lyrics.Source("a", null)))
        assertEquals(lrc, Lyrics.target(wav, null))
        assertEquals("they go back to where they're from", other, Lyrics.target(mp3, Lyrics.Source("a", other)))
        assertEquals(other, Lyrics.target(wav, Lyrics.Source("a", other)))
        assertEquals(lrc, Lyrics.target(wav, Lyrics.Source("a", null)))
    }

    private fun left() = tmp.root.list()!!.sorted()

    @Test fun `lyrics are saved in a file, which is replaced in one step`() {
        val lrc = File(tmp.root, "One.lrc")
        assertTrue(Lyrics.write(lrc, "[00:01.00]Größe", before = null))
        assertEquals("[00:01.00]Größe", lrc.readText())
        assertTrue(Lyrics.write(lrc, "new", before = "[00:01.00]Größe"))
        assertEquals("new", lrc.readText())
        assertEquals(listOf("One.lrc"), left())
    }

    @Test fun `a file that's in the way, or changed meanwhile, is never overwritten or deleted`() {
        val lrc = File(tmp.root, "One.lrc").apply { writeText("from another app") }
        assertFalse(Lyrics.write(lrc, "new", before = null))
        assertFalse(Lyrics.write(lrc, "new", before = "old"))
        assertFalse(Lyrics.write(lrc, "", before = "old"))
        assertEquals("from another app", lrc.readText())
        assertEquals(listOf("One.lrc"), left())
        assertFalse("gone", Lyrics.write(File(tmp.root, "Two.lrc"), "new", before = "old"))
    }

    @Test fun `without any text the file is deleted`() {
        val lrc = File(tmp.root, "One.lrc").apply { writeText("a\r\nb") }
        assertTrue(Lyrics.write(lrc, " \n", before = "a\nb"))
        assertEquals(emptyList<String>(), left())
        assertFalse("nothing to delete or save", Lyrics.write(lrc, "", before = null))
    }

    @Test fun `a chosen file has to be text and not too large`() {
        fun read(bytes: ByteArray) = Lyrics.readChosen(bytes.inputStream())
        assertEquals("a\n\tb\n", read("\uFEFFa\r\n\tb\r".toByteArray()))
        assertEquals("Größe", read("Größe".toByteArray(charset("windows-1252"))))
        assertEquals("[00:01.00]a", read("[00:01.00]a".toByteArray(Charsets.UTF_16LE)))
        assertNull("a picture", read(byteArrayOf(-1, -40, -1, -32, 0, 16, 74, 70, 73, 70, 0, 1)))
        assertNull("too large", read(ByteArray(1_000_001) { 'a'.code.toByte() }))
        assertEquals("just right", 1_000_000, read(ByteArray(1_000_000) { 'a'.code.toByte() })!!.length)
    }
}
