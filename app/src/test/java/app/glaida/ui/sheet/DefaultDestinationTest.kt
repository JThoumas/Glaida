package app.glaida.ui.sheet

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import app.glaida.data.P
import app.glaida.data.Settings
import app.glaida.data.db.Destination
import org.junit.Assert.assertEquals
import org.junit.Test

/** [defaultDestinations] reads the right prefs per type; the choice itself is covered by FoldersTest. */
class DefaultDestinationTest {
    private fun d(id: Long, kind: String) = Destination(id = id, name = "f$id", path = "/f$id", kind = kind)

    private val all = listOf(d(1, "audio"), d(2, "audio"), d(3, "video"), d(4, "video"), d(5, "any"))

    @Test fun `audio uses the audio default`() {
        val s = Settings(preferencesOf(P.defaultAudioDestination.key to 2L, P.lastAudioDestination.key to 1L))
        assertEquals(listOf(2L), defaultDestinations("audio", all, s).map { it.id })
    }

    @Test fun `video uses the video default, not the audio one`() {
        val s = Settings(preferencesOf(P.defaultAudioDestination.key to 2L, P.defaultVideoDestination.key to 4L))
        assertEquals(listOf(4L), defaultDestinations("video", all, s).map { it.id })
    }

    @Test fun `command has no default and uses its own last folder`() {
        val s = Settings(preferencesOf(P.defaultAudioDestination.key to 2L, P.lastCommandDestination.key to 3L))
        assertEquals(listOf(3L), defaultDestinations("command", all, s).map { it.id })
    }

    @Test fun `nothing set picks the first fitting folder`() {
        assertEquals(listOf(3L), defaultDestinations("video", all, Settings(emptyPreferences())).map { it.id })
    }

    @Test fun `no folders`() = assertEquals(emptyList<Destination>(), defaultDestinations("audio", emptyList(), Settings(emptyPreferences())))
}
