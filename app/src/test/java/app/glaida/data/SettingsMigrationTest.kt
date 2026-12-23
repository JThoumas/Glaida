package app.glaida.data

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsMigrationTest {
    private fun v2(vararg style: String) = mutablePreferencesOf(P.prefsVersion.key to 2).also { e -> style.forEach { e[P.playerStyle.key] = it } }
    private fun MutablePreferences.size() = Settings(this)[P.playerSize]

    @Test fun `the player is full screen by default`() = assertEquals("full", P.playerSize.default)

    @Test fun `classic stays a sheet`() {
        val e = v2("classic").apply { migrate() }
        assertEquals("sheet", e.size())
        assertEquals("classic", e[P.playerStyle.key])
        assertEquals(3, e[P.prefsVersion.key])
    }

    @Test fun `modern stays full screen, whether it was picked or is the default`() {
        listOf(v2("modern"), v2()).forEach { e ->
            e.migrate()
            assertEquals("full", e.size())
            assertNull(e[P.playerSize.key])
            assertEquals(3, e[P.prefsVersion.key])
        }
    }

    @Test fun `an install from before versions were stored gets every step`() {
        val e = mutablePreferencesOf(P.lastAudioDestination.key to 4L, P.lastVideoDestination.key to 7L, P.playerStyle.key to "classic")
        e.migrate()
        assertEquals(4L, e[P.defaultAudioDestination.key])
        assertEquals(7L, e[P.defaultVideoDestination.key])
        assertEquals("sheet", e.size())
        assertEquals(3, e[P.prefsVersion.key])
    }

    @Test fun `a second run changes nothing, also after the size was changed by hand`() {
        val e = v2("classic").apply { migrate(); this[P.playerSize.key] = "full"; this[P.lastAudioDestination.key] = 9L }
        val before = e.asMap().toMap()
        e.migrate()
        assertEquals(before, e.asMap().toMap())
    }
}
