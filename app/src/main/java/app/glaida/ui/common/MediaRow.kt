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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.SongView
import app.glaida.ui.player.Artwork
import app.glaida.ui.player.openPlayerAction

/**
 * A song or video in a list: its cover, [title] and one [line] about it. [coverUrl] is for a file without a cover of its
 * own, and [problem] goes below in red. [onCover] is a tap on the cover. [view] is one of the lists; the grids
 * have [MediaTile]. It's [lifted] while it's dragged, and TalkBack also offers the [actions].
 */
@Composable
fun <K : Any> MediaRow(
    path: String?, title: String, line: String?, video: Boolean, playing: Boolean, selection: Selection<K>, key: K, onClick: () -> Unit,
    onCover: () -> Unit, coverUrl: String? = null, problem: String? = null, view: SongView = SongView.List,
    lifted: Boolean = false, actions: List<CustomAccessibilityAction> = emptyList(), trailing: @Composable (() -> Unit)? = null,
) {
    val selected = key in selection
    val compact = view == SongView.Compact
    val color = when {
        selected -> MaterialTheme.colorScheme.secondaryContainer
        lifted -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> MaterialTheme.colorScheme.surface
    }
    val cover = @Composable {
        SelectionMark(selected, Modifier.cover(playing, 8.dp, selection, key, onCover), playing = playing) {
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
    val modifier = Modifier.fillMaxWidth().selectable(selection, key, onClick).rowActions(selection, onCover, actions)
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
        trailingContent = if (view != SongView.Text || !playing) trailing else {
            {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                    Icon(Icons.Rounded.GraphicEq, stringResource(R.string.now_playing), tint = MaterialTheme.colorScheme.primary)
                    trailing?.invoke()
                }
            }
        },
    )
}

/** A song or video in a grid. The [button] is on the cover. */
@Composable
fun <K : Any> MediaTile(
    path: String, title: String, line: String?, video: Boolean, playing: Boolean, selection: Selection<K>, key: K, onClick: () -> Unit,
    onCover: () -> Unit, small: Boolean,
    lifted: Boolean = false, actions: List<CustomAccessibilityAction> = emptyList(), button: @Composable (() -> Unit)? = null,
) {
    val selected = key in selection
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).selectable(selection, key, onClick).rowActions(selection, onCover, actions)
            .background(
                when {
                    selected -> MaterialTheme.colorScheme.secondaryContainer
                    lifted -> MaterialTheme.colorScheme.surfaceContainerHighest
                    else -> Color.Transparent
                },
            ).padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        BoxWithConstraints {
            val size = maxWidth
            SelectionMark(
                selected, Modifier.cover(playing, 12.dp, selection, key, onCover), corner = 12.dp, playing = playing, bars = if (small) 32.dp else 40.dp,
            ) { Artwork(path, size, fallback = fallback(video), corner = 12.dp) }
            if (button != null) Box(Modifier.align(Alignment.BottomEnd)) { button() }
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

/** The cover has its own tap, and no semantics of its own except for the bars: TalkBack reads the row as one item. */
@Composable
private fun <K : Any> Modifier.cover(playing: Boolean, corner: Dp, selection: Selection<K>, key: K, onCover: () -> Unit): Modifier {
    val nowPlaying = stringResource(R.string.now_playing)
    return clip(RoundedCornerShape(corner)).clearAndSetSemantics { if (playing) contentDescription = nowPlaying }.selectable(selection, key, onCover)
}

@Composable
private fun <K : Any> Modifier.rowActions(selection: Selection<K>, onCover: () -> Unit, more: List<CustomAccessibilityAction>): Modifier {
    val open = openPlayerAction(onCover)
    return semantics { customActions = if (selection.active) more else listOf(open) + more }
}

@Composable
private fun SongTitle(title: String, playing: Boolean, lines: Int, style: TextStyle) = Text(
    title, style = style, color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
    maxLines = lines, overflow = TextOverflow.Ellipsis,
)
