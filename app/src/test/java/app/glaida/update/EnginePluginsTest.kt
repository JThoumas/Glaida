package app.glaida.update

import android.app.Application
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Runs the yt-dlp that comes with the app, with the computer's own Python. It works out the names of the files, but loads nothing. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class EnginePluginsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dir by lazy { File(tmp.root, "plugins") }
    private val music by lazy { tmp.newFolder("music") }

    private fun request(keepBoth: Boolean) = YoutubeDLRequest("u").also { EnginePlugins(dir).addTo(it, keepBoth) }

    @Test fun `yt-dlp gets the plugins, and keeps both only if asked to`() {
        assertEquals(dir.path, request(false).getOption("--plugin-dirs"))
        assertFalse(request(false).hasOption("--use-postprocessor"))
        assertEquals("GlaidaKeepBoth:when=video", request(true).getOption("--use-postprocessor"))
        assertTrue(File(dir, "glaida/yt_dlp_plugins/extractor/glaida_cache.py").readText().contains("_ENABLE_PREPROCESSED_PLAYER_CACHE = True"))
    }

    @Test fun `a plugin of an earlier version is replaced`() {
        val f = File(dir, "glaida/yt_dlp_plugins/extractor/glaida_cache.py").apply { parentFile!!.mkdirs(); writeText("old") }
        request(false)
        assertFalse("old" == f.readText())
    }

    @Test fun `without the plugins yt-dlp still runs`() {
        dir.writeText("a file in its place")
        assertFalse(request(true).hasOption("--plugin-dirs"))
        assertFalse(request(true).hasOption("--use-postprocessor"))
    }

    private val formats = """
        {"format_id": "249", "url": "http://localhost/a", "ext": "webm", "vcodec": "none", "acodec": "opus", "abr": 60.6},
        {"format_id": "140", "url": "http://localhost/b", "ext": "m4a", "vcodec": "none", "acodec": "mp4a.40.2", "abr": 129.5},
        {"format_id": "9", "url": "http://localhost/c", "ext": "mp3", "vcodec": "none", "acodec": null},
        {"format_id": "299", "url": "http://localhost/d", "ext": "mp4", "vcodec": "avc1.64002a", "acodec": "none", "width": 1920, "height": 1080, "fps": 60, "format_note": "1080p60"},
        {"format_id": "335", "url": "http://localhost/e", "ext": "webm", "vcodec": "vp09.02.51.10", "acodec": "none", "width": 1080, "height": 1920, "fps": 30, "dynamic_range": "HDR10"}
    """

    /** What yt-dlp prints if the folder has the files [there]: normally the name of the file before the sound is taken out of it. */
    private fun names(there: List<String>, vararg options: String, more: String = "", template: String = "%(title)s.%(ext)s"): List<String> {
        assumeTrue(runCatching { ProcessBuilder("python3", "--version").start().waitFor() == 0 }.getOrDefault(false))
        music.listFiles()!!.forEach { it.delete() }
        there.forEach { File(music, it).writeText("old") }
        val info = File(tmp.root, "info.json").apply {
            writeText("""{"id": "x", "title": "100% Song", "extractor": "a", "extractor_key": "A", "webpage_url": "http://localhost/", "thumbnails": [{"url": "http://localhost/t.jpg"}], $more "formats": [$formats]}""")
        }
        val plugins = request(true).let { listOf("--plugin-dirs", it.getOption("--plugin-dirs")!!, "--use-postprocessor", it.getOption("--use-postprocessor")!!) }
        val command = listOf("python3", "-I", File(System.getProperty("glaida.mutagen")!!, "yt-dlp").path, "--ignore-config", "--simulate", "--load-info-json", info.path) +
            plugins + listOf("-P", music.path, "-o", template, "--print", "filename", "--print", "before_dl:item %(filename)s") + options
        val p = ProcessBuilder(command).redirectError(File(tmp.root, "errors")).start()
        val out = p.inputStream.reader().readText().trim().lines().map { it.replace("${music.path}/", "") }
        assertEquals(File(tmp.root, "errors").readText(), 0, p.waitFor())
        assertTrue(there.all { File(music, it).readText() == "old" })
        return out
    }

    @Test fun `a new song keeps its name`() {
        assertEquals(listOf("100% Song.webm"), names(emptyList(), "-x", "-f", "249"))
        // Another type is another file.
        assertEquals(listOf("100% Song.webm"), names(listOf("100% Song.m4a", "100% Song.webm"), "-x", "-f", "249"))
    }

    @Test fun `a song that is there gets its quality in the name`() {
        assertEquals(listOf("100% Song (Opus 61 kbps).webm"), names(listOf("100% Song.opus"), "-x", "-f", "249"))
        assertEquals(listOf("100% Song (M4A 130 kbps).m4a"), names(listOf("100% Song.m4a"), "-x", "-f", "140"))
        assertEquals(listOf("100% Song (MP3).mp3"), names(listOf("100% Song.mp3"), "-x", "-f", "9"))
    }

    @Test fun `a converted song has the quality it's converted to`() {
        assertEquals(listOf("100% Song (MP3 192 kbps).webm"), names(listOf("100% Song.mp3"), "-x", "-f", "249", "--audio-format", "mp3", "--audio-quality", "192K"))
        assertEquals(listOf("100% Song (MP3 best).webm"), names(listOf("100% Song.mp3"), "-x", "-f", "249", "--audio-format", "mp3", "--audio-quality", "0"))
        // This one has the format already, so it isn't converted.
        assertEquals(listOf("100% Song (M4A 130 kbps).m4a"), names(listOf("100% Song.m4a"), "-x", "-f", "140", "--audio-format", "m4a", "--audio-quality", "192K"))
    }

    @Test fun `a video that is there gets its resolution in the name`() {
        assertEquals(listOf("100% Song (1080p60 H.264).mp4"), names(listOf("100% Song.mp4"), "-f", "299+140"))
        assertEquals(listOf("100% Song (1080p HDR VP9).webm"), names(listOf("100% Song.webm"), "-f", "335+249"))
        // yt-dlp makes it an MKV, because WebM can't have a cover.
        assertEquals(listOf("100% Song (1080p HDR VP9).webm"), names(listOf("100% Song.mkv"), "-f", "335+249", "--embed-thumbnail"))
    }

    @Test fun `with the same quality there too, nothing is loaded`() {
        val same = "100% Song (Opus 61 kbps).opus"
        assertEquals(listOf("item $same", same), names(listOf("100% Song.opus", same), "-x", "-f", "249"))
    }

    @Test fun `the name follows the other rules for names`() {
        assertEquals(listOf("100%_Song_Opus_61_kbps.webm"), names(listOf("100%_Song.opus"), "-x", "-f", "249", "--restrict-filenames"))
        assertEquals(listOf("x - 100% Song (Opus 61 kbps).webm"), names(listOf("x - 100% Song.opus"), "-x", "-f", "249", template = "%(id)s - %(title)s.%(ext)s"))
    }

    @Test fun `the songs of a playlist keep their names`() =
        assertEquals(listOf("100% Song.webm"), names(listOf("100% Song.opus"), "-x", "-f", "249", more = """"playlist_index": 2, "playlist": "List","""))
}
