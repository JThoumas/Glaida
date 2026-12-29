package app.glaida.data

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RememberFoldersTest {
    private fun MutablePreferences.last(type: String) = Folders.last(type, Settings(this))

    @Test fun `all folders are remembered, for each type on its own`() {
        val e = mutablePreferencesOf()
        e.rememberFolders("audio", listOf(3, 1)); e.rememberFolders("video", listOf(2)); e.rememberFolders("command", listOf(4))
        assertEquals(listOf(3L, 1L), e.last("audio"))
        assertEquals(listOf(2L), e.last("video"))
        assertEquals(listOf(4L), e.last("command"))
    }

    @Test fun `the folder from before there were several still counts`() {
        assertEquals(listOf(5L), mutablePreferencesOf(P.lastAudioDestination.key to 5L).last("audio"))
        assertEquals(listOf(-1L), mutablePreferencesOf().last("audio"))
    }

    @Test fun `a removed folder is forgotten, and the others stay`() {
        val e = mutablePreferencesOf(P.defaultAudioDestination.key to 3L).apply { rememberFolders("audio", listOf(3, 1)); forgetFolder(3, "audio") }
        assertEquals(listOf(1L), e.last("audio"))
        assertEquals(-1L, Settings(e)[P.defaultAudioDestination])
        assertEquals(-1L, Settings(e)[P.lastAudioDestination])
        e.forgetFolder(1, "audio")
        assertEquals(listOf(-1L), e.last("audio"))
    }

    @Test fun `forgetting a folder for one type leaves the others alone`() {
        val e = mutablePreferencesOf().apply { rememberFolders("audio", listOf(3)); rememberFolders("video", listOf(3)); forgetFolder(3, "video") }
        assertEquals(listOf(3L), e.last("audio"))
        assertTrue(3L !in e.last("video"))
    }
}
