package app.glaida.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.ui.player.Artwork

/**
 * A song or video in a list: its cover, [title] and one [line] about it. [coverUrl] is for a file without a cover of its
 * own, and [problem] goes below in red.
 */
@Composable
fun <K : Any> MediaRow(
    path: String?, title: String, line: String?, video: Boolean, playing: Boolean, selection: Selection<K>, key: K, onClick: () -> Unit,
    coverUrl: String? = null, problem: String? = null, trailing: @Composable (() -> Unit)? = null,
) {
    val selected = key in selection
    val accent = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    ListItem(
        modifier = Modifier.fillMaxWidth().selectable(selection, key, onClick),
        colors = ListItemDefaults.colors(
            containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        ),
        leadingContent = {
            SelectionMark(selected) {
                Artwork(path, 48.dp, fallback = if (video) Icons.Rounded.Movie else Icons.Rounded.MusicNote, fallbackUrl = coverUrl)
            }
        },
        headlineContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (playing) Icon(Icons.Rounded.GraphicEq, "Now playing", tint = accent)
                Text(title, color = accent, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        },
        supportingContent = if (line == null && problem == null) null else {
            {
                Column {
                    if (line != null) Text(line, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (problem != null) Text(problem, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        trailingContent = trailing,
    )
}
