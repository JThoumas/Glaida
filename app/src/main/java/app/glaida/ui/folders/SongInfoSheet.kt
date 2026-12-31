package app.glaida.ui.folders

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.MediaInfo
import app.glaida.data.MediaQuality
import app.glaida.data.Quality
import app.glaida.data.SongDetails
import app.glaida.data.Storage
import app.glaida.data.TagWriter
import app.glaida.data.UiText
import app.glaida.data.db.Play
import app.glaida.data.string
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.enabledIf
import app.glaida.ui.common.formatDuration
import app.glaida.ui.player.Artwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Everything that's known about [file], with a pencil for changing its tags. [onFolder] opens its folder, and is null when it can't. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SongInfoSheet(file: File, onFolder: (() -> Unit)?, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val version = MediaInfo.version(file.path)
    val info by produceState(MediaInfo.peek(file), file, version) { value = MediaInfo.load(ctx, file) }
    val details by produceState<SongDetails?>(null, file, version) { value = SongDetails.load(ctx, file) }
    val bytes by produceState(0L, file, version) { value = withContext(Dispatchers.IO) { file.length() } }
    val play by remember(file) { app.db.plays().observe(file.path) }.collectAsState(null)
    val canEdit = remember(file) { TagWriter.canEdit(file.name) }
    var editing by rememberSaveable { mutableStateOf(false) }

    ModalBottomSheet(onDismiss, sheetState = sheet) {
        SelectionContainer {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Dimens.RowInset).padding(bottom = Dimens.Gutter),
                verticalArrangement = Arrangement.spacedBy(Dimens.Gap),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gutter)) {
                    Artwork(file.path, 88.dp, corner = 12.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        file.parent?.let {
                            Text(
                                Storage.display(it).string(), style = MaterialTheme.typography.bodyMedium,
                                color = if (onFolder != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = if (onFolder == null) Modifier else Modifier.clickable(onClickLabel = stringResource(R.string.go_to_folder), role = Role.Button) {
                                    scope.launch { sheet.hide() }.invokeOnCompletion { e -> if (e == null) onFolder() }
                                },
                            )
                        }
                        Text(file.name, style = MaterialTheme.typography.titleMedium)
                    }
                    IconButton({ if (canEdit) editing = true else Toast.makeText(ctx, UiText(CANT_EDIT).text(ctx), Toast.LENGTH_LONG).show() }) {
                        Icon(Icons.Rounded.Edit, stringResource(R.string.edit_tags), tint = LocalContentColor.current.enabledIf(canEdit))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                    info?.quality?.let { FormatBadge(it) }
                    Text(unbroken(formatLine(info, details, bytes).map { it.string() }), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                }
                play?.let { Field(stringResource(R.string.played), playedText(it).string()) }
                val fields = details?.let(::infoFields).orEmpty()
                if (fields.isNotEmpty()) HorizontalDivider()
                fields.forEach { (label, value) -> Field(label.string(), value.string()) }
            }
        }
    }
    // After the sheet, so it opens over it.
    if (editing) EditTagsPage(remember(file) { listOf(file) }, onDismiss = { editing = false })
}

/** Opus has a logo of its own, which is made for a light background. The others get their name. */
@Composable
private fun FormatBadge(q: Quality) {
    val shape = RoundedCornerShape(8.dp)
    if (q.codec == "Opus") Box(Modifier.background(Color.White, shape).padding(horizontal = 6.dp, vertical = 4.dp)) {
        Image(painterResource(R.drawable.ic_opus), "Opus", Modifier.width(56.dp).height(32.dp))
    } else if (q.format.isNotEmpty()) Box(
        Modifier.background(MaterialTheme.colorScheme.primaryContainer, shape).padding(horizontal = 12.dp, vertical = Dimens.Inner),
    ) {
        Text(q.format, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

/** A label with its text. Long text is folded until it's asked for, and links open in the browser. */
@Composable
private fun Field(label: String, value: String) {
    var open by remember(value) { mutableStateOf(false) }
    var long by remember(value) { mutableStateOf(false) }
    val primary = MaterialTheme.colorScheme.primary
    val text = remember(value, primary) { withLinks(value, primary) }
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text, style = MaterialTheme.typography.bodyLarge, maxLines = if (open) Int.MAX_VALUE else FOLDED_LINES,
            overflow = TextOverflow.Ellipsis, onTextLayout = { if (it.hasVisualOverflow) long = true },
        )
        if (long) Text(
            if (open) stringResource(R.string.show_less) else stringResource(R.string.show_more), style = MaterialTheme.typography.labelLarge, color = primary,
            modifier = Modifier.clickable(role = Role.Button) { open = !open }.padding(vertical = Dimens.Inner),
        )
    }
}

private const val FOLDED_LINES = 5

/** Codec, length, quality and size, without what isn't known. */
internal fun formatLine(info: MediaInfo.Info?, d: SongDetails?, bytes: Long): List<UiText> {
    val q = info?.quality
    val video = q?.height != null
    return listOfNotNull(
        q?.codec?.takeIf { video }?.let(UiText::Plain),
        q?.height?.let { UiText.Plain("${it}p") },
        (d?.codec ?: q?.codec?.takeIf { !video })?.let(UiText::Plain),
        info?.durationMs?.takeIf { it >= 1000 }?.let { UiText.Plain(formatDuration(it / 1000)) },
        q?.sampleRateHz?.let { UiText.Plain(MediaQuality.kHz(it)) },
        d?.bitDepth?.let { UiText(R.string.bit_depth, it) },
        when (val n = d?.channels) {
            null -> null
            1 -> UiText(R.string.mono)
            2 -> UiText(R.string.stereo)
            6 -> UiText.Plain("5.1")
            8 -> UiText.Plain("7.1")
            else -> UiText.count(R.plurals.channels, n)
        },
        q?.kbps?.let { UiText.Plain("$it kbps") },
        if (d?.gapless == true) UiText(R.string.gapless) else null,
        bytes.takeIf { it > 0 }?.let(Storage::humanSize),
    )
}

/** One text that can wrap after a dot, but not inside a part such as "128 kbps". */
internal fun unbroken(parts: List<String>): String = parts.joinToString("\u00a0\u00a0·  ") { it.replace(' ', '\u00a0') }

/** The labels and values of the tags, with the cover before the long ones. */
internal fun infoFields(d: SongDetails): List<Pair<UiText, UiText>> {
    val (short, long) = d.tags.toList().partition { (tag) -> tag < SongDetails.Tag.Comment }
    val cover = d.cover?.let { c ->
        val size = UiText.Joined(
            listOfNotNull(UiText.Plain("${c.width} × ${c.height}"), c.type.ifEmpty { null }?.let(UiText::Plain), Storage.humanSize(c.bytes)), "  ·  ",
        )
        UiText(R.string.cover) to UiText.Joined(listOf(size, c.file?.let(UiText::Plain) ?: UiText(R.string.in_the_file)), "\n")
    }
    fun field(tag: SongDetails.Tag, text: String): Pair<UiText, UiText> {
        val (n, total) = text.split('/').takeIf { TagForm.isNumber(tag) && it.size == 2 } ?: return UiText(tag.label) to UiText.Plain(text)
        return UiText(tag.label) to UiText(R.string.place_of, n, total)
    }
    return short.map { (tag, text) -> field(tag, text) } + listOfNotNull(cover) + long.map { (tag, text) -> field(tag, text) }
}

internal fun playedText(play: Play): UiText =
    UiText.count(R.plurals.played_times, play.count, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(play.playedAt)))

/** The web addresses in [text], without the punctuation after them. */
internal fun links(text: String): List<IntRange> = Regex("""https?://[^\s<>"“”]+""", RegexOption.IGNORE_CASE).findAll(text).map { m ->
    var end = m.range.last
    // A bracket belongs to the address only when it was opened in it.
    while (end > m.range.first && (text[end] in ".,;:!?'’…" || (text[end] == ')' && '(' !in text.substring(m.range.first, end)))) end--
    m.range.first..end
}.toList()

private fun withLinks(text: String, color: Color): AnnotatedString = buildAnnotatedString {
    append(text)
    links(text).forEach { addLink(LinkAnnotation.Url(text.substring(it), TextLinkStyles(SpanStyle(color = color))), it.first, it.last + 1) }
}
