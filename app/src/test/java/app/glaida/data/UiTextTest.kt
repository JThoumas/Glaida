package app.glaida.data

import android.app.Application
import app.glaida.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class UiTextTest {
    @Test fun `a value can be a text itself`() {
        assertEquals("Update failed: No internet connection.", UiText(R.string.update_failed, UiText(R.string.no_internet)).english())
        assertEquals("50%", UiText(R.string.percent, 50).english())
    }

    @Test fun `a plural gets its number first`() {
        assertEquals("Copied 1 file to Music", UiText.count(R.plurals.copied_files, 1, "Music").english())
        assertEquals("Copied 3 files to Music", UiText.count(R.plurals.copied_files, 3, "Music").english())
        assertEquals("Copied 2 of 3 files to Music", UiText.count(R.plurals.copied_some_files, 3, 2, "Music").english())
    }

    @Test fun `joining leaves out what is missing`() {
        val (a, b) = listOf(UiText.Plain("a"), UiText.Plain("b"))
        assertEquals("a · b", UiText.joined(a, null, b)?.english())
        assertEquals(a, UiText.joined(null, a))
        assertNull(UiText.joined(null, null))
    }

    @Test fun `a language has its name, or its tag if it isn't known`() {
        assertEquals("German", UiText.Language("de").english())
        assertEquals("Portuguese (Brazil)", UiText.Language("pt-BR").english())
    }

    @Test @Config(qualifiers = "ar") fun `a phone in a language without a translation gets English with its numbers`() {
        assertEquals("1.5 MB", UiText(R.string.size_mb, UiText.Number(1.5, 1)).english())
        assertEquals("Song 3 of 12", UiText(R.string.progress_song, 3, 12).english())
    }
}
