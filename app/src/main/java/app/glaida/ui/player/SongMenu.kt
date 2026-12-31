package app.glaida.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.Lyrics
import app.glaida.data.MediaFiles
import app.glaida.data.P
import app.glaida.data.TagWriter
import app.glaida.data.deleteSongs
import app.glaida.ui.common.ActionButton
import app.glaida.ui.common.DeleteFilesDialog
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.common.enabledIf
import app.glaida.ui.common.formatDuration
import app.glaida.ui.common.shareFiles
import app.glaida.ui.folders.CANT_EDIT
import app.glaida.ui.folders.EditTagsPage
import app.glaida.ui.folders.SongInfoSheet
import app.glaida.ui.folders.Transfer
import app.glaida.ui.folders.TransferSheet
import kotlinx.coroutines.launch
import java.io.File

private enum class Step { Menu, Move, Copy, Info, Edit, Lyrics, Delete }

/** What the three dots in the player offer for the song at [path], which stays the same if the next song starts meanwhile. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SongMenu(path: String, onFolder: (Long) -> Unit, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val player = LocalPlayer.current
    val scope = rememberCoroutineScope()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val file = remember(path) { File(path) }
    val folders by app.db.destinations().observeAll().collectAsState(emptyList())
    val folder = folders.firstOrNull { it.path == file.parent }
    var step by rememberSaveable { mutableStateOf(Step.Menu) }

    /** Lets the menu slide away before [then]. */
    fun leave(then: () -> Unit) { scope.launch { sheet.hide() }.invokeOnCompletion { if (it == null) then() } }

    when (step) {
        Step.Menu -> ModalBottomSheet(onDismiss, sheetState = sheet) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = Dimens.Inner)) {
                Header(path)
                Row(Modifier.fillMaxWidth().padding(horizontal = Dimens.Inner, vertical = Dimens.Inner)) {
                    val cell = Modifier.weight(1f)
                    ActionButton(stringResource(R.string.move_to_folder), Icons.AutoMirrored.Rounded.DriveFileMove, cell) { leave { step = Step.Move } }
                    ActionButton(stringResource(R.string.copy_to_folder), Icons.Rounded.ContentCopy, cell) { leave { step = Step.Copy } }
                    ActionButton(stringResource(R.string.share), Icons.Rounded.Share, cell) { leave { scope.launch { shareFiles(ctx, listOf(file)); onDismiss() } } }
                }
                HorizontalDivider()
                if (folder != null) MenuRow(stringResource(R.string.go_to_folder), Icons.Rounded.FolderOpen) { leave { onDismiss(); onFolder(folder.id) } }
                MenuRow(stringResource(R.string.song_info), Icons.Rounded.Info) { leave { step = Step.Info } }
                val canEdit = remember(file) { TagWriter.canEdit(file.name) }
                MenuRow(stringResource(R.string.edit_tags), Icons.Rounded.Edit, whyOff = if (canEdit) null else stringResource(CANT_EDIT)) { leave { step = Step.Edit } }
                if (LocalSettingsState.current[P.playerLyrics]) {
                    val has by produceState(true, file) { value = Lyrics.source(file) != null }
                    MenuRow(if (has) stringResource(R.string.edit_lyrics) else stringResource(R.string.add_lyrics), Icons.Rounded.Lyrics) { leave { step = Step.Lyrics } }
                }
                MenuRow(stringResource(R.string.delete), Icons.Rounded.Delete) { leave { step = Step.Delete } }
                MenuRow(stringResource(R.string.close_player), Icons.Rounded.Close) { leave { onDismiss(); player.close() } }
            }
        }
        Step.Move, Step.Copy -> TransferSheet(remember { Transfer(listOf(file), copy = step == Step.Copy) }, onDismiss)
        Step.Info -> SongInfoSheet(file, folder?.let { { onDismiss(); onFolder(it.id) } }, onDismiss)
        Step.Edit -> EditTagsPage(remember(file) { listOf(file) }, onDismiss)
        Step.Lyrics -> EditLyricsSheet(path, find = false, onDismiss)
        Step.Delete -> DeleteFilesDialog(listOf(file), onDismiss = onDismiss) { app.deleteSongs(listOf(file)); onDismiss() }
    }
}

/** The song at [path], at the top of a sheet that's about it. */
@Composable
internal fun Header(path: String) {
    val info = rememberInfo(path)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Dimens.RowInset).padding(bottom = Dimens.Inner),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap),
    ) {
        Artwork(path, 56.dp)
        Column(Modifier.weight(1f)) {
            Text(
                info?.title ?: MediaFiles.baseName(File(path).name),
                style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val about = listOfNotNull(info?.artist, info?.durationMs?.takeIf { it > 0 }?.let { formatDuration(it / 1000) })
            if (about.isNotEmpty()) Text(
                about.joinToString("  ·  "), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MenuRow(text: String, icon: ImageVector, whyOff: String? = null, onClick: () -> Unit) {
    val on = whyOff == null
    Row(
        Modifier.fillMaxWidth().clickable(on, role = Role.Button, onClick = onClick).padding(horizontal = Dimens.RowInset, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.RowInset),
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.enabledIf(on))
        Column {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = LocalContentColor.current.enabledIf(on))
            if (whyOff != null) Text(whyOff, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
