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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.UiText
import app.glaida.data.db.LinkedPlaylist
import app.glaida.data.string
import app.glaida.data.uiText
import app.glaida.download.DownloadOptions
import app.glaida.download.PlaylistEntry
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalApp
import app.glaida.ui.sheet.CheckRow
import app.glaida.ui.sheet.withLength
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Looks for songs of [link] that were deleted from its folder, and lets the user choose which ones to download again. */
@Composable
internal fun DownloadAgain(link: LinkedPlaylist, enabled: Boolean) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val videos = remember(link.options) { DownloadOptions.fromJson(link.options)?.isAudio == false }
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
    ) {
        Text(
            stringResource(
                if (looking) { if (videos) R.string.looking_for_deleted_videos else R.string.looking_for_deleted_songs }
                else if (videos) R.string.download_deleted_videos else R.string.download_deleted_songs,
            ),
        )
    }

    val message = problem?.string() ?: if (found?.isEmpty() != true) null
    else stringResource(if (videos) R.string.no_deleted_videos_text else R.string.no_deleted_songs_text, link.title)
    if (message != null) AlertDialog(
        onDismissRequest = { problem = null; found = null },
        title = {
            Text(
                stringResource(
                    if (problem != null) { if (videos) R.string.could_not_find_deleted_videos else R.string.could_not_find_deleted_songs }
                    else if (videos) R.string.no_deleted_videos else R.string.no_deleted_songs,
                ),
            )
        },
        text = { Text(message) },
        confirmButton = { TextButton({ problem = null; found = null }) { Text(stringResource(R.string.ok)) } },
    ) else found?.let { songs ->
        DeletedSongsDialog(
            songs, videos, onDismiss = { found = null },
            // If it can't start, the choice stays open for another try.
            onDownload = { keys ->
                if (app.downloads.restore(link, keys)) found = null
                else Toast.makeText(app, UiText(R.string.playlist_is_syncing).text(app), Toast.LENGTH_LONG).show()
            },
        )
    }
}

@Composable
private fun DeletedSongsDialog(songs: List<PlaylistEntry>, videos: Boolean, onDismiss: () -> Unit, onDownload: (Set<String>) -> Unit) {
    val all = remember(songs) { songs.mapNotNull { it.archiveKey }.toSet() }
    var chosen by remember(songs) { mutableStateOf(all) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.download_again)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                Text(pluralStringResource(if (videos) R.plurals.deleted_videos_text else R.plurals.deleted_songs_text, songs.size, songs.size))
                if (songs.size > 1) TextButton({ chosen = if (chosen == all) emptySet() else all }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (chosen == all) stringResource(R.string.select_none) else stringResource(R.string.select_all))
                }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(songs, key = { it.index }) { song ->
                        val key = song.archiveKey ?: return@items
                        CheckRow(withLength(song.shownTitle.string(), song.durationSec), null, key in chosen) { chosen = if (it) chosen + key else chosen - key }
                    }
                }
            }
        },
        confirmButton = {
            TextButton({ onDownload(chosen) }, enabled = chosen.isNotEmpty()) {
                Text(
                    if (chosen.isEmpty()) stringResource(R.string.download)
                    else pluralStringResource(if (videos) R.plurals.download_videos else R.plurals.download_songs, chosen.size, chosen.size),
                )
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
