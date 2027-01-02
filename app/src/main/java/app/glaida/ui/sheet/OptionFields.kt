package app.glaida.ui.sheet

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.UiText
import app.glaida.data.string
import app.glaida.ui.common.ChipChoice
import app.glaida.ui.common.Dimens

// The options that the download sheet and the sync options of a linked playlist have in common.

private val RESOLUTIONS = listOf("best", "2160", "1440", "1080", "720", "480", "360", "worst")

internal fun resolutionName(resolution: String): UiText = when (resolution) {
    "best" -> UiText(R.string.quality_best)
    "worst" -> UiText(R.string.resolution_lowest)
    "2160" -> UiText.Plain("4K")
    else -> UiText.Plain("${resolution}p")
}

/** In kbps, for songs that are converted. Blank is the best that the encoder can do. */
internal val AUDIO_QUALITIES = listOf("", "320", "256", "192", "128", "96", "64", "32")

/** Syncs have more than on and off for [sponsors], so they leave it out. */
@Composable
internal fun FileToggles(
    saveCover: Boolean, onSaveCover: (Boolean) -> Unit, embedCover: Boolean, onEmbedCover: (Boolean) -> Unit,
    sponsors: Boolean? = null, onSponsors: (Boolean) -> Unit = {},
) {
    ToggleLine(stringResource(R.string.save_cover_file), saveCover, onSaveCover)
    ToggleLine(stringResource(R.string.add_cover), embedCover, onEmbedCover)
    if (sponsors != null) ToggleLine(stringResource(R.string.cut_out_sponsors), sponsors, onSponsors)
}

@Composable
internal fun SubtitlesToggle(on: Boolean, onChange: (Boolean) -> Unit) = ToggleLine(stringResource(R.string.download_subtitles), on, onChange)

@Composable
internal fun LyricsToggle(on: Boolean, onChange: (Boolean) -> Unit) = ToggleLine(stringResource(R.string.get_lyrics_lrclib), on, onChange)

/** A bitrate can't make a song better than its source, so there's only a choice when it's converted. Null as [format] leaves that out. */
@Composable
internal fun AudioChoices(
    format: String?, onFormat: (String) -> Unit, convert: String, onConvert: (String) -> Unit, quality: String, onQuality: (String) -> Unit,
) {
    if (format != null) Labeled(stringResource(R.string.preferred_format)) { ChipChoice(listOf("m4a" to "M4A", "opus" to "Opus", "best" to stringResource(R.string.format_best)), format, onFormat) }
    Labeled(stringResource(R.string.convert_to)) { ChipChoice(listOf("none" to stringResource(R.string.off), "mp3" to "MP3", "m4a" to "M4A"), convert, onConvert) }
    if (convert != "none") Labeled(stringResource(R.string.quality_kbps)) { ChipChoice(AUDIO_QUALITIES.map { it to it.ifBlank { stringResource(R.string.quality_original) } }, quality, onQuality) }
}

@Composable
internal fun VideoChoices(resolution: String, onResolution: (String) -> Unit) =
    Labeled(stringResource(R.string.maximum_resolution)) { ChipChoice(RESOLUTIONS.map { it to resolutionName(it).string() }, resolution, onResolution) }

@Composable
internal fun ToggleLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, onChange, Modifier.padding(start = Dimens.Gutter))
    }
}

@Composable
internal fun Hint(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun Labeled(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}
