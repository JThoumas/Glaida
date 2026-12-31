package app.glaida.ui.folders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.MediaFiles
import app.glaida.data.Storage
import app.glaida.data.db.Destination
import app.glaida.data.string
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.SelectionMark
import app.glaida.ui.player.Artwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** What a folder has on the phone. The card shows the art of its [first] file (D5). */
private data class Contents(val exists: Boolean, val first: File?)

/**
 * A saved folder on the Folders tab, as a row or, with [grid], as a tile. [version] goes up when the files may have
 * changed. With a [handle] it can be dragged by that.
 */
@Composable
fun FolderCard(d: Destination, grid: Boolean, selected: Boolean, lifted: Boolean, version: Any, modifier: Modifier = Modifier, handle: Modifier? = null) {
    val contents by produceState(Contents(true, null), d.path, version) {
        value = withContext(Dispatchers.IO) { File(d.path).let { Contents(it.isDirectory, MediaFiles.list(it).firstOrNull()) } }
    }
    val icon = when (d.kind) { "audio" -> Icons.Rounded.Headphones; "video" -> Icons.Rounded.Movie; else -> Icons.Rounded.Folder }
    val color = when {
        selected -> MaterialTheme.colorScheme.secondaryContainer
        lifted -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val text = @Composable { m: Modifier ->
        Column(m) {
            val lines = if (grid) 1 else Int.MAX_VALUE
            Text(d.name, style = MaterialTheme.typography.titleMedium, maxLines = lines, overflow = TextOverflow.Ellipsis)
            Text(
                Storage.display(d.path).string() + if (!contents.exists) " · " + stringResource(R.string.will_be_created) else "",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = lines, overflow = TextOverflow.Ellipsis,
            )
        }
    }
    // A button, because it keeps the press to itself. TalkBack has the card's "Move up" and "Move down" instead.
    val grip = @Composable {
        if (handle != null) IconButton({}, handle.clearAndSetSemantics {}) {
            Icon(Icons.Rounded.DragHandle, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Card(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = color)) {
        if (grid) Column(Modifier.padding(Dimens.Gap), verticalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
            BoxWithConstraints {
                val size = maxWidth
                SelectionMark(selected, corner = 16.dp) { Artwork(contents.first?.path, size, fallback = icon, corner = 16.dp) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) { text(Modifier.weight(1f).padding(start = 4.dp)); grip() }
        } else Row(
            Modifier.padding(start = Dimens.RowInset, end = if (handle != null) Dimens.Inner else Dimens.RowInset).padding(vertical = Dimens.Gutter),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap),
        ) {
            SelectionMark(selected) { Artwork(contents.first?.path, 48.dp, fallback = icon) }
            text(Modifier.weight(1f)); grip()
        }
    }
}
