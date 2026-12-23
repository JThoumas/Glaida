package app.glaida.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickLookupTest {
    private fun youtube(error: String, cookies: Boolean = false) =
        InfoFetcher.needsFullLookup("ERROR: [youtube] aaaaaaaaaaa: $error", cookies)

    @Test fun `a refused YouTube lookup is tried again in full`() {
        assertTrue(youtube("This video is not available"))
        assertTrue(youtube("The page needs to be reloaded."))
        assertTrue(youtube("Requested format is not available. Use --list-formats for a list of available formats"))
        assertTrue(youtube("Sign in to confirm your age. Use --cookies-from-browser or --cookies for the authentication."))
    }

    @Test fun `a video that's gone for good is not tried again`() {
        assertFalse(youtube("This video is unavailable")) // what YouTube says about deleted videos
        assertFalse(youtube("Video unavailable. This video is no longer available because the YouTube account associated with this video has been terminated."))
        assertFalse(youtube("Private video. Sign in if you've been granted access to this video."))
        assertFalse(youtube("This video has been removed for violating YouTube's policy on hate speech."))
    }

    @Test fun `a private video is tried again when the user is signed in`() {
        assertTrue(youtube("Private video. Sign in if you've been granted access to this video.", cookies = true))
        assertFalse(youtube("This video is unavailable", cookies = true))
    }

    @Test fun `a rate limit is tried again though it says unavailable`() {
        assertTrue(youtube("Video unavailable. This content isn't available, try again later. The current session has been rate-limited by YouTube for up to an hour."))
    }

    @Test fun `other errors are not tried again`() {
        assertFalse(InfoFetcher.needsFullLookup("ERROR: [Bandcamp:album] some-album: HTTP Error 404: Not Found", cookies = true))
        assertFalse(InfoFetcher.needsFullLookup("ERROR: [youtube:tab] PL123: The playlist does not exist.", cookies = true))
        assertFalse(InfoFetcher.needsFullLookup(null, cookies = true))
    }
}
