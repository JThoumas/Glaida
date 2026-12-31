package app.glaida.ui.player

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.glaida.R
import app.glaida.data.UiText
import app.glaida.data.db.EqPreset
import app.glaida.player.eq.EqProfile
import app.glaida.player.eq.EqSetup
import app.glaida.player.eq.Headphone
import app.glaida.player.eq.HeadphoneList
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val OPRA = "https://github.com/opra-project/OPRA"

/** What saving a preset under a name would do. */
internal sealed interface PresetName {
    data object New : PresetName
    /** The user's own preset [old] has this name and would be replaced. */
    data class Replaces(val old: EqPreset) : PresetName
    data object Taken : PresetName
}

/**
 * Checks [name] for the open tab, which has the [builtIn] presets. [renaming] is the preset that gets it, or null for a new one.
 * A rename never replaces another preset.
 */
internal fun checkPresetName(name: String, builtIn: List<String>, advanced: Boolean, saved: List<EqPreset>, renaming: EqPreset? = null): PresetName {
    if (builtIn.any { it.equals(name.trim(), ignoreCase = true) }) return PresetName.Taken
    val old = saved.firstOrNull { it.advanced == advanced && it.id != renaming?.id && it.name.equals(name.trim(), ignoreCase = true) } ?: return PresetName.New
    return if (renaming == null) PresetName.Replaces(old) else PresetName.Taken
}

/** The names of the built-in presets of a tab. */
@Composable
private fun builtInNames(advanced: Boolean) = EqSetup.builtIn(advanced).map { stringResource(it.first) }

private enum class Shown(@StringRes val label: Int) {
    All(R.string.presets_all), Mine(R.string.presets_mine), BuiltIn(R.string.presets_built_in), Headphones(R.string.presets_headphones)
}

/** Every preset for the open tab, with a search: the user's own, the built-in ones, and those for headphones. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EqPresetPage(setup: EqSetup, saved: List<EqPreset>, onDismiss: () -> Unit, onSelect: (EqProfile) -> Unit, onHeadphone: (Headphone, Headphone.Preset) -> Unit) {
    val ctx = LocalContext.current
    val dao = LocalApp.current.db.eqPresets()
    // Not the page's own scope, which ends when it closes.
    val io = LocalApp.current.appScope
    val list by produceState<HeadphoneList?>(null) {
        value = withContext(Dispatchers.IO) { ctx.assets.open(HeadphoneList.FILE).use(HeadphoneList::read) }
    }
    var query by rememberSaveable { mutableStateOf("") }
    var shown by rememberSaveable { mutableStateOf(Shown.All) }
    var renaming by remember { mutableStateOf<EqPreset?>(null) }
    var deleting by remember { mutableStateOf<EqPreset?>(null) }
    fun shows(part: Shown) = shown == Shown.All || shown == part
    fun fits(name: String) = name.contains(query.trim(), ignoreCase = true)
    val current = setup.presetName(saved)
    val heard = setup.heardHeadphone
    val last = setup.unsavedHeadphone(saved)?.takeIf { shows(Shown.Headphones) && query.isBlank() }
    val mine = if (shows(Shown.Mine)) saved.filter { it.advanced == setup.advanced && fits(it.name) } else emptyList()
    val builtIn = if (shows(Shown.BuiltIn)) EqSetup.builtIn(setup.advanced).map { (name, profile) -> Triple(UiText(name), stringResource(name), profile) }.filter { fits(it.second) } else emptyList()
    val found = remember(list, query) { list?.search(query)?.flatMap { h -> h.presets.map { h to it } } }
    val headphones = if (shows(Shown.Headphones)) found else emptyList()

    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val keyboard = LocalSoftwareKeyboardController.current
        Scaffold(
            topBar = { TopAppBar({ Text(stringResource(R.string.presets)) }, navigationIcon = { IconButton(onDismiss) { Icon(Icons.Rounded.Close, stringResource(R.string.close)) } }) },
        ) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding()) {
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = Dimens.Gutter), singleLine = true, shape = MaterialTheme.shapes.extraLarge,
                    placeholder = { Text(stringResource(R.string.search_presets)) }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    // Autocorrect would change names such as "HD".
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search), keyboardActions = KeyboardActions { keyboard?.hide() },
                    trailingIcon = if (query.isEmpty()) null else ({ IconButton({ query = "" }) { Icon(Icons.Rounded.Clear, stringResource(R.string.clear)) } }),
                )
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Dimens.Gutter, vertical = 4.dp), Arrangement.spacedBy(Dimens.Inner)) {
                    Shown.entries.forEach { FilterChip(shown == it, { shown = it }, { Text(stringResource(it.label)) }) }
                }
                val state = rememberLazyListState()
                LaunchedEffect(query, shown) { state.scrollToItem(0) }
                LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(bottom = Dimens.Gutter)) {
                    if (last != null) {
                        title(R.string.your_headphones)
                        item { PresetRow(last.name, "${last.author} · ${last.details}", last.profile, last == heard, { onSelect(last.profile) }) }
                    }
                    if (mine.isNotEmpty()) title(R.string.presets_mine)
                    items(mine) { p ->
                        PresetRow(p.name, null, p.profile, UiText.Plain(p.name) == current, { onSelect(p.profile) }) {
                            IconButton({ renaming = p }) { Icon(Icons.Rounded.Edit, stringResource(R.string.rename_named, p.name)) }
                            IconButton({ deleting = p }) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete_named, p.name)) }
                        }
                    }
                    if (builtIn.isNotEmpty()) title(R.string.presets_built_in)
                    items(builtIn) { (id, name, profile) -> PresetRow(name, null, profile, id == current, { onSelect(profile) }) }
                    if (headphones == null) return@LazyColumn
                    if (headphones.isNotEmpty()) {
                        title(R.string.presets_headphones)
                        // Below what was searched for, so it isn't in the way.
                        if (query.isBlank()) item { AboutOpra() }
                        items(headphones) { (headphone, preset) ->
                            PresetRow(headphone.name, preset.source, preset.profile, heard?.isFrom(headphone, preset) == true, { onHeadphone(headphone, preset) })
                        }
                        if (query.isNotBlank()) item { AboutOpra() }
                    } else if (mine.isEmpty() && builtIn.isEmpty()) item {
                        Text(
                            if (shown == Shown.Mine && query.isBlank()) stringResource(R.string.no_own_presets) else stringResource(R.string.no_matches),
                            Modifier.padding(horizontal = Dimens.RowInset, vertical = Dimens.Gutter), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        renaming?.let { p ->
            val names = builtInNames(setup.advanced)
            NameDialog(stringResource(R.string.rename_preset), p.name, { checkPresetName(it, names, setup.advanced, saved, p) }, onDismiss = { renaming = null }) { name, _ ->
                renaming = null
                io.launch { dao.rename(p.id, name) }
            }
        }
        deleting?.let { p ->
            AlertDialog(
                onDismissRequest = { deleting = null },
                title = { Text(stringResource(R.string.delete_file, p.name)) },
                confirmButton = { TextButton({ deleting = null; io.launch { dao.delete(p.id) } }) { Text(stringResource(R.string.delete)) } },
                dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }
}

private fun LazyListScope.title(@StringRes text: Int) = item {
    Text(
        stringResource(text), Modifier.padding(start = Dimens.RowInset, end = Dimens.RowInset, top = Dimens.Gutter, bottom = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun PresetRow(name: String, source: String?, profile: EqProfile, selected: Boolean, onSelect: () -> Unit, buttons: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(end = Dimens.Inner), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).selectable(selected, role = Role.RadioButton, onClick = onSelect).padding(start = Dimens.RowInset, end = Dimens.Inner, top = Dimens.Gap, bottom = Dimens.Gap),
            horizontalArrangement = Arrangement.spacedBy(Dimens.Gutter), verticalAlignment = Alignment.CenterVertically,
        ) {
            SmallCurve(profile, Modifier.size(64.dp, 32.dp))
            Column(Modifier.weight(1f)) {
                Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                if (source != null) Text(source, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
        }
        buttons()
    }
}

/** For saving what the open tab is set to. */
@Composable
internal fun SavePresetDialog(setup: EqSetup, saved: List<EqPreset>, onDismiss: () -> Unit) {
    val dao = LocalApp.current.db.eqPresets()
    val io = LocalApp.current.appScope
    val names = builtInNames(setup.advanced)
    NameDialog(stringResource(R.string.save_preset), setup.heardHeadphone?.name.orEmpty().take(40), { checkPresetName(it, names, setup.advanced, saved) }, onDismiss) { name, check ->
        onDismiss()
        io.launch { dao.save(EqPreset((check as? PresetName.Replaces)?.old?.id ?: 0, name, setup.advanced, setup.profile)) }
    }
}

@Composable
private fun NameDialog(title: String, start: String, check: (String) -> PresetName, onDismiss: () -> Unit, onSave: (String, PresetName) -> Unit) {
    var field by remember { mutableStateOf(selected(start)) }
    val name = field.text
    val result = check(name)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                field, { if (it.text.length <= 40) field = it }, Modifier.focusedFirst(), label = { Text(stringResource(R.string.preset_name)) }, singleLine = true, isError = result == PresetName.Taken,
                supportingText = if (result == PresetName.Taken) ({ Text(stringResource(R.string.preset_name_used)) }) else null,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        },
        confirmButton = {
            TextButton({ onSave(name.trim(), result) }, enabled = name.isNotBlank() && result != PresetName.Taken) {
                Text(if (result is PresetName.Replaces) stringResource(R.string.replace) else stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun link() = TextLinkStyles(SpanStyle(MaterialTheme.colorScheme.primary))

/** Where the presets come from, with the logo and the link that OPRA asks for. */
@Composable
private fun AboutOpra() {
    val link = link()
    val about = stringResource(R.string.opra_text)
    val more = stringResource(R.string.opra_more)
    Column(Modifier.fillMaxWidth().padding(horizontal = Dimens.RowInset, vertical = Dimens.Gap), verticalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
        Icon(painterResource(R.drawable.opra_logo), "OPRA", Modifier.height(28.dp))
        Text(
            buildAnnotatedString {
                append(about + " ")
                withLink(LinkAnnotation.Url(OPRA, link)) { append(more) }
            },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
