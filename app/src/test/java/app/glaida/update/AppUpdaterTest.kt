package app.glaida.update

import android.app.Application
import app.glaida.data.P
import app.glaida.data.SettingsRepository
import app.glaida.data.UiText
import app.glaida.data.english
import app.glaida.data.uiText
import app.glaida.update.AppUpdater.Companion.downloadsByItself
import app.glaida.update.AppUpdater.Companion.isPendingApk
import app.glaida.update.AppUpdater.Companion.isRecent
import app.glaida.update.AppUpdater.Companion.matches
import app.glaida.update.AppUpdater.Companion.parseRelease
import app.glaida.update.AppUpdater.Companion.pickApk
import app.glaida.update.AppUpdater.Companion.saveVerified
import app.glaida.update.AppUpdater.Companion.versionCode
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AppUpdaterTest {
    @get:Rule val tmp = TemporaryFolder()

    /** GitHub's real answer for v1.0.1. */
    private val real = parseRelease(javaClass.getResource("/release-v1.0.1.json")!!.readText())

    private val hello = "hello".toByteArray()
    private val helloApk = Release.Asset(
        "Glaida-9.9.9-universal.apk", 5, "sha256:2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824", "https://example.com/a.apk",
    )

    @Test fun `tag becomes the same version code as in the build file`() {
        assertEquals(10203, versionCode("v1.2.3"))
        assertEquals(10203, versionCode("1.2.3"))
        assertEquals(11200, versionCode("v1.12.0"))
    }

    @Test fun `other tags have no version code`() {
        listOf("", "v1.2", "v1.2.3-beta.1", "v1.100.0", "latest", "v1.2.3.4", "v99999999999.0.0").forEach { assertNull(it, versionCode(it)) }
    }

    @Test fun `versions compare by number, not by text`() {
        assertTrue(versionCode("v1.10.0")!! > versionCode("v1.9.9")!!)
        assertTrue(versionCode("v2.0.0")!! > versionCode("v1.99.99")!!)
    }

    @Test fun `reads a real GitHub answer`() {
        assertEquals("v1.0.1", real.tag)
        assertEquals("1.0.1", real.version)
        assertEquals(3, real.assets.size)
        assertEquals(52233943L, real.assets[0].size)
        assertEquals("sha256:a15594c5e1b0be29dce4b3407e6fc7e77aa60a5522a67a5eb219da83632d95e5", real.assets[0].digest)
    }

    @Test fun `picks the arm64 APK only if the phone can run it`() {
        assertEquals("Glaida-1.0.1-arm64-v8a.apk", pickApk(real.assets, listOf("arm64-v8a", "armeabi-v7a"))?.name)
        assertEquals("Glaida-1.0.1-universal.apk", pickApk(real.assets, listOf("x86_64"))?.name)
    }

    @Test fun `falls back to the universal APK, or to nothing`() {
        val noArm = real.assets.filterNot { "arm64" in it.name }
        assertEquals("Glaida-1.0.1-universal.apk", pickApk(noArm, listOf("arm64-v8a"))?.name)
        assertNull(pickApk(real.assets.filter { it.name == "SHA256SUMS" }, listOf("arm64-v8a")))
    }

    @Test fun `saves a download that matches`() {
        val f = File(tmp.root, "a.part")
        val seen = mutableListOf<Int>()
        saveVerified(hello.inputStream(), f, helloApk) { seen += it }
        assertArrayEquals(hello, f.readBytes())
        assertEquals(listOf(100), seen)
        assertTrue(matches(f, helloApk))
    }

    @Test fun `a wrong checksum deletes the file`() = refused("doesn't match", "jello".toByteArray(), helloApk)

    @Test fun `a missing or unknown checksum is refused`() {
        refused("no checksum", hello, helloApk.copy(digest = null))
        refused("no checksum", hello, helloApk.copy(digest = "md5:5d41402abc4b2a76b9719d911017c592"))
    }

    @Test fun `a wrong size is refused`() {
        refused("incomplete", "hell".toByteArray(), helloApk)
        refused("larger", "hello world".toByteArray(), helloApk)
    }

    private fun refused(reason: String, bytes: ByteArray, apk: Release.Asset) {
        val f = File(tmp.root, "b.part")
        val text = assertThrows(IOException::class.java) { saveVerified(bytes.inputStream(), f, apk) }.uiText!!.english()
        assertTrue(text, reason in text)
        assertFalse(f.exists())
    }

    @Test fun `an earlier download is only reused if it still matches`() {
        val f = tmp.newFile().apply { writeBytes(hello) }
        assertTrue(matches(f, helloApk))
        assertFalse(matches(f, helloApk.copy(digest = null)))
        assertFalse(matches(f.apply { writeText("jello") }, helloApk))
        assertFalse(matches(File(tmp.root, "missing"), helloApk))
    }

    @Test fun `what each mode downloads by itself`() {
        assertTrue(downloadsByItself("auto", onMobileData = false))
        assertTrue(downloadsByItself("auto", onMobileData = true))
        assertTrue(downloadsByItself("wifi", onMobileData = false))
        assertFalse(downloadsByItself("wifi", onMobileData = true))
        for (mode in listOf("check", "off")) for (mobile in listOf(true, false)) assertFalse(downloadsByItself(mode, mobile))
    }

    @Test fun `checks again after an hour, or if the clock went back`() {
        val now = 1_800_000_000_000
        assertTrue(isRecent(now - 59 * 60_000, now))
        assertFalse(isRecent(now - 60 * 60_000, now))
        assertFalse(isRecent(now + 1, now))
        assertFalse(isRecent(0, now))
    }

    @Test fun `only a finished download of a newer version is kept`() {
        assertTrue(isPendingApk("glaida-10200.apk", installed = 10100))
        assertFalse(isPendingApk("glaida-10200.apk", installed = 10200))
        assertFalse(isPendingApk("glaida-10200.apk.part", installed = 10100))
        assertFalse(isPendingApk("other.txt", installed = 10100))
    }

    @Test fun `a downloaded update that is cleared is offered again`() = runBlocking {
        val ctx = RuntimeEnvironment.getApplication()
        val settings = SettingsRepository(ctx)
        val release = Release("v9.9.9", listOf(helloApk))
        // As if GitHub was asked a moment ago, so this needs no network.
        settings.set(P.appUpdateFound, Json.encodeToString(Release.serializer(), release))
        settings.set(P.appUpdateLastCheck, System.currentTimeMillis())
        val file = File(AppUpdater.dir(ctx), "glaida-90909.apk").apply { parentFile!!.mkdirs(); writeBytes(hello) }
        val updater = AppUpdater(ctx, settings, this)
        updater.check(manual = false)
        assertEquals(AppUpdate.Ready(release, file), updater.state.value)

        assertTrue(updater.clear())
        assertFalse(file.exists())
        assertEquals(AppUpdate.Available(release), updater.state.value)
    }

    @Test fun `clearing keeps the reason why a download failed`() {
        val failed = AppUpdate.Available(real, UiText.Plain("No connection"))
        assertEquals(failed, AppUpdater.withoutFile(failed))
    }
}
