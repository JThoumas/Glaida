package app.glaida.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PathsTest {
    private val root = "/storage/emulated/0"
    private val ext = Paths.EXTERNAL_STORAGE_AUTHORITY

    @Test fun `primary volume maps to internal storage`() =
        assertEquals("$root/Music/Podcasts", Paths.fromTreeDocument(ext, "primary:Music/Podcasts", root))

    @Test fun `volume root`() = assertEquals(root, Paths.fromTreeDocument(ext, "primary:", root))

    @Test fun `sd card volume`() =
        assertEquals("/storage/1234-ABCD/Songs", Paths.fromTreeDocument(ext, "1234-ABCD:Songs", root))

    @Test fun `other providers are rejected`() {
        assertNull(Paths.fromTreeDocument("com.android.providers.downloads.documents", "raw:/storage/emulated/0/Download", root))
        assertNull(Paths.fromTreeDocument("com.android.providers.downloads.documents", "msf:123", root))
        assertNull(Paths.fromTreeDocument(null, "primary:Music", root))
    }

    @Test fun `malformed document ids are rejected`() {
        assertNull(Paths.fromTreeDocument(ext, "downloads", root))
        assertNull(Paths.fromTreeDocument(ext, ":Music", root))
        assertNull(Paths.fromTreeDocument(ext, "../x:Music", root))
    }

    @Test fun `resolve relative, absolute and blank`() {
        assertEquals("$root/Music/Lo-fi", Paths.resolve("Music/Lo-fi", root))
        assertEquals("$root/Music/Lo-fi", Paths.resolve("  Music/Lo-fi/ ", root))
        assertEquals("/storage/1234-ABCD/Songs", Paths.resolve("/storage/1234-ABCD/Songs/", root))
        assertEquals(root, Paths.resolve("", root))
        assertEquals(root, Paths.resolve("/", root))
    }

    @Test fun `normalize collapses dots and maps sdcard`() {
        assertEquals("$root/Music", Paths.resolve("Music/./Podcasts/..", root))
        assertEquals("$root/Music", Paths.resolve("/sdcard/Music", root))
        assertEquals(root, Paths.resolve("/sdcard", root))
        assertEquals("$root/a/b", Paths.resolve("a//b", root))
    }
}
