package app.glaida.ui.folders

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.glaida.data.UiText
import app.glaida.data.db.LinkedPlaylist
import app.glaida.data.string
import app.glaida.data.uiText
import app.glaida.download.DownloadOptions
import app.glaida.download.PlaylistEntry
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.count
import app.glaida.ui.sheet.CheckRow
import app.glaida.ui.sheet.withLength
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Looks for songs of [link] that were deleted from its folder, and lets the user choose which ones to download again. */
@Composable
internal fun DownloadAgain(link: LinkedPlaylist, enabled: Boolean) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val noun = remember(link.options) { if (DownloadOptions.fromJson(link.options)?.isAudio == false) "video" else "song" }
    var looking by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<PlaylistEntry>?>(null) }
    var problem by remember { mutableStateOf<UiText?>(null) }

    TextButton(
        {
            looking = true
            scope.launch {
                try {
                    found = app.downloads.findDeleted(link)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    problem = e.uiText ?: UiText.Plain("")
                } finally {
                    looking = false
                }
            }
        },
        enabled = enabled && !looking, contentPadding = PaddingValues(0.dp),
    ) { Text(if (looking) "Looking for deleted ${noun}s…" else "Download deleted ${noun}s") }

    val message = problem?.string() ?: "“${link.title}” has no deleted ${noun}s to choose from. Those from a canceled or failed download come with the next sync."
        .takeIf { found?.isEmpty() == true }
    if (message != null) AlertDialog(
        onDismissRequest = { problem = null; found = null },
        title = { Text(if (problem != null) "Couldn't look for deleted ${noun}s" else "No deleted ${noun}s") },
        text = { Text(message) },
        confirmButton = { TextButton({ problem = null; found = null }) { Text("OK") } },
    ) else found?.let { songs ->
        DeletedSongsDialog(
            songs, noun, onDismiss = { found = null },
            // If it can't start, the choice stays open for another try.
            onDownload = { keys ->
                if (app.downloads.restore(link, keys)) found = null
                else Toast.makeText(app, "This playlist is syncing. Try again when it's done.", Toast.LENGTH_LONG).show()
            },
        )
    }
}

@Composable
private fun DeletedSongsDialog(songs: List<PlaylistEntry>, noun: String, onDismiss: () -> Unit, onDownload: (Set<String>) -> Unit) {
    val all = remember(songs) { songs.mapNotNull { it.archiveKey }.toSet() }
    var chosen by remember(songs) { mutableStateOf(all) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Download again?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                Text(
                    "${count(songs.size, noun)} from this playlist ${if (songs.size == 1) "isn't" else "aren't"} in the folder any more. " +
                        "Files you moved or renamed can be listed too.",
                )
                if (songs.size > 1) TextButton({ chosen = if (chosen == all) emptySet() else all }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (chosen == all) "Select none" else "Select all")
                }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(songs, key = { it.index }) { song ->
                        val key = song.archiveKey ?: return@items
                        CheckRow(withLength(song.title, song.durationSec), null, key in chosen) { chosen = if (it) chosen + key else chosen - key }
                    }
                }
            }
        },
        confirmButton = {
            TextButton({ onDownload(chosen) }, enabled = chosen.isNotEmpty()) {
                Text(if (chosen.isEmpty()) "Download" else "Download ${count(chosen.size, noun)}")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
