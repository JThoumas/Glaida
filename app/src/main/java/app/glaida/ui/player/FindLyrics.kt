package app.glaida.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.LrcLib
import app.glaida.data.LrcLib.Answer
import app.glaida.data.UiText
import app.glaida.data.string
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.formatDuration
import java.io.File

/** "Timed · 3:45". */
internal fun LrcLib.Found.about(): UiText = UiText.joined(
    UiText(if (lyrics.timed) R.string.lyrics_timed else R.string.lyrics_plain), formatDuration(durationMs / 1000).ifEmpty { null }?.let(UiText::Plain), separator = "  ·  ",
)!!

/**
 * All that LRCLIB has for [song], or for what the user searches for instead. It starts with the best matches, or with [failed]
 * if the search for [song] was just tried.
 */
@Composable
internal fun ColumnScope.FindLyrics(song: File, short: Boolean, failed: Answer.Failed?, onBack: () -> Unit, onPick: (LrcLib.Found) -> Unit) {
    val ctx = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    var about by remember { mutableStateOf<LrcLib.Song?>(null) }
    var text by rememberSaveable { mutableStateOf("") }
    // What was searched for last. Only a new try searches, also if it's for the same again.
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    // Null while searching.
    var answer by remember { mutableStateOf<Answer?>(null) }
    LaunchedEffect(tries) {
        val a = about ?: LrcLib.song(ctx, song).also { about = it }
        val q = query ?: LrcLib.query(a).also { text = it; query = it }
        answer = failed.takeIf { tries == 0 }
        if (answer != null) return@LaunchedEffect
        answer = when (val found = LrcLib.search(q)) {
            is Answer.Results -> Answer.Results(LrcLib.rank(a, found.list).first)
            is Answer.Failed -> found
        }
    }
    fun search() { if (text.isNotBlank()) { keyboard?.hide(); query = text.trim(); tries++ } }

    OutlinedTextField(
        text, { text = it }, Modifier.fillMaxWidth().padding(horizontal = Dimens.RowInset), singleLine = true, shape = MaterialTheme.shapes.extraLarge,
        placeholder = { Text(stringResource(R.string.title_and_artist)) }, trailingIcon = { IconButton(::search, enabled = text.isNotBlank()) { Icon(Icons.Rounded.Search, stringResource(R.string.search)) } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { search() },
    )
    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        val now = answer
        val list = (now as? Answer.Results)?.list.orEmpty()
        if (now == null) CircularProgressIndicator()
        else if (list.isEmpty()) Text(
            (now as? Answer.Failed)?.message?.string() ?: stringResource(R.string.lrclib_nothing),
            Modifier.padding(horizontal = Dimens.Gutter * 2).semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        else LazyColumn(Modifier.fillMaxSize().padding(top = Dimens.Inner)) { items(list) { FoundRow(it) { onPick(it) } } }
    }
    if (!short) TextButton(onBack, Modifier.padding(horizontal = Dimens.RowInset)) { Text(stringResource(R.string.back)) }
}

/** With the first line of the lyrics, because LRCLIB doesn't know which language they're in. */
@Composable
private fun FoundRow(f: LrcLib.Found, onClick: () -> Unit) = Column(
    Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.use_lyrics), onClick = onClick).heightIn(min = 48.dp)
        .padding(horizontal = Dimens.RowInset, vertical = Dimens.Inner),
) {
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Text(f.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Text(
        listOf(f.about().string(), f.artist).filter { it.isNotEmpty() }.joinToString("  ·  "),
        style = MaterialTheme.typography.bodyMedium, color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    val first = remember(f) { f.lyrics.lines.firstOrNull { it.text.isNotBlank() }?.text?.replace('\n', ' ').orEmpty() }
    Text("“$first”", style = MaterialTheme.typography.bodyMedium, color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
