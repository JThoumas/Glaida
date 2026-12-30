package app.glaida.ui.sheet

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.glaida.ui.common.Dimens

// The bottom of the download options. The list of songs has the same button in the same place.

/**
 * The button that starts the download. While something still loads that isn't needed for it, it's not [ready] and has a quieter
 * color, but works all the same. [busy] is while it can't, because it's at it already.
 */
internal class DownloadAction(val text: String, val enabled: Boolean, val busy: Boolean, val ready: Boolean, val onClick: () -> Unit)

@Composable
internal fun DownloadButton(action: DownloadAction, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(if (action.ready) colors.primary else colors.secondaryContainer, label = "container")
    val content by animateColorAsState(if (action.ready) colors.onPrimary else colors.onSecondaryContainer, label = "content")
    Button(
        action.onClick, modifier.padding(horizontal = Dimens.RowInset).padding(bottom = Dimens.Gutter).fillMaxWidth().height(Dimens.ActionHeight),
        enabled = action.enabled && !action.busy, colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
    ) {
        if (action.busy) CircularProgressIndicator(Modifier.size(20.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
        else Icon(Icons.Rounded.Download, null)
        Spacer(Modifier.width(Dimens.Inner))
        Text(action.text)
    }
}

/** The line above the button. With [onOpen], it opens the list of songs. */
@Composable
internal fun FooterLine(text: String, modifier: Modifier = Modifier, onOpen: (() -> Unit)? = null) = Row(
    modifier.fillMaxWidth().then(if (onOpen == null) Modifier else Modifier.clickable(onClickLabel = "Choose", onClick = onOpen))
        .heightIn(min = 56.dp).padding(horizontal = Dimens.RowInset, vertical = Dimens.Inner),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Inner),
) {
    Text(text, Modifier.weight(1f), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    if (onOpen != null) Icon(Icons.Rounded.ExpandLess, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}
