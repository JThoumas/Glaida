package app.glaida.ui.folders

import android.app.Application
import app.glaida.data.FolderMove
import app.glaida.data.english
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class MoveQuestionTest {
    private fun question(files: Int, folders: Int, vararg kept: String): String {
        val moves = List(files) { FolderMove.Move("/a/f$it", "/b/f$it", false) } + List(folders) { FolderMove.Move("/a/d$it", "/b/d$it", true) }
        return moveQuestion(FolderMove.Plan("/a", "/b", moves, kept.toList())).english()
    }

    private val rest = "from /a to /b? If you don't, the folder just points at the new place and the files stay where they are."

    @Test fun `it says what is moved`() {
        assertEquals("Move 1 file $rest", question(1, 0))
        assertEquals("Move 2 folders $rest", question(0, 2))
        assertEquals("Move 3 files and 1 folder $rest", question(3, 1))
    }

    @Test fun `it says what stays`() {
        assertEquals("Move 1 file $rest\n\nX stays where it is, because it holds a saved folder.", question(1, 0, "X"))
        assertEquals("Move 1 file $rest\n\nX, Y stay where they are, because they hold a saved folder.", question(1, 0, "X", "Y"))
    }
}
