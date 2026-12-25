package app.glaida.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Calls [onPlayed] once a song has played for a few seconds in one go, so skipping through songs doesn't count. */
class PlayCounter(private val scope: CoroutineScope, private val onPlayed: suspend (path: String) -> Unit) {
    private var waiting: Job? = null

    /** To be called whenever another song starts, and when playing starts or stops. */
    fun update(path: String?, playing: Boolean) {
        waiting?.cancel()
        waiting = if (path != null && playing) scope.launch { delay(AFTER_MS); onPlayed(path) } else null
    }

    companion object { const val AFTER_MS = 5000L }
}
