package app.glaida.ui.sheet

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.glaida.ui.common.Dimens

// The bottom of the download options. The list of songs has the same in the same place.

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

/** Its own shade, so the button stands out from the options that scroll under it. */
internal val FooterColor: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh

/** The part that stays at the bottom, down to the edge of the screen. It keeps its content out of the [insets]. */
@Composable
internal fun SheetFooter(insets: WindowInsets, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().background(FooterColor)) {
    HorizontalDivider()
    Column(Modifier.fillMaxWidth().windowInsetsPadding(insets), horizontalAlignment = Alignment.CenterHorizontally, content = content)
}

/** What's going on, above the button. As high as a [FooterRow], so nothing moves when that takes its place. */
@Composable
internal fun FooterText(text: String) = Box(
    Modifier.fillMaxWidth().heightIn(min = ROW_HEIGHT).padding(horizontal = Dimens.RowInset, vertical = Dimens.Inner), Alignment.CenterStart,
) { Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }

/**
 * The row above the button about the songs of a playlist. The options and the list of songs both have it, with the same height and
 * the texts in the same place, so it seems to stay where it is when the list opens. [end] is as large as an icon button.
 */
@Composable
internal fun FooterRow(title: String, status: String, modifier: Modifier = Modifier, start: @Composable () -> Unit, end: @Composable () -> Unit) = Row(
    // The icon in the button is as far from the edge as everything else.
    modifier.fillMaxWidth().heightIn(min = ROW_HEIGHT).padding(start = Dimens.RowInset, end = Dimens.RowInset - 12.dp).padding(vertical = Dimens.Inner),
    verticalAlignment = Alignment.CenterVertically,
) {
    Box(Modifier.size(24.dp), Alignment.Center) { start() }
    Column(Modifier.weight(1f).padding(start = Dimens.Gap)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
    Box(Modifier.size(48.dp), Alignment.Center) { end() }
}

private val ROW_HEIGHT = 64.dp
