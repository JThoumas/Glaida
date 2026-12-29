package app.glaida.ui.sheet

import app.glaida.data.db.Destination
import org.junit.Assert.assertEquals
import org.junit.Test

class ChosenFoldersTest {
    private fun d(id: Long, kind: String) = Destination(id = id, name = "f$id", path = "/f$id", kind = kind)
    private val all = listOf(d(1, "audio"), d(2, "video"), d(3, "any"))

    @Test fun `folders can be chosen together, and the last one stays`() {
        assertEquals(listOf(1L, 3L), toggled(listOf(1), 3, several = true))
        assertEquals(listOf(3L), toggled(listOf(1, 3), 1, several = true))
        assertEquals(listOf(3L), toggled(listOf(3), 3, several = true))
        assertEquals(listOf(1L), toggled(emptyList(), 1, several = true))
    }

    @Test fun `a command has one folder`() {
        assertEquals(listOf(3L), toggled(listOf(1), 3, several = false))
        assertEquals(listOf(1L), chosenFolders(listOf(3, 1), all, "command").map { it.id })
    }

    @Test fun `only folders that take the type count`() {
        assertEquals(listOf(1L, 3L), chosenFolders(listOf(3, 1), all, "audio").map { it.id })
        assertEquals(listOf(3L), chosenFolders(listOf(3, 1), all, "video").map { it.id })
        assertEquals(emptyList<Destination>(), chosenFolders(listOf(1), all, "video"))
        assertEquals(emptyList<Destination>(), chosenFolders(listOf(99), all, "audio"))
    }
}
