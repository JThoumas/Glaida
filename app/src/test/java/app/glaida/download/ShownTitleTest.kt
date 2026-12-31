package app.glaida.download

import app.glaida.R
import app.glaida.data.UiText
import org.junit.Assert.assertEquals
import org.junit.Test

class ShownTitleTest {
    private fun shown(title: String, index: Int) = PlaylistEntry(index, title, 0).shownTitle

    @Test fun `only a made-up title is translated`() {
        assertEquals(UiText(R.string.untitled_item, 3), shown(PlaylistEntry.untitled(3), 3))
        assertEquals("a song can be called that", UiText.Plain("Item 3"), shown("Item 3", 4))
        assertEquals(UiText.Plain("One"), shown("One", 1))
    }
}
