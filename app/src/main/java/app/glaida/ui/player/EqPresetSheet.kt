package app.glaida.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.data.db.EqPreset
import app.glaida.player.eq.EqProfile
import app.glaida.player.eq.EqSetup
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalApp
import kotlinx.coroutines.launch

/** What saving a preset under a name would do. */
internal sealed interface PresetName {
    data object New : PresetName
    /** The user's own preset [old] has this name and would be replaced. */
    data class Replaces(val old: EqPreset) : PresetName
    data object Taken : PresetName
}

/** Checks [name] for the open tab. [renaming] is the preset that gets it, or null for a new one. A rename never replaces another preset. */
internal fun checkPresetName(name: String, advanced: Boolean, saved: List<EqPreset>, renaming: EqPreset? = null): PresetName {
    if (EqSetup.builtIn(advanced).any { it.first.equals(name.trim(), ignoreCase = true) }) return PresetName.Taken
    val old = saved.firstOrNull { it.advanced == advanced && it.id != renaming?.id && it.name.equals(name.trim(), ignoreCase = true) } ?: return PresetName.New
    return if (renaming == null) PresetName.Replaces(old) else PresetName.Taken
}

/** The presets for the open tab, the way to those for headphones, and the buttons to save, rename and delete the user's own. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EqPresetSheet(setup: EqSetup, saved: List<EqPreset>, onDismiss: () -> Unit, onHeadphones: () -> Unit, onSelect: (EqProfile) -> Unit) {
    val dao = LocalApp.current.db.eqPresets()
    // Not the sheet's own scope, which ends when it closes.
    val io = LocalApp.current.appScope
    val scope = rememberCoroutineScope()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val current = setup.presetName(saved)
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<EqPreset?>(null) }
    var deleting by remember { mutableStateOf<EqPreset?>(null) }
    val headphone = setup.unsavedHeadphone(saved)
    val headphoneHeard = headphone != null && headphone == setup.heardHeadphone
    fun close(then: () -> Unit) { scope.launch { sheet.hide() }.invokeOnCompletion { if (it == null) { onDismiss(); then() } } }
    fun choose(profile: EqProfile) = close { onSelect(profile) }

    ModalBottomSheet(onDismiss, sheetState = sheet) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = Dimens.Inner)) {
            Row(Modifier.fillMaxWidth().padding(start = Dimens.RowInset, end = Dimens.Inner), verticalAlignment = Alignment.CenterVertically) {
                Text("Presets", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton({ adding = true }, enabled = current == null || headphoneHeard) { Text("Save current") }
            }
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { close(onHeadphones) }.padding(horizontal = Dimens.RowInset, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // As wide as the radio buttons below.
                Icon(Icons.Rounded.Search, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                Text("Find your headphones", Modifier.padding(start = Dimens.Gutter), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
            }
            headphone?.let { PresetRow(it.name, headphoneHeard, { choose(it.profile) }) }
            EqSetup.builtIn(setup.advanced).forEach { (name, profile) -> PresetRow(name, name == current, { choose(profile) }) }
            saved.filter { it.advanced == setup.advanced }.forEach { p ->
                PresetRow(p.name, p.name == current, { choose(p.profile) }) {
                    IconButton({ renaming = p }) { Icon(Icons.Rounded.Edit, "Rename ${p.name}") }
                    IconButton({ deleting = p }) { Icon(Icons.Rounded.Delete, "Delete ${p.name}") }
                }
            }
        }
    }
    if (adding) NameDialog("Save preset", if (headphoneHeard) headphone.name.take(40) else "", { checkPresetName(it, setup.advanced, saved) }, onDismiss = { adding = false }) { name, check ->
        adding = false
        io.launch { dao.save(EqPreset((check as? PresetName.Replaces)?.old?.id ?: 0, name, setup.advanced, setup.profile)) }
    }
    renaming?.let { p ->
        NameDialog("Rename preset", p.name, { checkPresetName(it, setup.advanced, saved, p) }, onDismiss = { renaming = null }) { name, _ ->
            renaming = null
            io.launch { dao.rename(p.id, name) }
        }
    }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete “${p.name}”?") },
            confirmButton = { TextButton({ deleting = null; io.launch { dao.delete(p.id) } }) { Text("Delete") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PresetRow(name: String, selected: Boolean, onSelect: () -> Unit, buttons: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(end = Dimens.Inner), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).selectable(selected, role = Role.RadioButton, onClick = onSelect).padding(horizontal = Dimens.RowInset, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected, onClick = null)
            Text(name, Modifier.padding(start = Dimens.Gutter), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
        }
        buttons()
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
                field, { if (it.text.length <= 40) field = it }, Modifier.focusedFirst(), label = { Text("Name") }, singleLine = true, isError = result == PresetName.Taken,
                supportingText = if (result == PresetName.Taken) ({ Text("This name is already used") }) else null,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        },
        confirmButton = {
            TextButton({ onSave(name.trim(), result) }, enabled = name.isNotBlank() && result != PresetName.Taken) {
                Text(if (result is PresetName.Replaces) "Replace" else "Save")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
