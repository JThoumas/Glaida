package app.glaida.update

import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.coroutines.cancellation.CancellationException

/** Outcome of a yt-dlp update, mapped to a plain message for the UI. */
sealed interface UpdateResult {
    data class Updated(val version: String) : UpdateResult
    data class UpToDate(val version: String) : UpdateResult
    data object NoNetwork : UpdateResult
    data object EngineNotReady : UpdateResult
    data class Failed(val detail: String) : UpdateResult

    val message: String
        get() = when (this) {
            is Updated -> "Updated to $version."
            is UpToDate -> "Already up to date ($version)."
            NoNetwork -> "No internet connection."
            EngineNotReady -> "The download engine isn't ready yet."
            is Failed -> "Update failed: $detail"
        }

    /** Whether a background check should try again later. */
    val retryable: Boolean get() = this == NoNetwork

    companion object {
        /** Maps an exception thrown during an update. Cancellation is rethrown, never mapped. */
        fun classify(t: Throwable): UpdateResult {
            if (t is CancellationException) throw t
            if (t is EngineNotReadyException) return EngineNotReady
            if (generateSequence(t) { it.cause }.take(8).any(::isOffline)) return NoNetwork
            return Failed(t.message?.takeIf { it.isNotBlank() }?.take(120) ?: t::class.java.simpleName)
        }

        /** Only failures to reach the server count as offline; other I/O errors (disk full, bad file) are real failures. */
        private fun isOffline(t: Throwable) =
            t is UnknownHostException || t is SocketTimeoutException || t is ConnectException || t is NoRouteToHostException
    }
}

/** Thrown when yt-dlp, ffmpeg or aria2c could not be unpacked. */
class EngineNotReadyException(message: String) : IllegalStateException(message)
