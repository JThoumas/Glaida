package app.glaida.player

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/** "x" files don't exist, "bad" ones are damaged and "ok" ones can be read. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BrokenSongsTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var player: ExoPlayer
    private val told = mutableListOf<String>()

    @Before fun setUp() {
        player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        player.addListener(BrokenSongs(player) { told += File(it.mediaId).name })
    }

    @After fun tearDown() = player.release()

    private fun song(name: String): MediaItem {
        val f = File(tmp.root, name)
        if (name.startsWith("bad")) f.writeText("not a song")
        if (name.startsWith("ok")) javaClass.getResourceAsStream("/tags/song.mp3")!!.use { from -> f.outputStream().use { from.copyTo(it) } }
        return MediaItem.Builder().setMediaId(f.path).setUri(Uri.fromFile(f)).build()
    }

    private fun queue(at: Int, vararg names: String) = player.setMediaItems(names.map(::song), at, 0L)
    private fun current() = File(player.currentMediaItem!!.mediaId).name

    /** Lets the player work until [done]. */
    private fun until(what: String, done: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!done()) {
            check(System.currentTimeMillis() < end) { "Never: $what. At ${current()}, state ${player.playbackState}, told $told" }
            // Also moves the clock, which the player's own thread waits for.
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            Thread.sleep(5)
        }
    }

    private fun untilReady() = until("ready") { player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_ENDED }
    private fun untilStopped() = until("stopped") { player.playerError != null && player.playbackState == Player.STATE_IDLE }

    @Test fun `a missing and a damaged song are passed over`() {
        queue(0, "x1.mp3", "bad.mp3", "ok.mp3")
        player.prepare()
        untilReady()
        assertEquals("ok.mp3", current())
        assertEquals(listOf("x1.mp3", "bad.mp3"), told)
        assertNull(player.playerError)
    }

    @Test fun `with nothing else to play it stops, also when repeating`() {
        player.repeatMode = Player.REPEAT_MODE_ALL
        queue(1, "x1.mp3", "x2.mp3", "x3.mp3")
        player.prepare()
        untilStopped()
        assertEquals(listOf("x2.mp3", "x3.mp3", "x1.mp3"), told)
        told.clear()
        player.prepare()
        until("told again") { told.size == 3 }
    }

    @Test fun `going back passes it over backwards`() {
        queue(2, "ok1.mp3", "x.mp3", "ok2.mp3")
        player.prepare()
        untilReady()
        player.seekToPreviousMediaItem()
        until("the first song") { current() == "ok1.mp3" }
        assertEquals(listOf("x.mp3"), told)
    }

    @Test fun `playing one song stops at it`() {
        player.pauseAtEndOfMediaItems = true
        queue(0, "x.mp3", "ok.mp3")
        player.prepare()
        untilStopped()
        assertEquals("x.mp3", current())
        assertEquals(listOf("x.mp3"), told)
        assertNotNull(player.playerError)
    }

    @Test fun `repeating one song stops at it`() {
        player.repeatMode = Player.REPEAT_MODE_ONE
        queue(0, "x.mp3", "ok.mp3")
        player.prepare()
        untilStopped()
        assertEquals("x.mp3", current())
    }
}
