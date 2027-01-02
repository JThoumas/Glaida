package app.glaida.player

import androidx.media3.common.Player
import app.glaida.data.P
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayModeTest {
    @Test fun `the button goes through all six modes and back to the first`() {
        val seen = generateSequence(PlayMode.SONG_ONCE) { it.next() }.take(7).toList()
        assertEquals(PlayMode.entries + PlayMode.SONG_ONCE, seen)
    }

    @Test fun `only play song, then stop pauses after each song`() {
        assertEquals(listOf(PlayMode.SONG_ONCE), PlayMode.entries.filter { it.stopAfterSong })
    }

    @Test fun `what each mode asks of the player`() {
        assertEquals(
            mapOf(
                "song_once" to (false to Player.REPEAT_MODE_OFF),
                "folder_once" to (false to Player.REPEAT_MODE_OFF),
                "all_once" to (true to Player.REPEAT_MODE_OFF),
                "song_repeat" to (false to Player.REPEAT_MODE_ONE),
                "folder_repeat" to (false to Player.REPEAT_MODE_ALL),
                "all_repeat" to (true to Player.REPEAT_MODE_ALL),
            ),
            PlayMode.entries.associate { it.id to (it.allFolders to it.repeatMode) },
        )
    }

    @Test fun `the saved id is read back, and the default plays the folder once as before`() {
        PlayMode.entries.forEach { assertEquals(it, PlayMode.of(it.id)) }
        assertEquals(PlayMode.FOLDER_ONCE, PlayMode.of("from a newer version"))
        assertEquals(PlayMode.DEFAULT, PlayMode.of(P.playMode.default))
    }

    @Test fun `mixing folders turns a mode into the one for all folders, which repeats if it did before`() {
        assertEquals(
            listOf(PlayMode.ALL_ONCE, PlayMode.ALL_ONCE, PlayMode.ALL_ONCE, PlayMode.ALL_REPEAT, PlayMode.ALL_REPEAT, PlayMode.ALL_REPEAT),
            PlayMode.entries.map { it.withAllFolders() },
        )
    }

    @Test fun `with one folder in the queue, shuffle mixes its songs, whatever was picked`() {
        PlayMode.entries.forEach { mode ->
            ShuffleMode.entries.filter { it != ShuffleMode.OFF }.forEach { picked ->
                assertEquals(if (mode.allFolders) picked else ShuffleMode.SONGS, ShuffleMode.now(true, picked, mode))
                assertEquals(ShuffleMode.OFF, ShuffleMode.now(false, picked, mode))
            }
        }
    }

    @Test fun `the picked shuffle is read back`() {
        (ShuffleMode.entries - ShuffleMode.OFF).forEach { assertEquals(it, ShuffleMode.of(it.id)) }
        assertEquals(ShuffleMode.ALL, ShuffleMode.of(P.shufflePicked.default))
        assertEquals(ShuffleMode.ALL, ShuffleMode.of("off"))
    }

    @Test fun `the modern player is the default style`() = assertEquals("modern", P.playerStyle.default)
}
