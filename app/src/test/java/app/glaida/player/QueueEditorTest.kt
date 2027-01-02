package app.glaida.player

import android.app.Application
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class QueueEditorTest {
    private lateinit var player: ExoPlayer
    private lateinit var editor: QueueEditor

    @Before fun setUp() { player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build(); editor = QueueEditor(player) }
    @After fun tearDown() = player.release()

    private fun songs(vararg names: String) = names.map { MediaItem.Builder().setMediaId("/m/$it").setUri(Uri.fromFile(File("/m/$it"))).build() }
    private fun name(i: Int) = player.getMediaItemAt(i).mediaId.removePrefix("/m/")
    private fun queue() = (0 until player.mediaItemCount).map(::name)
    private fun current() = name(player.currentMediaItemIndex)

    /** What plays from the current song on. */
    private fun ahead(): List<String> {
        val t = player.currentTimeline
        return generateSequence(player.currentMediaItemIndex) { i ->
            t.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled).takeIf { it != C.INDEX_UNSET }
        }.map(::name).toList()
    }

    private fun play(at: Int, vararg names: String) = player.setMediaItems(songs(*names), at, 0L)

    @Test fun `play next goes right behind the current song, in the chosen order`() {
        play(1, "a", "b", "c")
        editor.add(songs("x", "y"), next = true)
        assertEquals(listOf("a", "b", "x", "y", "c"), queue())
        editor.add(songs("z"), next = true)
        assertEquals(listOf("b", "z", "x", "y", "c"), ahead())
    }

    @Test fun `a song that's queued already moves`() {
        play(1, "a", "b", "c", "d")
        editor.add(songs("a", "d"), next = true)
        assertEquals(listOf("b", "a", "d", "c"), queue())
        editor.add(songs("a"), next = false)
        assertEquals(listOf("b", "d", "c", "a"), queue())
        assertEquals("b", current())
    }

    @Test fun `the current song stays where it is`() {
        play(0, "a", "b")
        editor.add(songs("a"), next = true)
        editor.add(songs("a", "x"), next = false)
        assertEquals(listOf("a", "b", "x"), queue())
    }

    @Test fun `with nothing queued, they start playing`() {
        player.shuffleModeEnabled = true
        editor.add(songs("x", "y", "z"), next = false)
        assertEquals(listOf("x", "y", "z"), ahead())
        assertTrue(player.playWhenReady)
    }

    @Test fun `with shuffle, next is really next and last is really last`() {
        player.shuffleModeEnabled = true
        // A random order could be right by luck.
        repeat(20) {
            play(3, "a", "b", "c", "d", "e", "f", "g")
            editor.add(songs("x", "y"), next = true)
            assertEquals(listOf("d", "x", "y"), ahead().take(3))
            editor.add(songs("z"), next = false)
            assertEquals("z", ahead().last())
            assertEquals(listOf("d", "x", "y"), ahead().take(3))
        }
    }

    @Test fun `play next holds when shuffle is turned on later`() = repeat(20) {
        player.shuffleModeEnabled = false
        play(0, "a", "b", "c", "d", "e")
        editor.add(songs("x"), next = true)
        player.shuffleModeEnabled = true
        assertEquals("x", ahead()[1])
    }

    @Test fun `a new mode keeps songs added by hand`() {
        play(1, "b1", "b2", "b3")
        editor.add(songs("x"), next = true)
        editor.add(songs("y"), next = false)
        editor.change(songs("a1", "b1", "b2", "b3", "c1"), "/m")
        assertEquals(listOf("a1", "b1", "b2", "x", "b3", "y", "c1"), queue())
        assertEquals("b2", current())
        editor.change(songs("b1", "b2", "b3"), "/m")
        assertEquals(listOf("b1", "b2", "x", "b3", "y"), queue())
        assertTrue(QueueEditor.isAdded(player.getMediaItemAt(2)))
        assertFalse(QueueEditor.isAdded(player.getMediaItemAt(3)))
    }

    @Test fun `a song dragged in the folder moves around the current one, and songs added by hand stay next`() {
        play(1, "b1", "b2", "b3", "b4")
        editor.add(songs("x"), next = true)
        editor.change(songs("b4", "b2", "b1", "b3"), "/m")
        assertEquals(listOf("b4", "b2", "x", "b1", "b3"), queue())
        assertEquals("b2", current())
    }

    @Test fun `a new mode keeps the next song next with shuffle`() {
        player.shuffleModeEnabled = true
        repeat(20) {
            play(1, "b1", "b2", "b3")
            editor.add(songs("x"), next = true)
            editor.change(songs("a1", "a2", "a3", "b1", "b2", "b3", "c1", "c2"), "/m")
            assertEquals("x", ahead()[1])
        }
    }

    @Test fun `a new order of the folder doesn't repeat songs with shuffle`() {
        player.shuffleModeEnabled = true
        repeat(20) {
            play(2, "a", "b", "c", "d", "e", "f")
            val before = ahead()
            editor.change(songs("f", "d", "c", "a", "e", "b"), "/m")
            assertEquals(listOf("f", "d", "c", "a", "e", "b"), queue())
            assertEquals(before, ahead())
        }
    }

    @Test fun `moved files keep their place and the position`() {
        player.shuffleModeEnabled = true
        player.setMediaItems(songs("a", "b", "c", "d"), 1, 5000L)
        val before = ahead()
        editor.moved(mapOf("/m/b" to "/m/new/b", "/m/d" to "/m/new/d", "/m/zzz" to "/m/new/zzz"))
        assertEquals(listOf("a", "new/b", "c", "new/d"), queue())
        assertEquals("new/b", current())
        assertEquals(5000L, player.currentPosition)
        assertEquals(before.map { if (it == "b" || it == "d") "new/$it" else it }, ahead())
        assertEquals("/m/new/b", player.currentMediaItem?.localConfiguration?.uri?.path)
    }

    @Test fun `songs with new tags are read again, where they are`() {
        player.shuffleModeEnabled = true
        player.setMediaItems(songs("a", "b", "c"), 1, 5000L)
        val before = ahead()
        fun ids() = (0 until 3).map { player.currentTimeline.getUidOfPeriod(it) }
        repeat(2) {
            val old = ids()
            editor.changed(setOf("/m/b", "/m/c", "/m/zzz"))
            // Another id means that the player opens the file from the start instead of going on with the old one.
            assertEquals(listOf(true, false, false), ids().zip(old) { x, y -> x == y })
        }
        assertEquals(listOf("a", "b", "c"), queue())
        assertEquals("b", current())
        assertEquals(5000L, player.currentPosition)
        assertEquals(before, ahead())
        assertEquals("/m/b", player.currentMediaItem?.localConfiguration?.uri?.path)
    }

    @Test fun `a change for a folder that isn't playing any more does nothing`() {
        play(0, "a", "b")
        assertFalse(editor.change(songs("x", "y"), "/other"))
        assertEquals(listOf("a", "b"), queue())
        player.clearMediaItems()
        assertFalse(editor.change(songs("x", "y"), "/m"))
        // Only songs that were added by hand: they don't belong to a folder.
        editor.add(songs("x"), next = true)
        assertFalse(editor.change(songs("a", "b"), "/m"))
        assertEquals(listOf("x"), queue())
    }

    @Test fun `the place in the queue is the one in the order that plays`() {
        play(2, "a", "b", "c", "d")
        assertEquals(3, placeInQueue(player))
        player.shuffleModeEnabled = true
        assertEquals(4 - ahead().size + 1, placeInQueue(player))
        player.repeatMode = Player.REPEAT_MODE_ALL
        assertEquals("not around and around", 4 - ahead().size + 1, placeInQueue(player))
    }

    private fun folderSongs(vararg names: String) = names.map { MediaItem.Builder().setMediaId("/m/$it").setUri(Uri.fromFile(File("/m/$it"))).build() }
    private val three = arrayOf("a/1", "a/2", "a/3", "b/1", "b/2", "b/3", "c/1", "c/2", "c/3")
    private fun order(): List<String> {
        val t = player.currentTimeline
        return generateSequence(t.getFirstWindowIndex(player.shuffleModeEnabled)) { i ->
            t.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled).takeIf { it != C.INDEX_UNSET }
        }.map(::name).toList()
    }
    private fun List<String>.folders() = map { it.substringBefore('/') }.fold(listOf<String>()) { all, f -> if (all.lastOrNull() == f) all else all + f }

    /** Shuffles the three folders with their second one's second song playing, many times, because one order could be right by luck. */
    private fun orders(mode: ShuffleMode) = List(40) {
        editor.shuffle(ShuffleMode.OFF)
        player.setMediaItems(folderSongs(*three), 4, 0L)
        editor.shuffle(mode)
        assertEquals("b/2", current())
        order().also { assertEquals(three.toSet(), it.toSet()); assertEquals(three.size, it.size) }
    }

    @Test fun `shuffle all mixes everything and starts at the current song`() {
        val all = orders(ShuffleMode.ALL)
        assertTrue(all.all { it.first() == "b/2" })
        assertTrue(all.any { it.folders().size > 3 })
    }

    @Test fun `shuffle songs keeps the folders in order`() {
        val all = orders(ShuffleMode.SONGS)
        assertTrue(all.all { it.folders() == listOf("a", "b", "c") && it[3] == "b/2" })
        assertTrue(all.map { it.takeLast(3) }.toSet().size > 1)
    }

    @Test fun `shuffle folders keeps their songs in order and starts with the current folder`() {
        val all = orders(ShuffleMode.FOLDERS)
        assertTrue(all.all { it.take(3) == listOf("b/1", "b/2", "b/3") && it.folders().size == 3 && it.groupBy { s -> s[0] }.values.all { f -> f == f.sorted() } })
        assertEquals(setOf(listOf("b", "a", "c"), listOf("b", "c", "a")), all.map { it.folders() }.toSet())
    }

    @Test fun `shuffle songs and folders mixes both, one folder after another`() {
        val all = orders(ShuffleMode.SONGS_AND_FOLDERS)
        assertTrue(all.all { it.first() == "b/2" && it.folders().size == 3 })
        assertTrue(all.map { it.folders() }.toSet().size == 2 && all.map { it.take(3) }.toSet().size == 2)
    }

    @Test fun `songs added by hand keep their place in every kind of shuffle`() = (ShuffleMode.entries - ShuffleMode.OFF).forEach { mode ->
        repeat(20) {
            editor.shuffle(ShuffleMode.OFF)
            player.setMediaItems(folderSongs(*three), 4, 0L)
            editor.add(folderSongs("x/1"), next = true)
            editor.add(folderSongs("y/1"), next = false)
            editor.shuffle(mode)
            assertEquals("x/1", ahead()[1])
            assertEquals("y/1", ahead().last())
            assertEquals(three.toSet() + "x/1" + "y/1", order().toSet())
        }
    }

    @Test fun `with a song playing that was added by hand, the folder it came after goes on`() = repeat(20) {
        editor.shuffle(ShuffleMode.OFF)
        player.setMediaItems(folderSongs(*three), 4, 0L)
        editor.add(folderSongs("x/1"), next = true)
        player.seekToNextMediaItem()
        editor.shuffle(ShuffleMode.FOLDERS)
        assertEquals("x/1", current())
        assertEquals("b/3", ahead()[1])
        assertEquals(10, order().size)
    }

    @Test fun `the folders that a new mode adds are mixed in the same way, and nothing heard comes again`() = repeat(20) {
        editor.shuffle(ShuffleMode.OFF)
        player.setMediaItems(folderSongs("b/1", "b/2", "b/3"), 0, 0L)
        editor.shuffle(ShuffleMode.SONGS)
        player.seekToNextMediaItem()
        val heard = order().take(2)
        editor.shuffle(ShuffleMode.SONGS_AND_FOLDERS)
        editor.change(folderSongs(*three), "/m/b")
        assertEquals("b", order().folders().first())
        assertEquals(3, order().folders().size)
        editor.shuffle(ShuffleMode.SONGS)
        assertEquals(listOf("a", "b", "c"), order().folders())
        assertEquals(heard.last(), current())
    }

    @Test fun `a folder that is played with shuffle on starts its turn with the tapped song`() = repeat(20) {
        editor.shuffle(ShuffleMode.ALL)
        editor.expect(three.map { "/m/$it" })
        player.setMediaItems(folderSongs(*three), 4, 0L)
        assertEquals(listOf("b/2"), order().take(1))
        assertEquals(9, ahead().size)
    }

    @Test fun `going from all folders back to one doesn't repeat what was heard`() = repeat(20) {
        editor.shuffle(ShuffleMode.OFF)
        player.setMediaItems(folderSongs("a/1", "a/2", "a/3", "a/4", "a/5"), 0, 0L)
        editor.shuffle(ShuffleMode.ALL)
        player.seekToNextMediaItem()
        player.seekToNextMediaItem()
        val heard = order().take(3)
        editor.shuffle(ShuffleMode.SONGS)
        assertEquals(heard, order().take(3))
    }

    @Test fun `picking shuffle all in the last folder still plays the songs of the others`() =
        listOf(ShuffleMode.SONGS, ShuffleMode.FOLDERS, ShuffleMode.SONGS_AND_FOLDERS).forEach { before ->
            editor.shuffle(ShuffleMode.OFF)
            player.setMediaItems(folderSongs(*three), 8, 0L)
            editor.shuffle(before)
            while (player.hasNextMediaItem()) player.seekToNextMediaItem()
            editor.shuffle(ShuffleMode.ALL)
            assertEquals("after $before", three.toSet(), ahead().toSet())
        }

    @Test fun `going from shuffled folders to shuffled songs plays the folder's songs before the current one too`() {
        player.setMediaItems(folderSongs(*three), 4, 0L)
        editor.shuffle(ShuffleMode.FOLDERS)
        editor.shuffle(ShuffleMode.SONGS)
        assertEquals(setOf("b/1", "b/2", "b/3"), ahead().take(3).toSet())
    }
}
