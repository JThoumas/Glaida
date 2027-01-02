package app.glaida.ui.player

import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.glaida.R
import app.glaida.data.P
import app.glaida.data.UiText
import app.glaida.data.db.EqPreset
import app.glaida.data.string
import app.glaida.player.eq.EqBand
import app.glaida.player.eq.EqBandType
import app.glaida.player.eq.EqCurve
import app.glaida.player.eq.EqProfile
import app.glaida.player.eq.EqSetup
import app.glaida.player.eq.ParametricEqFile
import app.glaida.player.eq.SimpleEq
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.LocalSettingsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val bandTypes = listOf(EqBandType.PEAK to R.string.eq_peak, EqBandType.LOW_SHELF to R.string.eq_low_shelf, EqBandType.HIGH_SHELF to R.string.eq_high_shelf)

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
    var saving by rememberSaveable { mutableStateOf(false) }

    fun save(new: EqSetup, turnOn: Boolean = true) {
        // It would undo this change too.
        snackbar.currentSnackbarData?.dismiss()
        setup = new
        st.set(P.eqSetup, new.encode())
        if (turnOn && !on) st.set(P.eqOn, true)
    }

    /** For changing everything on a tab at once. Can be undone if that would lose something that isn't saved. */
    fun replace(new: EqSetup, message: UiText? = null) {
        val old = setup
        val before = old.copy(advanced = new.advanced)
        val lost = before.profile != new.profile && before.presetName(saved.orEmpty()) == null
        save(new)
        if (lost) scope.launch { if (snackbar.showSnackbar((message ?: UiText(R.string.eq_replaced)).text(ctx), UiText(R.string.undo).text(ctx), duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) save(old) }
        else if (message != null) scope.launch { snackbar.showSnackbar(message.text(ctx)) }
    }

    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val result = read(ctx, uri)
            if (result == null) snackbar.showSnackbar(UiText(R.string.eq_no_filters).text(ctx))
            else replace(
                setup.copy(advanced = true, own = result.profile),
                UiText.joined(
                    UiText.count(R.plurals.eq_imported, result.profile.bands.size),
                    if (result.skipped > 0) UiText.count(R.plurals.eq_not_supported, result.skipped) else null, separator = ", ",
                ),
            )
        }
    }

    val title = stringResource(R.string.page_equalizer)
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    { Text(title) },
                    navigationIcon = { IconButton(onDismiss) { Icon(Icons.Rounded.Close, stringResource(R.string.close)) } },
                    actions = { Switch(on, { st.set(P.eqOn, it) }, Modifier.padding(end = Dimens.Gutter).semantics { contentDescription = title }) },
                )
            },
            // Above the button for presets.
            snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = if (landscape) 0.dp else 84.dp)) },
        ) { pad ->
            val tabs = @Composable {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(R.string.eq_graphic, R.string.eq_parametric).forEachIndexed { i, name ->
                        val advanced = i == 1
                        SegmentedButton(setup.advanced == advanced, { save(setup.copy(advanced = advanced), turnOn = false) }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(stringResource(name)) }
                    }
                }
            }
            val controls = @Composable { modifier: Modifier ->
                Row(modifier.fillMaxWidth(), Arrangement.spacedBy(Dimens.Inner)) {
                    PreampBar(setup.profile, on, onShow = { setup = setup.with(it) }, onDone = { save(setup) })
                    if (setup.advanced) Filters(
                        setup.own, on, onShow = { setup = setup.copy(own = it) }, onDone = { save(setup) },
                        onRemove = { i ->
                            val old = setup
                            save(setup.copy(own = setup.own.copy(bands = setup.own.bands.filterIndexed { n, _ -> n != i })))
                            scope.launch { if (snackbar.showSnackbar(UiText(R.string.eq_filter_removed).text(ctx), UiText(R.string.undo).text(ctx), duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) save(old) }
                        },
                    ) else Sliders(setup.simple, on, onShow = { setup = setup.copy(simple = it) }, onDone = { save(setup) })
                }
            }
            val graph = @Composable { EqGraph(setup.profile, on, eachBand = setup.advanced, Modifier.fillMaxWidth().padding(top = Dimens.Gap).height(120.dp)) }
            val presets = @Composable {
                PresetLine(
                    setup, saved, onChoose = { choosing = true }, onSave = { saving = true },
                    onReset = { replace(setup.with(EqSetup.builtIn(setup.advanced).first().second)) }, onCopy = { replace(setup.copyToAdvanced()) },
                    onImport = { picker.launch(arrayOf("text/*", "application/octet-stream")) },
                )
            }
            // Two knobs and their numbers have to fit.
            val lowest = 330.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            // On its side, the height is what's short.
            if (landscape) Row(
                Modifier.fillMaxSize().padding(pad).padding(horizontal = Dimens.Gutter), horizontalArrangement = Arrangement.spacedBy(Dimens.Gutter),
            ) {
                Column(Modifier.weight(2f).fillMaxHeight().verticalScroll(rememberScrollState())) { tabs(); graph(); presets() }
                BoxWithConstraints(Modifier.weight(3f).fillMaxHeight()) {
                    val height = max(maxHeight, lowest)
                    Column(Modifier.verticalScroll(rememberScrollState())) { controls(Modifier.height(height)) }
                }
            } else BoxWithConstraints(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.TopCenter) {
                val small = maxHeight < lowest + 270.dp
                Column(Modifier.widthIn(max = 640.dp).fillMaxSize().then(if (small) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(horizontal = Dimens.Gutter)) {
                    tabs()
                    graph()
                    controls(Modifier.padding(top = Dimens.Gutter).then(if (small) Modifier.height(lowest) else Modifier.weight(1f)))
                    presets()
                }
            }
        }
        if (saving) SavePresetDialog(setup, saved.orEmpty(), onDismiss = { saving = false })
        if (choosing) EqPresetPage(
            setup, saved.orEmpty(), onDismiss = { choosing = false }, onSelect = { choosing = false; replace(setup.with(it)) },
            onHeadphone = { headphone, preset ->
                choosing = false
                scope.launch { replace(withContext(Dispatchers.Default) { setup.with(headphone, preset) }) }
            },
        )
    }
}

private suspend fun read(ctx: Context, uri: Uri): ParametricEqFile.Result? = withContext(Dispatchers.IO) {
    runCatching { ctx.contentResolver.openInputStream(uri)?.use(ParametricEqFile::read) }.getOrNull()
}

/** The current preset, which opens the list of them, and what else can be done with the settings. */
@Composable
private fun PresetLine(setup: EqSetup, saved: List<EqPreset>?, onChoose: () -> Unit, onSave: () -> Unit, onReset: () -> Unit, onCopy: () -> Unit, onImport: () -> Unit) {
    val heard = setup.heardHeadphone
    // Empty for the moment until the saved ones are read, instead of a wrong name.
    val name = if (saved == null) "" else (setup.presetName(saved) ?: UiText(R.string.preset_custom)).string()
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = Dimens.Gap), verticalAlignment = Alignment.CenterVertically) {
        Surface(onChoose, Modifier.weight(1f), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(Modifier.padding(horizontal = Dimens.Gutter, vertical = Dimens.Gap), Arrangement.spacedBy(Dimens.Gap), Alignment.CenterVertically) {
                Icon(Icons.Rounded.Headphones, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                    Text(
                        // The sliders only come close to a preset for headphones.
                        if (heard == null) stringResource(R.string.presets_and_headphones) else stringResource(if (setup.advanced) R.string.preset_by else R.string.preset_based_on, "${heard.author} · ${heard.details}"),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(Icons.Rounded.UnfoldMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val unsaved = saved != null && (setup.presetName(saved) == null || heard != null && heard == setup.unsavedHeadphone(saved))
        IconButton(onSave, enabled = unsaved) { Icon(Icons.Rounded.Save, stringResource(R.string.save_as_preset)) }
        Box {
            IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more)) }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text(stringResource(R.string.reset)) }, { menu = false; onReset() })
                if (!setup.advanced) DropdownMenuItem({ Text(stringResource(R.string.eq_copy_to_parametric)) }, { menu = false; onCopy() }, enabled = setup.simple != SimpleEq.FLAT)
                DropdownMenuItem({ Text(stringResource(R.string.eq_import)) }, { menu = false; onImport() })
            }
        }
    }
}

/** The volume before the filters. Until it's moved, it's lowered just enough for boosts not to distort. */
@Composable
private fun PreampBar(profile: EqProfile, on: Boolean, onShow: (EqProfile) -> Unit, onDone: () -> Unit) {
    var typing by rememberSaveable { mutableStateOf(false) }
    val automatic = profile.preamp == null
    // Without a minus in front of zero.
    val value = remember(profile) { Math.round(EqCurve(profile).preamp * 10) / 10.0 + 0.0 }
    GainBar(
        stringResource(R.string.eq_preamp), stringResource(R.string.eq_preamp), value, 24.0, on, Modifier.width(56.dp).fillMaxHeight(), note = if (automatic) stringResource(R.string.eq_auto) else null,
        color = MaterialTheme.colorScheme.tertiary, onType = { typing = true }, onChange = { onShow(profile.copy(preamp = it)) }, onDone = onDone,
    )
    if (typing) NumberDialog(
        EqNumber.Preamp, value, onAutomatic = if (automatic) null else ({ typing = false; onShow(profile.copy(preamp = null)); onDone() }),
        onDismiss = { typing = false },
    ) { typing = false; onShow(profile.copy(preamp = it)); onDone() }
}

@Composable
private fun Sliders(profile: EqProfile, on: Boolean, onShow: (EqProfile) -> Unit, onDone: () -> Unit) {
    var typing by rememberSaveable { mutableIntStateOf(-1) }
    fun with(i: Int, db: Double) = profile.copy(bands = profile.bands.with(i, profile.bands[i].copy(db = db)))
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Wide enough for the numbers. What doesn't fit can be scrolled to.
        val wide = max(maxWidth / profile.bands.size, 31.dp * LocalDensity.current.fontScale)
        Row(Modifier.fillMaxHeight().horizontalScroll(rememberScrollState())) {
            profile.bands.forEachIndexed { i, band ->
                val label = SimpleEq.LABELS[i]
                GainBar(
                    label, if (label.endsWith("k")) stringResource(R.string.eq_kilohertz, label.dropLast(1)) else stringResource(R.string.eq_hertz, label), band.db, SimpleEq.MAX_DB, on, Modifier.width(wide).fillMaxHeight(),
                    onType = { typing = i }, onChange = { onShow(with(i, it)) }, onDone = onDone,
                )
            }
        }
    }
    if (typing >= 0) NumberDialog(
        EqNumber.Gain, profile.bands[typing].db, stringResource(R.string.eq_gain_at, SimpleEq.LABELS[typing]), -SimpleEq.MAX_DB..SimpleEq.MAX_DB, onDismiss = { typing = -1 },
    ) { onShow(with(typing, SimpleEq.snap(it))); typing = -1; onDone() }
}

private fun <T> List<T>.with(index: Int, item: T) = mapIndexed { i, old -> if (i == index) item else old }

/** One card for each filter, to swipe through, and at the end one to add another. */
@Composable
private fun Filters(profile: EqProfile, on: Boolean, onShow: (EqProfile) -> Unit, onDone: () -> Unit, onRemove: (Int) -> Unit) {
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LazyRow(Modifier.fillMaxSize(), state, horizontalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
        itemsIndexed(profile.bands) { i, band ->
            FilterCard(band, bandColor(i), on, onRemove = { onRemove(i) }, onShow = { onShow(profile.copy(bands = profile.bands.with(i, it))) }, onDone = onDone)
        }
        if (profile.bands.size < EqProfile.MAX_BANDS) item {
            Surface(
                {
                    onShow(profile.copy(bands = profile.bands + EqBand(EqBandType.PEAK, 1000.0, 0.0, 1.0))); onDone()
                    scope.launch { state.animateScrollToItem(profile.bands.size) }
                },
                Modifier.width(120.dp).fillMaxHeight(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.eq_add_filter), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

/** One filter: its kind, a bar for the gain, and knobs for the frequency and the width. In the [color] that it has in the graph. */
@Composable
private fun FilterCard(band: EqBand, color: Color, on: Boolean, onRemove: () -> Unit, onShow: (EqBand) -> Unit, onDone: () -> Unit) {
    var kinds by remember { mutableStateOf(false) }
    var typing by rememberSaveable { mutableStateOf(false) }
    Surface(
        Modifier.width(212.dp).fillMaxHeight(), shape = MaterialTheme.shapes.large,
        color = color.copy(alpha = 0.14f).compositeOver(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(start = Dimens.Inner, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    TextButton({ kinds = true }) {
                        SmallCurve(shape(band.type), Modifier.size(32.dp, 20.dp), color)
                        Text(stringResource(bandTypes.first { it.first == band.type }.second), Modifier.padding(start = Dimens.Inner), maxLines = 1)
                    }
                    DropdownMenu(kinds, { kinds = false }) {
                        bandTypes.forEach { (type, name) ->
                            DropdownMenuItem(
                                { Text(stringResource(name)) }, { kinds = false; onShow(band.copy(type = type)); onDone() },
                                leadingIcon = { SmallCurve(shape(type), Modifier.size(32.dp, 20.dp), color) },
                            )
                        }
                    }
                }
                IconButton(onRemove) { Icon(Icons.Rounded.Close, stringResource(R.string.eq_remove_filter), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Row(Modifier.weight(1f)) {
                GainBar(
                    stringResource(R.string.eq_gain), stringResource(R.string.eq_gain), band.db, 24.0, on, Modifier.width(56.dp).fillMaxHeight(), color = color,
                    onType = { typing = true }, onChange = { onShow(band.copy(db = it)) }, onDone = onDone,
                )
                Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.SpaceEvenly, Alignment.CenterHorizontally) {
                    Knob(EqNumber.Frequency, band.hz, color, on, onChange = { onShow(band.copy(hz = it)) }, onDone = onDone)
                    Knob(EqNumber.Q, band.q, color, on, onChange = { onShow(band.copy(q = it)) }, onDone = onDone)
                }
            }
        }
    }
    if (typing) NumberDialog(EqNumber.Gain, band.db, onDismiss = { typing = false }) { typing = false; onShow(band.copy(db = it)); onDone() }
}

/** An example of a kind of filter, for its picture. */
private fun shape(type: EqBandType) = EqProfile(listOf(EqBand(type, 632.0, 9.0, 0.7)))
