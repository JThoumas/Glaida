package app.glaida.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.glaida.R
import app.glaida.player.eq.EqCurve
import app.glaida.player.eq.EqHeadphone
import app.glaida.player.eq.EqProfile
import app.glaida.player.eq.EqSetup
import app.glaida.player.eq.Headphone
import app.glaida.player.eq.HeadphoneList
import app.glaida.ui.common.Dimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.pow

private const val OPRA = "https://github.com/opra-project/OPRA"

/** The headphones that there are presets for, with a search. As large as the screen, because the keyboard needs half of it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HeadphonePage(setup: EqSetup, onDismiss: () -> Unit, onSelect: (Headphone, Headphone.Preset) -> Unit) {
    val ctx = LocalContext.current
    val list by produceState<HeadphoneList?>(null) {
        value = withContext(Dispatchers.IO) { ctx.assets.open(HeadphoneList.FILE).use(HeadphoneList::read) }
    }
    var query by rememberSaveable { mutableStateOf("") }
    val found = remember(list, query) { list?.search(query)?.flatMap { h -> h.presets.map { h to it } } }
    val current = setup.heardHeadphone
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val keyboard = LocalSoftwareKeyboardController.current
        Scaffold(
            topBar = { TopAppBar({ Text("Headphones") }, navigationIcon = { IconButton(onDismiss) { Icon(Icons.Rounded.Close, "Close") } }) },
        ) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding()) {
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = Dimens.Gutter).focusedFirst(), singleLine = true, shape = MaterialTheme.shapes.extraLarge,
                    placeholder = { Text("Search headphones") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    // Autocorrect would change names such as "HD".
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search), keyboardActions = KeyboardActions { keyboard?.hide() },
                    trailingIcon = if (query.isEmpty()) null else ({ IconButton({ query = "" }) { Icon(Icons.Rounded.Clear, "Clear") } }),
                )
                val state = rememberLazyListState()
                LaunchedEffect(query) { state.scrollToItem(0) }
                LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(vertical = Dimens.Inner)) {
                    if (found == null) return@LazyColumn
                    // Below what was searched for, so it isn't in the way.
                    if (query.isBlank()) item { AboutOpra() }
                    if (found.isEmpty()) item {
                        Text("No matches.", Modifier.padding(horizontal = Dimens.RowInset, vertical = Dimens.Gutter), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(found) { (headphone, preset) ->
                        val selected = current != null && current.name == headphone.name && current.author == preset.author && current.details == preset.details
                        HeadphoneRow(headphone, preset, selected) { onSelect(headphone, preset) }
                    }
                    if (query.isNotBlank()) item { AboutOpra() }
                }
            }
        }
    }
}

@Composable
private fun HeadphoneRow(headphone: Headphone, preset: Headphone.Preset, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onSelect).padding(horizontal = Dimens.RowInset, vertical = Dimens.Gap),
        horizontalArrangement = Arrangement.spacedBy(Dimens.Gutter), verticalAlignment = Alignment.CenterVertically,
    ) {
        SmallCurve(preset.profile, Modifier.size(64.dp, 32.dp))
        Column(Modifier.weight(1f)) {
            Text(headphone.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(preset.source, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (selected) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
    }
}

/** Only the shape, to tell presets apart. */
@Composable
private fun SmallCurve(profile: EqProfile, modifier: Modifier) {
    val points = remember(profile) { EqCurve(profile).let { curve -> List(49) { curve.db(20 * 1000.0.pow(it / 48.0)) } } }
    val color = MaterialTheme.colorScheme.primary
    val zero = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        fun y(db: Double) = ((MAX_DB - db.coerceIn(-MAX_DB, MAX_DB)) / (2 * MAX_DB)).toFloat() * size.height
        drawLine(zero, Offset(0f, y(0.0)), Offset(size.width, y(0.0)), 1.dp.toPx())
        val path = Path()
        points.forEachIndexed { i, db -> (size.width * i / points.lastIndex).let { x -> if (i == 0) path.moveTo(x, y(db)) else path.lineTo(x, y(db)) } }
        drawPath(path, color, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
    }
}

private const val MAX_DB = 12.0

@Composable
private fun link() = TextLinkStyles(SpanStyle(MaterialTheme.colorScheme.primary))

/** Where the presets come from, with the logo and the link that OPRA asks for. */
@Composable
private fun AboutOpra() {
    val link = link()
    Column(Modifier.fillMaxWidth().padding(horizontal = Dimens.RowInset, vertical = Dimens.Gap), verticalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
        Icon(painterResource(R.drawable.opra_logo), "OPRA", Modifier.height(28.dp))
        Text(
            buildAnnotatedString {
                append("OPRA is an open directory of equalizer presets for headphones, made by its community. ")
                withLink(LinkAnnotation.Url(OPRA, link)) { append("More about OPRA") }
            },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Who made the preset that's set. The sliders only come close to it. */
@Composable
internal fun HeadphoneCredit(headphone: EqHeadphone, advanced: Boolean, modifier: Modifier = Modifier) {
    val link = link()
    Text(
        buildAnnotatedString {
            append(if (advanced) "Preset by " else "Based on the preset by ")
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(headphone.author) }
            append(" · ${headphone.details}, from ")
            withLink(LinkAnnotation.Url(OPRA, link)) { append("OPRA") }
        },
        modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
