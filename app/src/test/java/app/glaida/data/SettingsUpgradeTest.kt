package app.glaida.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class SettingsUpgradeTest {
    @Test fun `the first read after an update already has the upgraded settings`() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        // What v1.3.1 left behind, written by a store of its own that is closed again.
        val scope = CoroutineScope(Dispatchers.IO + Job())
        PreferenceDataStoreFactory.create(scope = scope) { context.preferencesDataStoreFile("glaida_settings") }
            .edit { it[P.prefsVersion.key] = 2; it[P.playerStyle.key] = "classic" }
        scope.coroutineContext.job.cancelAndJoin()

        val settings = SettingsRepository(context).snapshot()
        assertEquals("sheet", settings[P.playerSize])
        assertEquals("classic", settings[P.playerStyle])
        assertEquals(3, settings[P.prefsVersion])
    }
}
