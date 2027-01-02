package app.glaida.ui.folders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import app.glaida.R
import app.glaida.data.UiText
import app.glaida.data.db.LinkedPlaylist
import app.glaida.download.DownloadOptions
import app.glaida.ui.common.ChipChoice
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.GlaidaSheet
import app.glaida.ui.common.LineButton
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.rememberGlaidaSheetState
import app.glaida.ui.sheet.AudioChoices
import app.glaida.ui.sheet.FileToggles
import app.glaida.ui.sheet.Hint
import app.glaida.ui.sheet.Labeled
import app.glaida.ui.sheet.LyricsToggle
import app.glaida.ui.sheet.SubtitlesToggle
import app.glaida.ui.sheet.VideoChoices
import app.glaida.ui.sheet.resolutionName
import kotlinx.coroutines.launch

/**
 * What a sync downloads, such as "Audio · MP3 · 256 kbps · lyrics". A [customFormat] in the settings goes before the format of a
 * song that isn't converted (see RequestBuilder), so that isn't mentioned then. A bitrate only counts for one that is. The options
 * are those [DownloadOptions.forSync].
 */
internal fun syncSummary(o: DownloadOptions, customFormat: Boolean): UiText {
    val converted = o.isAudio && o.audioConvert != "none"
    val format = when {
        converted -> UiText.Plain(o.audioConvert.uppercase())
        customFormat -> null
        o.isAudio -> if (o.audioFormat == "best") UiText(R.string.format_best) else UiText.Plain(if (o.audioFormat == "opus") "Opus" else "M4A")
        o.videoQuality == "best" -> UiText(R.string.sync_quality_best)
        o.videoQuality == "worst" -> UiText(R.string.sync_quality_lowest)
        else -> UiText(R.string.sync_quality_up_to, resolutionName(o.videoQuality))
    }
    return UiText.joined(
        UiText(if (o.isAudio) R.string.audio else R.string.video),
        format,
        when {
            !converted -> null
            o.audioQuality.isBlank() -> UiText(R.string.quality_original)
            else -> UiText.Plain("${o.audioQuality} kbps")
        },
        if (o.isAudio && o.getLyrics) UiText(R.string.sync_lyrics) else null,
        if (!o.isAudio && o.subtitles) UiText(R.string.sync_subtitles) else null,
        if (o.sponsorBlock) UiText(R.string.sync_no_sponsors) else null,
    )!!
}

private val OptionsSaver = Saver<DownloadOptions, String>(save = { it.toJson() }, restore = { DownloadOptions.fromJson(it) })

/**
 * Changes the [saved] options that syncs of [link] use. Audio or video isn't one, because the folder would get both. [onSponsorBlock]
 * opens the settings for what is cut out.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SyncOptionsSheet(link: LinkedPlaylist, saved: DownloadOptions, onSponsorBlock: () -> Unit, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberGlaidaSheetState()
    var o by rememberSaveable(stateSaver = OptionsSaver) { mutableStateOf(saved) }

    GlaidaSheet(
        onDismiss, state = sheetState,
        // As in the download sheet, or a tall sheet doesn't come to rest.
        modifier = Modifier.statusBarsPadding(), contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) },
    ) {
        // Save stays in view below the options.
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = Dimens.RowInset),
            verticalArrangement = Arrangement.spacedBy(Dimens.Gutter),
        ) {
            Column {
                Text(stringResource(R.string.sync_options), style = MaterialTheme.typography.titleLarge)
                Text(
                    link.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column {
                FileToggles(o.saveThumbnail, { o = o.copy(saveThumbnail = it) }, o.embedThumbnail, { o = o.copy(embedThumbnail = it) })
                if (o.isAudio) LyricsToggle(o.getLyrics) { o = o.copy(getLyrics = it) }
                else SubtitlesToggle(o.subtitles) { o = o.copy(subtitles = it) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                Labeled(stringResource(R.string.cut_out_sponsors)) {
                    ChipChoice(
                        listOf(
                            null to stringResource(R.string.sponsors_as_in_settings), true to stringResource(R.string.sponsors_always),
                            false to stringResource(R.string.sponsors_never),
                        ),
                        o.syncSponsors, { o = o.copy(syncSponsors = it) },
                    )
                    LineButton(stringResource(R.string.sponsorblock_settings), onSponsorBlock)
                }
                if (o.isAudio) AudioChoices(
                    o.audioFormat, { o = o.copy(audioFormat = it) }, o.audioConvert, { o = o.copy(audioConvert = it) },
                    o.audioQuality, { o = o.copy(audioQuality = it) },
                ) else VideoChoices(o.videoQuality) { o = o.copy(videoQuality = it) }
            }
            Hint(if (o.isAudio) stringResource(R.string.sync_options_songs) else stringResource(R.string.sync_options_videos))
        }
        Button(
            {
                // Not this sheet's scope, which can end before it's saved. It closes afterwards, so the next sync has them.
                val saving = app.appScope.launch { app.db.playlists().setOptions(link.id, o.toJson()) }
                scope.launch { saving.join(); sheetState.hide(); onDismiss() }
            },
            Modifier.padding(horizontal = Dimens.RowInset, vertical = Dimens.Gutter).fillMaxWidth().height(Dimens.ActionHeight),
        ) { Text(stringResource(R.string.save)) }
    }
}
