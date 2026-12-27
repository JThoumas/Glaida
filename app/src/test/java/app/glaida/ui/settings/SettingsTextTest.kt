package app.glaida.ui.settings

import app.glaida.data.P
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SettingsTextTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun `the default subtitle languages are shown in words`() {
        assertEquals("English and original", subtitleLanguages(P.subLangs.default))
    }

    @Test fun `without subtitle languages the English ones are downloaded`() {
        assertEquals("English", subtitleLanguages(" "))
    }

    @Test fun `other subtitle languages are shown as typed`() {
        assertEquals("de,fr", subtitleLanguages("de,fr"))
    }

    @Test fun `remembered downloads are counted by line`() {
        val archive = tmp.newFile().apply { writeText("youtube abc\n\nsoundcloud 123\n") }
        assertEquals(2, rememberedDownloads(archive))
    }

    @Test fun `without an archive nothing is remembered`() {
        assertEquals(0, rememberedDownloads(File(tmp.root, "missing.txt")))
    }
}
