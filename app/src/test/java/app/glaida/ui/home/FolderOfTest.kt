package app.glaida.ui.home

import app.glaida.data.db.Destination
import app.glaida.data.db.HistoryItem
import org.junit.Assert.assertEquals
import org.junit.Test

class FolderOfTest {
    private val music = Destination(id = 1, name = "Music", path = "/s/Music", kind = "any")
    private val pods = Destination(id = 2, name = "Pods", path = "/s/Music/Pods", kind = "any")
    private fun item(path: String?) = HistoryItem(
        title = "t", url = "u", thumbnail = null, filePath = path, destinationName = "Music", isAudio = true, sizeBytes = 0, createdAt = 0, destinationId = 1,
    )
    private fun of(path: String?) = folderOf(item(path), listOf(music, pods))?.name

    @Test fun `follows a moved file, to the closest folder`() {
        assertEquals("Pods", of("/s/Music/Pods/a.mp3"))
        assertEquals("Music", of("/s/Music/Some playlist/a.mp3"))
        assertEquals("Music", of("/s/Music/Pods 2/a.mp3"))
    }

    @Test fun `otherwise it's the one it was downloaded to`() {
        assertEquals("Music", of(null))
        assertEquals("Music", of("/elsewhere/a.mp3"))
    }
}
