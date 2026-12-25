package app.glaida.player

import android.os.Bundle
import androidx.media3.session.SessionCommand

/** What only Glaida itself may ask of [PlaybackService]. Each takes [PATHS], a list of files. */
object QueueCommands {
    const val PATHS = "paths"
    /** For [CHANGE], the folder the queue has to come from. If it doesn't any more, nothing happens. */
    const val FOLDER = "folder"
    val PLAY_NEXT = SessionCommand("app.glaida.PLAY_NEXT", Bundle.EMPTY)
    val ADD_TO_QUEUE = SessionCommand("app.glaida.ADD_TO_QUEUE", Bundle.EMPTY)
    /** Turns the queue into these files around the current song. */
    val CHANGE = SessionCommand("app.glaida.CHANGE_QUEUE", Bundle.EMPTY)
    val ALL = listOf(PLAY_NEXT, ADD_TO_QUEUE, CHANGE)
}
