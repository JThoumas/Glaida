package app.glaida.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.data.SongView
import app.glaida.ui.player.Artwork

/**
 * A song or video in a list: its cover, [title] and one [line] about it. [coverUrl] is for a file without a cover of its
 * own, and [problem] goes below in red. [view] is one of the lists; the grids have [MediaTile].
 */
@Composable
fun <K : Any> MediaRow(
    path: String?, title: String, line: String?, video: Boolean, playing: Boolean, selection: Selection<K>, key: K, onClick: () -> Unit,
    coverUrl: String? = null, problem: String? = null, view: SongView = SongView.List, trailing: @Composable (() -> Unit)? = null,
) {
    val selected = key in selection
    val compact = view == SongView.Compact
    val color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
    val cover = @Composable {
        SelectionMark(selected) {
            Artwork(path, if (compact) 36.dp else 48.dp, fallback = fallback(video), fallbackUrl = coverUrl)
        }
    }
    val below: @Composable (() -> Unit)? = if (line == null && problem == null) null else {
        {
            Column {
                if (line != null) Text(line, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (problem != null) Text(problem, color = MaterialTheme.colorScheme.error)
            }
        }
    }
    val modifier = Modifier.fillMaxWidth().selectable(selection, key, onClick)
    // Material's list item can't be this low.
    if (compact) Row(
        modifier.background(color).heightIn(min = 48.dp).padding(horizontal = Dimens.Gutter, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap),
    ) {
        cover()
        Column(Modifier.weight(1f)) {
            SongTitle(title, playing, 1, MaterialTheme.typography.bodyMedium)
            if (line != null) Text(
                line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        trailing?.invoke()
    } else ListItem(
        modifier = modifier,
        colors = ListItemDefaults.colors(containerColor = color),
        leadingContent = cover.takeIf { view != SongView.Text },
        headlineContent = { SongTitle(title, playing, 2, MaterialTheme.typography.bodyLarge) },
        supportingContent = below,
        trailingContent = trailing,
    )
}

/** A song or video in a grid. The [button] is on the cover, and goes away while songs are selected. */
@Composable
fun <K : Any> MediaTile(
    path: String, title: String, line: String?, video: Boolean, playing: Boolean, selection: Selection<K>, key: K, onClick: () -> Unit,
    small: Boolean, button: @Composable (() -> Unit)? = null,
) {
    val selected = key in selection
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).selectable(selection, key, onClick)
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent).padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        BoxWithConstraints {
            val size = maxWidth
            SelectionMark(selected, corner = 12.dp) { Artwork(path, size, fallback = fallback(video), corner = 12.dp) }
            if (button != null && !selection.active) Box(Modifier.align(Alignment.BottomEnd)) { button() }
        }
        Column(Modifier.padding(horizontal = 4.dp)) {
            SongTitle(title, playing, if (small) 1 else 2, if (small) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium)
            if (line != null) Text(
                line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun fallback(video: Boolean) = if (video) Icons.Rounded.Movie else Icons.Rounded.MusicNote

@Composable
private fun SongTitle(title: String, playing: Boolean, lines: Int, style: TextStyle) {
    val color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = if (lines == 1) Alignment.CenterVertically else Alignment.Top) {
        if (playing) Icon(Icons.Rounded.GraphicEq, "Now playing", Modifier.size(if (lines == 1) 16.dp else 24.dp), tint = color)
        Text(title, style = style, color = color, maxLines = lines, overflow = TextOverflow.Ellipsis)
    }
}
