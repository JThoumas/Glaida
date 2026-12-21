package app.glaida.ui.sheet

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import app.glaida.data.P
import app.glaida.data.Settings
import app.glaida.data.db.Destination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** [defaultDestination] reads the right prefs per type; the choice itself is covered by FoldersTest. */
class DefaultDestinationTest {
    private fun d(id: Long, kind: String) = Destination(id = id, name = "f$id", path = "/f$id", kind = kind)

    private val all = listOf(d(1, "audio"), d(2, "audio"), d(3, "video"), d(4, "video"), d(5, "any"))

    @Test fun `audio uses the audio default`() {
        val s = Settings(preferencesOf(P.defaultAudioDestination.key to 2L, P.lastAudioDestination.key to 1L))
        assertEquals(2L, defaultDestination("audio", all, s)?.id)
    }

    @Test fun `video uses the video default, not the audio one`() {
        val s = Settings(preferencesOf(P.defaultAudioDestination.key to 2L, P.defaultVideoDestination.key to 4L))
        assertEquals(4L, defaultDestination("video", all, s)?.id)
    }

    @Test fun `command has no default and uses its own last folder`() {
        val s = Settings(preferencesOf(P.defaultAudioDestination.key to 2L, P.lastCommandDestination.key to 3L))
        assertEquals(3L, defaultDestination("command", all, s)?.id)
    }

    @Test fun `nothing set picks the first fitting folder`() {
        assertEquals(3L, defaultDestination("video", all, Settings(emptyPreferences()))?.id)
    }

    @Test fun `no folders`() = assertNull(defaultDestination("audio", emptyList(), Settings(emptyPreferences())))
}
