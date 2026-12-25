package app.glaida

import app.glaida.data.P
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectedTabTest {
    @Test fun `tabs show the bar with themselves selected`() {
        for (tab in listOf("home", "folders", "history", "settings")) for (setting in listOf(true, false)) {
            assertEquals(tab, selectedTab(tab, setting))
        }
    }

    @Test fun `a folder shows the bar only with the setting, under Folders`() {
        assertEquals("folders", selectedTab("folder/{id}", true))
        assertNull(selectedTab("folder/{id}", false))
    }

    @Test fun `other pages never show the bar`() {
        for (page in listOf("settings/{page}", "license/{file}", "cookies", null)) assertNull(selectedTab(page, true))
    }

    @Test fun `nothing changes until the user changes it`() {
        assertTrue(P.homeLinkedPlaylists.default)
        assertTrue(P.homeRecent.default)
        assertFalse(P.folderNavBar.default)
    }
}
