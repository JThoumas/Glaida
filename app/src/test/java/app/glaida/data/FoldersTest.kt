package app.glaida.data

import app.glaida.data.db.Destination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoldersTest {
    private fun d(id: Long, kind: String) = Destination(id = id, name = "f$id", path = "/f$id", kind = kind)

    private val audio = d(1, "audio")
    private val video = d(2, "video")
    private val any = d(3, "any")
    private val all = listOf(audio, video, any)

    @Test fun `audio folders take audio only`() {
        assertTrue(Folders.fits("audio", "audio"))
        assertFalse(Folders.fits("audio", "video"))
    }

    @Test fun `video folders take video only`() {
        assertTrue(Folders.fits("video", "video"))
        assertFalse(Folders.fits("video", "audio"))
    }

    @Test fun `any folders take everything`() {
        assertTrue(Folders.fits("any", "audio"))
        assertTrue(Folders.fits("any", "video"))
    }

    @Test fun `commands fit every folder`() {
        listOf("audio", "video", "any").forEach { assertTrue(it, Folders.fits(it, "command")) }
    }

    @Test fun `default wins over last used`() =
        assertEquals(any, Folders.preselect("audio", all, defaultId = 3, lastId = 1))

    @Test fun `last used when there is no default`() =
        assertEquals(any, Folders.preselect("video", all, defaultId = -1, lastId = 3))

    @Test fun `a default that no longer fits is skipped`() =
        assertEquals(audio, Folders.preselect("audio", all, defaultId = 2, lastId = 1))

    @Test fun `a removed default falls back to the last used`() =
        assertEquals(any, Folders.preselect("audio", all, defaultId = 99, lastId = 3))

    @Test fun `first fitting folder when nothing is remembered`() =
        assertEquals(video, Folders.preselect("video", all, defaultId = -1, lastId = -1))

    @Test fun `nothing when no folder fits`() =
        assertNull(Folders.preselect("video", listOf(audio), defaultId = -1, lastId = 1))

    @Test fun `no folders`() = assertNull(Folders.preselect("audio", emptyList(), 1, 1))

    @Test fun `only audio and video have a default pref`() {
        assertEquals(P.defaultAudioDestination, Folders.defaultPref("audio"))
        assertEquals(P.defaultVideoDestination, Folders.defaultPref("video"))
        assertNull(Folders.defaultPref("command"))
    }

    @Test fun `one folder gets the name as it is`() =
        assertEquals(mapOf(4L to "Car"), Folders.numbered("Car", listOf(4), listOf("Car")))

    @Test fun `several folders get numbers in their order`() =
        assertEquals(mapOf(4L to "Car 1", 2L to "Car 2"), Folders.numbered("Car", listOf(4, 2), listOf("Music")))

    @Test fun `numbers of other folders are skipped`() =
        assertEquals(mapOf(4L to "Car 2", 2L to "Car 4"), Folders.numbered("Car", listOf(4, 2), listOf("car 1", "Car 3")))
}
