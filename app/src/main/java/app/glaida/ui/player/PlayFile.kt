package app.glaida.ui.player

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import app.glaida.data.MediaFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Plays a file, and the rest of its folder after it, as a tap in the folder does. */
@Composable
fun rememberPlayFile(): (path: String?) -> Unit {
    val ctx = LocalContext.current
    val player = LocalPlayer.current
    val scope = rememberCoroutineScope()
    return { path ->
        scope.launch {
            val file = path?.let(::File)
            val files = withContext(Dispatchers.IO) { file?.parentFile?.let(MediaFiles::list).orEmpty() }
            val at = files.indexOf(file)
            if (at >= 0) player.playFolder(files, at) else Toast.makeText(ctx, "File moved or deleted", Toast.LENGTH_SHORT).show()
        }
    }
}
