package app.glaida.ui.player

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import app.glaida.R
import app.glaida.data.MediaFiles
import app.glaida.data.UiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Plays a file, and the rest of its folder after it, as a tap in the folder does. With `open`, the big player opens too. */
@Composable
fun rememberPlayFile(): (path: String?, open: Boolean) -> Unit {
    val ctx = LocalContext.current
    val player = LocalPlayer.current
    val opener = LocalPlayerOpener.current
    val scope = rememberCoroutineScope()
    return { path, open ->
        scope.launch {
            val file = path?.let(::File)
            val files = withContext(Dispatchers.IO) { file?.parentFile?.let(MediaFiles::list).orEmpty() }
            val at = files.indexOf(file)
            when {
                file == null || at < 0 -> Toast.makeText(ctx, UiText(R.string.file_gone).text(ctx), Toast.LENGTH_SHORT).show()
                open -> opener.open(file.path) { player.playFolder(files, at) }
                else -> player.playFolder(files, at)
            }
        }
    }
}
