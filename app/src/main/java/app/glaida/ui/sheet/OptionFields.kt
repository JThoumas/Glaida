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
import androidx.compose.ui.unit.dp
import app.glaida.ui.common.ChipChoice

// The options that the download sheet and the sync options of a linked playlist have in common.

internal val RESOLUTIONS = listOf(
    "best" to "Best", "2160" to "4K", "1440" to "1440p", "1080" to "1080p", "720" to "720p", "480" to "480p", "360" to "360p", "worst" to "Lowest",
)

/** In kbps, for songs that are converted. Blank is the best that the encoder can do. */
internal val AUDIO_QUALITIES = listOf("" to "Original") + listOf("320", "256", "192", "128", "96", "64", "32").map { it to it }

@Composable
internal fun FileToggles(
    saveCover: Boolean, onSaveCover: (Boolean) -> Unit, embedCover: Boolean, onEmbedCover: (Boolean) -> Unit,
    sponsors: Boolean, onSponsors: (Boolean) -> Unit,
) {
    ToggleLine("Save cover as image file", saveCover, onSaveCover)
    ToggleLine("Add cover to file", embedCover, onEmbedCover)
    ToggleLine("Cut out sponsors (SponsorBlock)", sponsors, onSponsors)
}

@Composable
internal fun SubtitlesToggle(on: Boolean, onChange: (Boolean) -> Unit) = ToggleLine("Download subtitles", on, onChange)

@Composable
internal fun LyricsToggle(on: Boolean, onChange: (Boolean) -> Unit) = ToggleLine("Get lyrics (LRCLIB)", on, onChange)

/** A bitrate can't make a song better than its source, so there's only a choice when it's converted. Null as [format] leaves that out. */
@Composable
internal fun AudioChoices(
    format: String?, onFormat: (String) -> Unit, convert: String, onConvert: (String) -> Unit, quality: String, onQuality: (String) -> Unit,
) {
    if (format != null) Labeled("Preferred format") { ChipChoice(listOf("m4a" to "M4A", "opus" to "Opus", "best" to "Best available"), format, onFormat) }
    Labeled("Convert to") { ChipChoice(listOf("none" to "Off", "mp3" to "MP3", "m4a" to "M4A"), convert, onConvert) }
    if (convert != "none") Labeled("Quality (kbps)") { ChipChoice(AUDIO_QUALITIES, quality, onQuality) }
}

@Composable
internal fun VideoChoices(resolution: String, onResolution: (String) -> Unit) =
    Labeled("Maximum resolution") { ChipChoice(RESOLUTIONS, resolution, onResolution) }

@Composable
internal fun ToggleLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, onChange)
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
