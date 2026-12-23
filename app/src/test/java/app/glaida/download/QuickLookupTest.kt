package app.glaida.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickLookupTest {
    @Test fun `a refused YouTube lookup is tried again in full`() {
        assertTrue(InfoFetcher.needsFullLookup("ERROR: [youtube] aaaaaaaaaaa: This video is unavailable"))
    }

    @Test fun `other errors are not tried again`() {
        assertFalse(InfoFetcher.needsFullLookup("ERROR: [Bandcamp:album] some-album: HTTP Error 404: Not Found"))
        assertFalse(InfoFetcher.needsFullLookup("ERROR: [youtube:tab] PL123: The playlist does not exist."))
        assertFalse(InfoFetcher.needsFullLookup(null))
    }
}
