package app.glaida.ui.player

import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.glaida.data.P
import app.glaida.data.db.EqPreset
import app.glaida.player.eq.EqBand
import app.glaida.player.eq.EqBandType
import app.glaida.player.eq.EqCurve
import app.glaida.player.eq.EqProfile
import app.glaida.player.eq.EqSetup
import app.glaida.player.eq.ParametricEqFile
import app.glaida.player.eq.SimpleEq
import app.glaida.ui.common.ChipChoice
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.common.SwitchLine
import app.glaida.ui.common.count
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val bandTypes = listOf(EqBandType.PEAK to "Peak", EqBandType.LOW_SHELF to "Low shelf", EqBandType.HIGH_SHELF to "High shelf")

/**
 * The equalizer. A dialog as large as the screen, because it also opens over the player. A change is heard and saved when the
 * finger lets go, and turns the equalizer on.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EqualizerPage(onDismiss: () -> Unit) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val st = LocalSettingsState.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val on = st[P.eqOn]
    // Read once: from here on, only this page changes it.
    var setup by remember { mutableStateOf(EqSetup.decode(st[P.eqSetup])) }
    val saved by app.db.eqPresets().observeAll().collectAsState(null)
    var choosing by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    /** The filter that's open for changes. */
    var open by rememberSaveable { mutableIntStateOf(-1) }

    fun save(new: EqSetup, turnOn: Boolean = true) {
        // It would undo this change too.
        snackbar.currentSnackbarData?.dismiss()
        setup = new
        st.set(P.eqSetup, new.encode())
        if (turnOn && !on) st.set(P.eqOn, true)
    }

    /** For changing everything on a tab at once. Can be undone if that would lose something that isn't saved. */
    fun replace(new: EqSetup, message: String? = null) {
        val old = setup
        val before = old.copy(advanced = new.advanced)
        val lost = before.profile != new.profile && before.presetName(saved.orEmpty()) == null
        open = -1
        save(new)
        if (lost) scope.launch { if (snackbar.showSnackbar(message ?: "Your settings were replaced", "Undo") == SnackbarResult.ActionPerformed) { open = -1; save(old) } }
        else if (message != null) scope.launch { snackbar.showSnackbar(message) }
    }

    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val result = read(ctx, uri)
            if (result == null) snackbar.showSnackbar("No filters found in this file")
            else replace(
                setup.copy(advanced = true, own = result.profile),
                "${count(result.profile.bands.size, "filter")} imported" + if (result.skipped > 0) ", ${result.skipped} not supported" else "",
            )
        }
    }

    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    { Text("Equalizer") },
                    navigationIcon = { IconButton(onDismiss) { Icon(Icons.Rounded.Close, "Close") } },
                    actions = { Switch(on, { st.set(P.eqOn, it) }, Modifier.padding(end = Dimens.Gutter).semantics { contentDescription = "Equalizer" }) },
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { pad ->
            val tabs = @Composable {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("Simple", "Advanced").forEachIndexed { i, name ->
                        val advanced = i == 1
                        SegmentedButton(setup.advanced == advanced, { save(setup.copy(advanced = advanced), turnOn = false) }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(name) }
                    }
                }
            }
            val preset = @Composable {
                PresetLine(setup, saved, onChoose = { choosing = true })
                val heard = setup.heardHeadphone
                if (heard != null) HeadphoneCredit(heard, setup.advanced, Modifier.padding(start = Dimens.Gap, bottom = Dimens.Inner))
            }
            val controls = @Composable {
                if (setup.advanced) Filters(
                    setup.own, open, onOpen = { open = it }, onImport = { picker.launch(arrayOf("text/*", "application/octet-stream")) },
                    onShow = { setup = setup.copy(own = it) }, onDone = { save(setup) },
                ) else Sliders(setup.simple, on, onShow = { setup = setup.copy(simple = it) }, onDone = { save(setup) }, onCopy = { replace(setup.copyToAdvanced()) })
            }
            // On its side, the height is what's short.
            if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) Row(
                Modifier.fillMaxSize().padding(pad).padding(horizontal = Dimens.Gutter), horizontalArrangement = Arrangement.spacedBy(Dimens.Gutter),
            ) {
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                    tabs()
                    EqGraph(setup.profile, on, Modifier.fillMaxWidth().padding(top = Dimens.Gap).height(140.dp))
                    preset()
                }
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) { controls() }
            } else Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 640.dp).fillMaxSize().padding(horizontal = Dimens.Gutter)) {
                    tabs()
                    EqGraph(setup.profile, on, Modifier.fillMaxWidth().padding(top = Dimens.Gap).height(140.dp))
                    preset()
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { controls() }
                }
            }
        }
        if (choosing) EqPresetSheet(setup, saved.orEmpty(), onDismiss = { choosing = false }, onHeadphones = { searching = true }) { replace(setup.with(it)) }
        if (searching) HeadphonePage(setup, onDismiss = { searching = false }) { headphone, preset ->
            searching = false
            scope.launch { replace(withContext(Dispatchers.Default) { setup.with(headphone, preset) }) }
        }
    }
}

private suspend fun read(ctx: Context, uri: Uri): ParametricEqFile.Result? = withContext(Dispatchers.IO) {
    runCatching { ctx.contentResolver.openInputStream(uri)?.use(ParametricEqFile::read) }.getOrNull()
}

/** The name of the current preset, which opens the list of them. */
@Composable
private fun PresetLine(setup: EqSetup, saved: List<EqPreset>?, onChoose: () -> Unit) {
    // Empty for the moment until the saved ones are read, instead of a wrong name.
    val name = if (saved == null) "" else setup.presetName(saved) ?: "Custom"
    TextButton(onChoose, Modifier.semantics { contentDescription = "Preset: $name" }) {
        Text(name, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.Rounded.ArrowDropDown, null)
    }
}

/** What the automatic preamp does, because the sound gets quieter with it. */
@Composable
private fun VolumeNote(profile: EqProfile) {
    val lowered = remember(profile) { -EqCurve(profile).preamp }
    Text(
        // Empty and not left out, so the rest doesn't move.
        if (lowered < 0.05) "" else "Volume lowered by ${plainNumber(Math.round(lowered * 10) / 10.0)} dB to avoid distortion",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Sliders(profile: EqProfile, on: Boolean, onShow: (EqProfile) -> Unit, onDone: () -> Unit, onCopy: () -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        profile.bands.forEachIndexed { i, band ->
            BandSlider(
                SimpleEq.LABELS[i], band.db, on, 200.dp, Modifier.weight(1f),
                onChange = { onShow(profile.copy(bands = profile.bands.with(i, band.copy(db = it)))) }, onDone = onDone,
            )
        }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = Dimens.Gap)) {
        VolumeNote(profile)
        TextButton(onCopy, Modifier.align(Alignment.End), enabled = profile != SimpleEq.FLAT) { Text("Copy to Advanced") }
    }
}

private fun <T> List<T>.with(index: Int, item: T) = mapIndexed { i, old -> if (i == index) item else old }

@Composable
private fun Filters(
    profile: EqProfile, open: Int, onOpen: (Int) -> Unit, onImport: () -> Unit, onShow: (EqProfile) -> Unit, onDone: () -> Unit,
) {
    fun set(new: EqProfile) { onShow(new); onDone() }
    Column(Modifier.fillMaxWidth().padding(bottom = Dimens.Gutter), verticalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
        Column {
            val preamp = profile.preamp
            SwitchLine("Automatic preamp", preamp == null) { automatic ->
                // By hand it starts with what it was, so nothing jumps.
                set(profile.copy(preamp = if (automatic) null else Math.round(EqCurve(profile).preamp * 10) / 10.0 + 0.0))
            }
            if (preamp == null) VolumeNote(profile)
            else NumberSlider(EqNumber.Preamp, preamp, onChange = { onShow(profile.copy(preamp = it)) }, onDone = onDone)
        }
        profile.bands.forEachIndexed { i, band ->
            FilterCard(
                band, open == i, onOpen = { onOpen(if (open == i) -1 else i) }, onRemove = { onOpen(-1); set(profile.copy(bands = profile.bands.filterIndexed { n, _ -> n != i })) },
                onShow = { onShow(profile.copy(bands = profile.bands.with(i, it))) }, onDone = onDone,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(
                { onOpen(profile.bands.size); set(profile.copy(bands = profile.bands + EqBand(EqBandType.PEAK, 1000.0, 0.0, 1.0))) },
                enabled = profile.bands.size < EqProfile.MAX_BANDS,
            ) { Text("Add filter") }
            TextButton(onImport) { Text("Import ParametricEQ.txt") }
        }
    }
}

/** One filter: a line with its numbers, and when it's [open] the controls to change them. */
@Composable
private fun FilterCard(band: EqBand, open: Boolean, onOpen: () -> Unit, onRemove: () -> Unit, onShow: (EqBand) -> Unit, onDone: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "Close" else "Change", onClick = onOpen).padding(horizontal = Dimens.Gutter, vertical = Dimens.Gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(bandTypes.first { it.first == band.type }.second, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${EqNumber.Frequency.text(band.hz)}  ·  ${EqNumber.Gain.text(band.db)}  ·  Q ${plainNumber(band.q)}",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (open) Column(Modifier.padding(horizontal = Dimens.Gutter).padding(bottom = Dimens.Inner)) {
            ChipChoice(bandTypes, band.type, { onShow(band.copy(type = it)); onDone() })
            NumberSlider(EqNumber.Frequency, band.hz, { onShow(band.copy(hz = it)) }, onDone)
            NumberSlider(EqNumber.Gain, band.db, { onShow(band.copy(db = it)) }, onDone)
            NumberSlider(EqNumber.Q, band.q, { onShow(band.copy(q = it)) }, onDone)
            TextButton(onRemove, Modifier.align(Alignment.End)) { Text("Remove filter") }
        }
    }
}
