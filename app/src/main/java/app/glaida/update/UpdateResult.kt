package app.glaida.update

import app.glaida.R
import app.glaida.data.UiException
import app.glaida.data.UiText
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.coroutines.cancellation.CancellationException

/** Outcome of an update, mapped to a plain message for the UI. */
sealed interface UpdateResult {
    data class Updated(val version: String) : UpdateResult
    data class UpToDate(val version: String) : UpdateResult
    data object NoNetwork : UpdateResult
    data object EngineNotReady : UpdateResult
    data class Failed(val detail: UiText) : UpdateResult

    val message: UiText
        get() = when (this) {
            is Updated -> UiText(R.string.updated_to, version)
            is UpToDate -> UiText(R.string.already_up_to_date, version)
            NoNetwork -> UiText(R.string.no_internet)
            EngineNotReady -> UiText(R.string.engine_not_ready)
            is Failed -> UiText(R.string.update_failed, detail)
        }

    /** Whether a background check should try again later. */
    val retryable: Boolean get() = this == NoNetwork

    companion object {
        /** Maps an exception thrown during an update. Cancellation is rethrown, never mapped. */
        fun classify(t: Throwable): UpdateResult {
            if (t is CancellationException) throw t
            if (t is EngineNotReadyException) return EngineNotReady
            if (generateSequence(t) { it.cause }.take(8).any(::isOffline)) return NoNetwork
            if (t is UiException) return Failed(t.text)
            return Failed(UiText.Plain(t.message?.takeIf { it.isNotBlank() }?.take(120) ?: t::class.java.simpleName))
        }

        /** Only failures to reach the server count as offline; other I/O errors (disk full, bad file) are real failures. */
        private fun isOffline(t: Throwable) =
            t is UnknownHostException || t is SocketTimeoutException || t is ConnectException || t is NoRouteToHostException
    }
}

/** Thrown when yt-dlp, ffmpeg or aria2c could not be unpacked. */
class EngineNotReadyException(text: UiText) : UiException(text)
