package app.glaida.download

import app.glaida.data.db.LinkedSong
import app.glaida.download.PlaylistSync.Outcome
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PlaylistSyncTest {
    private fun entry(id: String, title: String = "Song $id", index: Int = 1) = PlaylistEntry(index, title, 10, "youtube $id")
    private val songs = listOf(entry("a"), entry("b"), entry("c"))

    private fun outcome(
        archive: Set<String>, newFiles: Int, error: String? = null, isVideo: Boolean = false,
        plan: PlaylistSync.Plan = PlaylistSync.Plan(songs, 0),
    ) = PlaylistSync.outcome(plan, archive, newFiles, isVideo, error)

    // --- what to download ---

    @Test fun `only entries missing from the archive are new`() {
        val archive = PlaylistSync.parseArchive("youtube a\r\n\n  youtube c \n")
        assertEquals(listOf("youtube b"), PlaylistSync.plan(songs, archive).new.map { it.archiveKey })
    }

    @Test fun `unavailable videos are counted, not downloaded, and ignored once saved`() {
        val entries = songs + entry("p", "[Private video]") + entry("d", "[Deleted video]")
        val plan = PlaylistSync.plan(entries, setOf("youtube d"))
        assertEquals(3, plan.new.size)
        assertEquals(1, plan.unavailable)
    }

    @Test fun `a video listed twice is one download`() =
        assertEquals(1, PlaylistSync.plan(listOf(entry("a", index = 1), entry("a", index = 2)), emptySet()).new.size)

    // --- which files its songs are ---

    private val archive = setOf("youtube a", "youtube b", "youtube c")

    private fun names(
        printed: Map<String, String> = emptyMap(), earlier: List<LinkedSong> = emptyList(), files: List<String> = emptyList(),
        entries: List<PlaylistEntry> = songs, archive: Set<String> = this.archive,
        match: suspend (List<PlaylistEntry>, List<File>) -> Map<String, File> = { _, _ -> emptyMap() },
    ) = runBlocking { PlaylistSync.songs(entries, archive, printed, earlier, files.map(::File), match) }.map { "${it.key.substringAfter(' ')}=${it.name}" }

    @Test fun `songs keep the order of the playlist, wherever their names come from`() {
        val asked = mutableListOf<Pair<List<String?>, List<String>>>()
        val found = names(
            printed = mapOf("youtube c" to "C.m4a"), earlier = listOf(LinkedSong("youtube a", "A.m4a")), files = listOf("A.m4a", "B.m4a", "C.m4a"),
        ) { left, files ->
            asked += left.map { it.archiveKey } to files.map { it.name }
            mapOf("youtube b" to File("/x/B.m4a"))
        }
        assertEquals(listOf("a=A.m4a", "b=B.m4a", "c=C.m4a"), found)
        assertEquals("only for the rest", listOf(listOf<String?>("youtube b") to listOf("B.m4a")), asked)
    }

    @Test fun `a new place in the playlist counts, and a name whose file is gone doesn't`() {
        val earlier = listOf("a", "b", "c").map { LinkedSong("youtube $it", "$it.m4a") }
        assertEquals(listOf("c=c.m4a", "a=a.m4a"), names(earlier = earlier, files = listOf("a.m4a", "c.m4a"), entries = songs.reversed()))
        assertEquals(listOf("a=new.m4a"), names(mapOf("youtube a" to "new.m4a"), earlier, listOf("a.m4a", "new.m4a"), archive = setOf("youtube a")))
    }

    @Test fun `songs that were never downloaded are left out, and one listed twice counts once`() {
        assertEquals(listOf("a=A"), names(mapOf("youtube a" to "A", "youtube z" to "Z"), entries = songs + songs, archive = setOf("youtube a")))
    }

    // --- what can be linked ---

    @Test fun `mixes are told apart from playlists`() {
        assertTrue(PlaylistSync.isMix("https://www.youtube.com/watch?v=abc&list=RDabc&start_radio=1"))
        assertTrue(PlaylistSync.isMix("https://www.youtube.com/playlist?list=RDMMabc"))
        assertFalse(PlaylistSync.isMix("https://www.youtube.com/playlist?list=PLRDabc"))
        assertFalse(PlaylistSync.isMix("https://music.youtube.com/playlist?list=RDCLAK5uy_abc"))
        assertFalse(PlaylistSync.isMix("https://www.youtube.com/watch?v=RDabc"))
    }

    private fun info(vararg entries: PlaylistEntry, url: String = "https://www.youtube.com/playlist?list=PL1", playlist: Boolean = true) =
        MediaInfo(url, "t", "", null, 0, playlist, entries.toList(), emptyList())

    @Test fun `only playlists with known video ids can be linked`() {
        assertTrue(PlaylistSync.canLink(info(entry("a"))))
        assertFalse(PlaylistSync.canLink(info(entry("a"), playlist = false)))
        assertFalse(PlaylistSync.canLink(info()))
        assertFalse(PlaylistSync.canLink(info(entry("a"), PlaylistEntry(2, "Videos", 0))))
        assertFalse(PlaylistSync.canLink(info(entry("a"), url = "https://www.youtube.com/watch?v=a&list=RDa")))
    }

    @Test fun `lookup keeps the playlist's own link and the archive key of each video`() {
        val json = """{"_type":"playlist","title":"Mine","webpage_url":"https://www.youtube.com/playlist?list=PL1","entries":[
            {"_type":"url","ie_key":"Youtube","id":"aB-1","title":"One","duration":5},
            {"_type":"url","ie_key":"YoutubeTab","id":"UC1","title":"Videos"},
            {"_type":"playlist","ie_key":"Youtube","id":"x","title":"Nested"},
            {"id":"y","title":"No extractor"}]}"""
        val info = InfoFetcher.parse("https://youtu.be/aB-1?list=PL1", Json.parseToJsonElement(json).jsonObject)
        assertEquals("https://www.youtube.com/playlist?list=PL1", info.url)
        assertEquals(listOf("youtube aB-1", null, null, null), info.entries.map { it.archiveKey })
    }

    @Test fun `a single video keeps the link it was shared with`() {
        val o = Json.parseToJsonElement("""{"title":"One","webpage_url":"https://www.youtube.com/watch?v=1"}""").jsonObject
        assertEquals("https://youtu.be/1", InfoFetcher.parse("https://youtu.be/1", o).url)
    }

    // --- result texts ---

    private val allSaved = setOf("youtube a", "youtube b", "youtube c")

    @Test fun `nothing new is up to date`() {
        assertEquals(Outcome.UpToDate("Up to date"), PlaylistSync.upToDate(PlaylistSync.Plan(emptyList(), 0)))
        assertEquals(Outcome.UpToDate("Up to date · 2 unavailable"), PlaylistSync.upToDate(PlaylistSync.Plan(emptyList(), 2)))
    }

    @Test fun `new files are counted`() {
        assertEquals(Outcome.Synced("3 new songs"), outcome(allSaved, 3))
        assertEquals(Outcome.Synced("1 new song"), outcome(allSaved, 1)) // two were already in the folder
        assertEquals(Outcome.Synced("1 new video"), outcome(allSaved, 1, isVideo = true))
    }

    @Test fun `files that were all there already are up to date`() =
        assertEquals(Outcome.UpToDate("Up to date"), outcome(allSaved, 0))

    @Test fun `errors about unavailable videos only are not failures`() {
        val r = outcome(allSaved, 3, "ERROR: [youtube] p: Private video", plan = PlaylistSync.Plan(songs, 1))
        assertEquals(Outcome.Synced("3 new songs · 1 unavailable"), r)
    }

    @Test fun `an untitled entry is tried, and counted as unavailable if yt-dlp says it's private`() {
        val untitled = PlaylistSync.plan(listOf(entry("a", "Item 1")), emptySet())
        assertEquals(1, untitled.new.size)
        val private = "ERROR: [youtube] a: Private video. If the owner of this video has granted you access, please sign in."
        assertEquals(Outcome.UpToDate("Up to date · 1 unavailable"), outcome(emptySet(), 0, private, plan = untitled))
        // The same words about another video, or another error about this one, are still a failure.
        assertEquals(Outcome.Failed("Private video"), outcome(emptySet(), 0, "ERROR: [youtube] ab: Private video", plan = untitled))
        assertEquals(Outcome.Failed("Sign in to confirm"), outcome(emptySet(), 0, "ERROR: [youtube] a: Sign in to confirm", plan = untitled))
    }

    @Test fun `deleted videos are unavailable, in both ways YouTube says it`() {
        val err = "ERROR: [youtube] a: This video is unavailable\nERROR: [youtube] b: Video unavailable"
        assertEquals(Outcome.UpToDate("Up to date · 2 unavailable"), outcome(emptySet(), 0, err, plan = PlaylistSync.Plan(songs.take(2), 0)))
    }

    @Test fun `the reason is never an unavailable video's error`() {
        val private = "ERROR: [youtube] b: Private video"
        val plan = PlaylistSync.Plan(songs.take(2), 0)
        assertEquals(
            Outcome.Failed("unable to download video data: HTTP Error 403: Forbidden"),
            outcome(emptySet(), 0, "ERROR: unable to download video data: HTTP Error 403: Forbidden\n$private", plan = plan),
        )
    }

    @Test fun `blocked videos don't make every sync a failure`() {
        val err = "ERROR: [soundcloud] a: This video is DRM protected\n" +
            "ERROR: [youtube] b: The uploader has not made this video available in your country\n" +
            "ERROR: [youtube] c: This video is not available from your location due to geo restriction"
        assertEquals(Outcome.UpToDate("Up to date · 3 unavailable"), outcome(emptySet(), 0, err))
    }

    @Test fun `a rate limit is a failure, not an unavailable video`() {
        val limited = "Video unavailable. This content isn't available, try again later. The current session has been rate-limited by YouTube"
        val err = listOf("a", "b", "c").joinToString("\n") { "ERROR: [youtube] $it: $limited" }
        assertEquals(Outcome.Failed("3 songs failed: $limited"), outcome(emptySet(), 0, err))
    }

    @Test fun `unavailable and failed videos are counted apart`() {
        val err = "ERROR: [youtube] b: Video unavailable\nERROR: [youtube] c: Timed out"
        assertEquals(Outcome.Synced("1 new song · 1 failed: Timed out · 1 unavailable"), outcome(setOf("youtube a"), 1, err))
        assertEquals(Outcome.Failed("Timed out"), outcome(emptySet(), 0, err, plan = PlaylistSync.Plan(songs.drop(1), 0)))
    }

    @Test fun `some failed says how many and why`() {
        val err = "WARNING: x\nERROR: [youtube] c: Video is age restricted\nERROR: [youtube] p: Private video"
        assertEquals(Outcome.Synced("2 new songs · 1 failed: Video is age restricted"), outcome(setOf("youtube a", "youtube b"), 2, err))
    }

    @Test fun `all failed is a failure`() {
        assertEquals(Outcome.Failed("3 songs failed: No internet"), outcome(emptySet(), 0, "ERROR: No internet"))
        assertEquals(
            Outcome.Failed("Not available"),
            outcome(emptySet(), 0, "ERROR: [youtube] a: Not available", plan = PlaylistSync.Plan(songs.take(1), 0)),
        )
    }

    @Test fun `skipped without an error is not called up to date`() {
        assertEquals(Outcome.Synced("No new songs · 3 skipped"), outcome(emptySet(), 0))
        assertEquals(Outcome.Synced("2 new songs · 1 skipped"), outcome(setOf("youtube a", "youtube b"), 2))
    }
}
