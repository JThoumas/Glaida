package app.glaida

import android.app.Application
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class OpenTabTest {
    private lateinit var nav: NavHostController

    @Before fun setUp() {
        nav = NavHostController(RuntimeEnvironment.getApplication())
        nav.navigatorProvider.addNavigator(ComposeNavigator())
        nav.graph = nav.createGraph("home") {
            for (page in listOf("home", "folders", "folder/{id}", "history", "settings")) composable(page) {}
        }
    }

    private val at get() = nav.currentDestination?.route
    private val folder get() = nav.currentBackStackEntry?.arguments?.getString("id")

    @Test fun `Home leaves a folder that was opened from it`() {
        nav.navigate("folder/1")
        nav.openTab("home")
        assertEquals("home", at)
        assertFalse(nav.popBackStack("folder/{id}", inclusive = true))
    }

    @Test fun `Home doesn't bring the folder back after another tab`() {
        nav.navigate("folder/1")
        nav.openTab("settings")
        nav.openTab("home")
        assertEquals("home", at)
        nav.openTab("home")
        assertEquals("home", at)
    }

    @Test fun `a folder opened in Folders is still there after Home and other tabs`() {
        nav.openTab("folders")
        nav.navigate("folder/2")
        for (tab in listOf("home", "history", "settings")) {
            nav.openTab(tab)
            assertEquals(tab, at)
            nav.openTab("folders")
            assertEquals("folder/{id}", at)
            assertEquals("2", folder)
        }
    }

    @Test fun `a folder opened from Home doesn't take the place of the one in Folders`() {
        nav.openTab("folders")
        nav.navigate("folder/2")
        nav.openTab("home")
        nav.navigate("folder/1")
        nav.openTab("home")
        nav.openTab("folders")
        assertEquals("2", folder)
    }

    @Test fun `Folders leads out of a folder to the list`() {
        nav.navigate("folder/1")
        nav.openTab("folders")
        assertEquals("folders", at)
        nav.navigate("folder/1")
        nav.openTab("folders")
        assertEquals("folders", at)
    }
}
