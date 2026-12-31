package app.glaida.ui.sheet

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.glaida.R
import app.glaida.data.string
import app.glaida.download.FormatInfo
import app.glaida.ui.common.Dimens

/** The row of the options that says what will be saved. It opens the [QualityPage]. */
@Composable
internal fun QualityRow(status: String, modifier: Modifier = Modifier) = Row(
    modifier.fillMaxWidth().padding(vertical = Dimens.Inner), Arrangement.spacedBy(Dimens.Inner), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(stringResource(R.string.quality), style = MaterialTheme.typography.bodyLarge)
        Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * Lets the user choose the streams of a single song or video. [video] and [sound] are the IDs of the chosen ones, and a song only
 * has a [sound]. Without any, it's the [suggested] ones. [status] says what will be saved. [moreSurround] is for a site that may have
 * surround sound that isn't among the [formats].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QualityPage(
    formats: List<FormatInfo>, audio: Boolean, video: String?, sound: String?, suggested: String, status: String, moreSurround: Boolean,
    download: DownloadAction, onChoose: (video: String?, sound: String?) -> Unit, onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val videos = remember(formats) { listed(formats, video = true) }
    val sounds = remember(formats) { listed(formats, video = false) }
    val languages = remember(formats) { formats.mapNotNull { it.language }.distinct().size > 1 }
    // The color of the sheet, because it's the same page to the user.
    val color = BottomSheetDefaults.ContainerColor
    Scaffold(
        Modifier.fillMaxSize(), containerColor = color,
        topBar = {
            TopAppBar(
                { Text(stringResource(R.string.quality)) }, navigationIcon = { IconButton(onClose) { Icon(Icons.Rounded.Close, stringResource(R.string.close)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = color, scrolledContainerColor = color),
            )
        },
        bottomBar = {
            SheetFooter(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)) {
                // As wide as in the sheet.
                val width = Modifier.widthIn(max = BottomSheetDefaults.SheetMaxWidth)
                Box(width) { FooterText(status) }
                DownloadButton(download, width)
            }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item("suggested") { Choice(stringResource(R.string.suggested), suggested, video == null && sound == null) { onChoose(null, null) } }
            if (audio) streams(sounds.ifEmpty { videos.filter { it.hasAudio } }, sound, languages) { onChoose(null, it) }
            else {
                item("videos") { Header(stringResource(R.string.video)) }
                streams(videos, video, languages) { onChoose(it, sound) }
                val own = formats.find { it.id == video }?.hasAudio == true
                if (own || sounds.isNotEmpty()) item("sounds") {
                    Header(stringResource(R.string.sound))
                    if (own) About(stringResource(R.string.video_has_sound))
                    else if (moreSurround && sound == null) About(stringResource(R.string.video_surround_text))
                }
                if (!own) streams(sounds, sound, languages) { onChoose(video, it) }
            }
        }
    }
}

/** A tap on the chosen one goes back to what is suggested. */
private fun LazyListScope.streams(all: List<FormatInfo>, chosen: String?, languages: Boolean, onChoose: (String?) -> Unit) =
    items(all, key = { "stream ${it.id}" }) { f -> Choice(streamTitle(f), streamDetails(f, languages).string(), f.id == chosen) { onChoose(if (f.id == chosen) null else f.id) } }

@Composable
private fun Header(text: String) = Text(
    text, Modifier.padding(horizontal = Dimens.RowInset).padding(top = Dimens.Gutter, bottom = Dimens.Inner).semantics { heading() },
    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
)

@Composable
private fun About(text: String) = Box(Modifier.padding(horizontal = Dimens.RowInset).padding(bottom = Dimens.Inner)) { Hint(text) }

@Composable
private fun Choice(title: String, about: String, selected: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = Dimens.RowInset, vertical = Dimens.Gap),
    Arrangement.spacedBy(Dimens.Gap), Alignment.CenterVertically,
) {
    RadioButton(selected, null)
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(about, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}
