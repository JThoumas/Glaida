package app.glaida.ui.folders

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.TagWriter
import app.glaida.data.deleteSongs
import app.glaida.ui.common.ActionButton
import app.glaida.ui.common.DeleteFilesDialog
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.shareFiles
import app.glaida.ui.player.LocalPlayer
import kotlinx.coroutines.launch
import java.io.File

/**
 * What can be done with the selected [files], at the bottom of a folder. [playing] is the current song, which can't be queued
 * again. [onDone] ends the selection.
 */
@Composable
internal fun SelectionPanel(files: List<File>, playing: String?, onDone: () -> Unit) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val player = LocalPlayer.current
    val scope = rememberCoroutineScope()
    var transfer by remember { mutableStateOf<Transfer?>(null) }
    // As paths, which are kept when the phone is turned.
    var info by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var deleting by remember { mutableStateOf<List<File>>(emptyList()) }
    val queueable = files.filter { it.path != playing }

    // The page's own color, so it doesn't end in a line above the phone's gesture area.
    Column {
        HorizontalDivider()
        Column(Modifier.padding(horizontal = Dimens.Inner, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth()) {
                val cell = Modifier.weight(1f)
                ActionButton(stringResource(R.string.play_next), Icons.AutoMirrored.Rounded.PlaylistPlay, cell, queueable.isNotEmpty()) { player.playNext(queueable); onDone() }
                ActionButton(stringResource(R.string.add_to_queue), Icons.AutoMirrored.Rounded.PlaylistAdd, cell, queueable.isNotEmpty()) { player.addToQueue(queueable); onDone() }
                ActionButton(stringResource(R.string.move), Icons.AutoMirrored.Rounded.DriveFileMove, cell) { transfer = Transfer(files, copy = false) }
                ActionButton(stringResource(R.string.copy), Icons.Rounded.ContentCopy, cell) { transfer = Transfer(files, copy = true) }
            }
            Row(Modifier.fillMaxWidth()) {
                val cell = Modifier.weight(1f)
                ActionButton(stringResource(R.string.share), Icons.Rounded.Share, cell) { scope.launch { shareFiles(ctx, files) } }
                ActionButton(stringResource(R.string.song_info), Icons.Rounded.Info, cell, files.size == 1) { info = files.singleOrNull()?.path }
                ActionButton(stringResource(R.string.delete), Icons.Rounded.Delete, cell) { deleting = files }
                ActionButton(stringResource(R.string.edit_tags), Icons.Rounded.Edit, cell, files.any { TagWriter.canEdit(it.name) }, whyOff = stringResource(CANT_EDIT)) { editing = files.map { it.path } }
            }
        }
    }

    transfer?.let { TransferSheet(it, onDismiss = { transfer = null }, onDone = onDone) }
    info?.let { SongInfoSheet(remember(it) { File(it) }, onFolder = null) { info = null } }
    if (editing.isNotEmpty()) EditTagsPage(remember(editing) { editing.map(::File) }, onDismiss = { editing = emptyList() }, onSaved = onDone)
    if (deleting.isNotEmpty()) DeleteFilesDialog(
        deleting, onDismiss = { deleting = emptyList() },
        onDelete = { app.deleteSongs(deleting); deleting = emptyList(); onDone() },
    )
}
