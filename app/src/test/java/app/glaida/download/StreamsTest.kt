package app.glaida.download

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The files in `streams` have the streams of real videos, or some made up like them, and which of those yt-dlp 2026.12.12 takes for
 * each choice in the options, with the formats and sorting that RequestBuilder gives it.
 */
class StreamsTest {
    private fun file(name: String): JsonObject = Json.parseToJsonElement(javaClass.getResource("/streams/$name.json")!!.readText()).jsonObject
    private fun formats(name: String) = InfoFetcher.parse("u", file(name)).formats

    private fun audio(format: String = "m4a", convert: String = "none", custom: Boolean = false) =
        Streams.Wish(true, "best", format, convert, compat = true, av1 = false, allAudio = false, custom = custom)

    private fun video(resolution: String = "best", compat: Boolean = true, av1: Boolean = false, allAudio: Boolean = false, custom: Boolean = false, youtube: Boolean = false) =
        Streams.Wish(false, resolution, "m4a", "none", compat, av1, allAudio, custom, youtube)

    /** From the name of a case, such as "video 1080 compat all". */
    private fun wish(case: String): Streams.Wish {
        val words = case.split(' ')
        if (words[0] == "audio") return if (words[1] == "convert") audio(convert = "mp3") else audio(words[1])
        return video(words[1], "compat" in words, "av1" in words, "all" in words, youtube = "youtube" in words)
    }

    private fun ids(pick: Streams.Pick?) = pick?.all?.joinToString("+") { it.id }

    private fun check(name: String) {
        val formats = formats(name)
        val expected = file(name)["expected"]!!.jsonObject
        assertTrue(expected.size > 50)
        assertEquals(expected.mapValues { it.value.jsonPrimitive.contentOrNull }, expected.mapValues { ids(Streams.suggest(formats, wish(it.key))) })
    }

    @Test fun `it takes what yt-dlp takes of a song`() = check("song")
    @Test fun `it takes what yt-dlp takes of a video with HDR`() = check("hdr")
    @Test fun `it takes what yt-dlp takes with surround sound, languages and a stream that has both`() = check("mixed")
    @Test fun `it takes what yt-dlp takes if the only video has sound`() = check("only18")
    @Test fun `it takes what yt-dlp takes in portrait`() = check("portrait")
    @Test fun `it takes what yt-dlp takes if the codecs aren't known`() = check("archive")
    @Test fun `it takes what yt-dlp takes from a site with only sound`() = check("onlysound")
    @Test fun `it takes what yt-dlp takes of a video without sound`() = check("nosound")

    @Test fun `the best available sound is what yt-dlp takes without a format`() {
        for (name in listOf("song", "hdr", "mixed", "only18", "portrait", "archive", "onlysound", "nosound")) {
            // The same request as for a song that is converted.
            assertEquals(name, file(name)["expected"]!!.jsonObject["audio convert"]!!.jsonPrimitive.contentOrNull, ids(Streams.suggest(formats(name), audio("best"))))
        }
        assertEquals("251", ids(Streams.suggest(formats("song"), audio("best"))))
    }

    @Test fun `a format of the user's own can't be told`() {
        assertNull(Streams.suggest(formats("song"), audio(custom = true)))
        assertNull(Streams.request(formats("song"), audio(custom = true), null, null))
        assertNull(Streams.request(formats("song"), video(), null, null))
    }

    private fun chosen(name: String, w: Streams.Wish, video: String?, sound: String?) =
        ids(Streams.choose(formats(name), w, video, sound)) to Streams.request(formats(name), w, video, sound)

    @Test fun `a chosen song is taken`() {
        assertEquals("251" to "251", chosen("song", audio(), null, "251"))
        assertEquals("249" to "249", chosen("song", audio(custom = true), null, "249"))
    }

    @Test fun `a chosen video gets the best sound that fits`() {
        assertEquals("313+140" to "313+ba/313", chosen("song", video(), "313", null))
        assertEquals("313+251" to "313+ba/313", chosen("song", video(compat = false), "313", null))
        assertEquals("313+251" to "313+251", chosen("song", video(), "313", "251"))
        // Not the worst, though that was the choice for the resolution.
        assertEquals("313+140" to "313+ba/313", chosen("song", video("worst"), "313", null))
        assertEquals("313+mergeall[vcodec=none]/313", chosen("song", video(allAudio = true), "313", null).second)
        assertEquals("313" to "313+ba/313", chosen("song", video(custom = true), "313", null))
    }

    @Test fun `a chosen sound gets the video that fits`() {
        assertEquals("137+251" to "137+251", chosen("song", video(), null, "251"))
        assertEquals("135+251" to "135+251", chosen("song", video("480"), null, "251"))
        assertEquals(null to "bv+251", chosen("song", video(custom = true), null, "251"))
        // The one with its own sound would have been taken, but can't have another.
        assertEquals("134+251" to "134+251", chosen("mixed", video("360"), null, "251"))
    }

    @Test fun `a video with its own sound gets no other`() {
        assertEquals("18" to "18", chosen("mixed", video(), "18", null))
        assertEquals("18" to "18", chosen("mixed", video(), "18", "251"))
    }

    @Test fun `a chosen sound is taken alone if no video can be added to it`() {
        assertEquals("hls_opus" to "hls_opus", chosen("onlysound", video(), null, "hls_opus"))
        assertEquals(null to "hls_opus", chosen("onlysound", video(custom = true), null, "hls_opus"))
        // The only video has its own sound.
        val sound = formats("only18").last { it.onlyAudio }.id
        assertEquals(sound to sound, chosen("only18", video(), null, sound))
    }

    @Test fun `a choice still counts while the streams aren't known`() {
        assertEquals("313+ba/313", Streams.request(emptyList(), video(), "313", null))
        assertEquals("bv+251", Streams.request(emptyList(), video(), null, "251"))
        assertEquals("251", Streams.request(emptyList(), audio(), null, "251"))
    }

    @Test fun `a missing size is worked out from the length`() {
        val all = formats("song").associateBy { it.id }
        assertEquals(3449447L to false, all.getValue("140").let { it.sizeBytes to it.sizeGuessed })
        assertEquals((213 * 168.13 * 125).toLong() to true, all.getValue("269").let { it.sizeBytes to it.sizeGuessed })
        assertEquals(0L, formats("archive").minOf { it.kbps }.toLong())
    }

    @Test fun `a stream has what the site says about it`() {
        val song = formats("song").first { it.id == "140" }
        assertEquals(listOf(130, 44100, 2, "en"), listOf(song.kbps, song.sampleRate, song.channels, song.language))
        val video = formats("hdr").first { it.id == "335" }
        assertEquals(listOf(1080, 60, true, false), listOf(video.lines, video.fps, video.hdr, video.hasAudio))
    }
}
