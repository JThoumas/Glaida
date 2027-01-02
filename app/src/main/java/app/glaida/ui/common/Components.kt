package app.glaida.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import app.glaida.GlaidaApp
import app.glaida.R
import app.glaida.data.Pref
import app.glaida.data.Settings
import app.glaida.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** These choices with their names in the user's language, for [ChoiceRow] and [ChipChoice]. */
@Composable
fun <T> List<Pair<T, Int>>.named(): List<Pair<T, String>> = map { (value, name) -> value to stringResource(name) }

/** For fields that take a link. Autocorrect can turn one link into another, such as youtu.be into YouTube.be. */
val LinkKeyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri)

class SettingsState(
    val snapshot: Settings,
    private val scope: CoroutineScope,
    private val repo: SettingsRepository,
) {
    operator fun <T> get(p: Pref<T>): T = snapshot[p]
    fun <T> set(p: Pref<T>, v: T) { scope.launch { repo.set(p, v) } }
}

val LocalSettingsState = staticCompositionLocalOf<SettingsState> { error("SettingsState not provided") }
val LocalApp = staticCompositionLocalOf<GlaidaApp> { error("App not provided") }

/** A small coloured label above a group, lined up with the text inside the card below it. The action moves below a long label. */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, action: @Composable (() -> Unit)? = null) {
    FlowRow(
        modifier.fillMaxWidth().heightIn(min = 32.dp).padding(start = Dimens.RowInset),
        horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.Center,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        if (action != null) Row(verticalAlignment = Alignment.CenterVertically) { action() }
    }
}

/** A rounded card for free-form content, padded so it lines up with [GroupCard] rows. */
@Composable
fun ContentCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = CardDefaults.cardColors(containerColor = containerColor)
    val inner: @Composable ColumnScope.() -> Unit = {
        Column(
            Modifier.padding(horizontal = Dimens.RowInset, vertical = Dimens.Gutter),
            verticalArrangement = Arrangement.spacedBy(Dimens.Inner), content = content,
        )
    }
    if (onClick != null) {
        Card(onClick, modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, colors = colors, content = inner)
    } else {
        Card(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, colors = colors, content = inner)
    }
}

/** What a list shows when it has nothing in it. */
@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(
        modifier.fillMaxWidth().padding(vertical = Dimens.Gutter),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap),
    ) {
        if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A titled group of rows on a rounded surface. */
@Composable
fun GroupCard(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
        if (title != null) SectionHeader(title)
        Card(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) { Column(Modifier.padding(vertical = Dimens.Inner), content = content) }
    }
}

/** With [enabled] false the row is greyed out and can't be tapped. The [trailing] content has to do the same itself. */
@Composable
fun RowScaffold(
    title: String, summary: String? = null, modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null, enabled: Boolean = true, trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(enabled, onClick = onClick) else Modifier)
            .padding(horizontal = Dimens.RowInset, vertical = Dimens.Gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = LocalContentColor.current.enabledIf(enabled))
            if (summary != null) Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant.enabledIf(enabled))
        }
        if (trailing != null) { Spacer(Modifier.width(Dimens.Gap)); trailing() }
    }
}

/** This color, or how Material fades it on something that's off. */
internal fun Color.enabledIf(enabled: Boolean) = if (enabled) this else copy(alpha = 0.38f)

@Composable
fun SwitchRow(title: String, pref: Pref<Boolean>, summary: String? = null, enabled: Boolean = true) {
    val st = LocalSettingsState.current
    RowScaffold(title, summary, onClick = { st.set(pref, !st[pref]) }, enabled = enabled) {
        Switch(checked = st[pref], onCheckedChange = { st.set(pref, it) }, enabled = enabled)
    }
}

/** Row that opens a menu of fixed choices. The [description] goes below the current choice. */
@Composable
fun ChoiceRow(
    title: String, pref: Pref<String>, options: List<Pair<String, String>>, summary: String? = null,
    enabled: Boolean = true, description: String? = null,
) {
    val st = LocalSettingsState.current
    ChoiceRow(title, st[pref], { st.set(pref, it) }, options, summary, enabled, description)
}

/** The same for a choice that isn't one of the app's own settings. */
@Composable
fun ChoiceRow(
    title: String, value: String, onChoose: (String) -> Unit, options: List<Pair<String, String>>, summary: String? = null,
    enabled: Boolean = true, description: String? = null,
) {
    var open by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.first == value }?.second ?: value
    RowScaffold(title, listOfNotNull(summary ?: current, description).joinToString("\n"), onClick = { open = true }, enabled = enabled) {
        androidx.compose.foundation.layout.Box {
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.enabledIf(enabled))
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (choice, label) ->
                    DropdownMenuItem(text = { Text(label) }, onClick = { open = false; onChoose(choice) })
                }
            }
        }
    }
}

/** Row that opens a text field. */
@Composable
fun TextPrefRow(
    title: String, pref: Pref<String>, summary: String? = null, hint: String = "", enabled: Boolean = true,
) {
    val st = LocalSettingsState.current
    var open by remember { mutableStateOf(false) }
    RowScaffold(
        title, summary ?: st[pref].ifBlank { stringResource(R.string.not_set) }, onClick = { open = true }, enabled = enabled,
    )
    if (open) {
        var text by remember { mutableStateOf(st[pref]) }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, singleLine = true,
                    placeholder = { if (hint.isNotEmpty()) Text(hint) },
                )
            },
            confirmButton = { TextButton({ st.set(pref, text.trim()); open = false }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton({ open = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
fun NavRow(title: String, summary: String?, icon: ImageVector, onClick: () -> Unit) {
    RowScaffold(title, summary, onClick = onClick) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
    }
}

/**
 * A page with its title bar. Top-level tabs ([onBack] null) get a small bar that sits right under the status
 * bar; pages you drill into get a medium bar that collapses as you scroll. The root scaffold already pads for
 * the navigation bar, so this one adds no insets of its own.
 */
@Composable
fun PageScaffold(title: String, onBack: (() -> Unit)?, actions: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    PageFrame(title, onBack, actions) { pad ->
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState())
                .padding(horizontal = Dimens.Gutter, vertical = Dimens.Inner),
            verticalArrangement = Arrangement.spacedBy(Dimens.Gap),
        ) {
            content()
            Spacer(Modifier.height(Dimens.Gutter))
        }
    }
}

/**
 * [PageScaffold] for content that scrolls by itself, such as a lazy list. A [selection] takes over the title bar, which is
 * always a small one when it's [compact].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageFrame(
    title: String, onBack: (() -> Unit)?, actions: @Composable () -> Unit = {}, selection: SelectionBar? = null, compact: Boolean = onBack == null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val inner = remember { InnerLists() }
    val canScroll = remember(inner) { { !inner.scrolling } }
    val scroll = if (compact) TopAppBarDefaults.pinnedScrollBehavior(canScroll = canScroll)
    else TopAppBarDefaults.exitUntilCollapsedScrollBehavior(canScroll = canScroll)
    val text = @Composable { Text(selection?.let { pluralStringResource(R.plurals.selected, it.count, it.count) } ?: title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    val navigation = @Composable {
        if (selection != null) IconButton(selection.onClose) { Icon(Icons.Rounded.Close, stringResource(R.string.stop_selecting)) }
        else if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
    }
    val buttons: @Composable RowScope.() -> Unit = { if (selection != null) SelectionActions(selection) else actions() }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        // In landscape the phone's buttons can be at the side. The app's own bars take care of the bottom.
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
        topBar = {
            // The same bar with and without a selection, so the list doesn't jump under the finger.
            if (compact) TopAppBar(text, navigationIcon = navigation, actions = buttons, scrollBehavior = scroll)
            else MediumTopAppBar(text, navigationIcon = navigation, actions = buttons, scrollBehavior = scroll)
        },
        bottomBar = { selection?.panel?.invoke() },
    ) { pad -> CompositionLocalProvider(LocalInnerLists provides inner) { content(pad) } }
}

/** The lists on a page that scroll by themselves. The page's title bar doesn't collapse while one of them moves. */
private class InnerLists {
    private val lists = mutableSetOf<LazyListState>()
    val scrolling get() = lists.any { it.isScrollInProgress && it.overflows }

    fun add(list: LazyListState) { lists += list }
    fun remove(list: LazyListState) { lists -= list }
}

private val LocalInnerLists = staticCompositionLocalOf { InnerLists() }

private val LazyListState.overflows get() = canScrollForward || canScrollBackward

/** For a list inside a page that scrolls too: at its top and bottom, the page stays where it is. A list that fits lets the page scroll. */
@Composable
fun Modifier.scrollsAlone(list: LazyListState): Modifier {
    val lists = LocalInnerLists.current
    DisposableEffect(lists, list) {
        lists.add(list)
        onDispose { lists.remove(list) }
    }
    return nestedScroll(remember(list) { keepLeftovers { list.overflows } })
}

/** Uses up what a list leaves over of a drag or a flick, so nothing around it moves. */
internal fun keepLeftovers(active: () -> Boolean) = object : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
        if (active()) available else Offset.Zero

    override suspend fun onPostFling(consumed: Velocity, available: Velocity) = if (active()) available else Velocity.Zero
}

/**
 * A [TextButton] whose text lines up with the lines above and below it. Its background reaches past them on both sides. Without that
 * room, its round corners would cut off letters.
 */
@Composable
fun LineButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    TextButton(
        onClick,
        Modifier.layout { measurable, constraints ->
            val side = LINE_BUTTON_SIDE.roundToPx()
            val button = measurable.measure(constraints.offset(horizontal = 2 * side))
            layout(constraints.constrainWidth(button.width - 2 * side), button.height) { button.placeRelative(-side, 0) }
        },
        enabled, contentPadding = PaddingValues(horizontal = LINE_BUTTON_SIDE, vertical = Dimens.Inner),
    ) { Text(text) }
}

private val LINE_BUTTON_SIDE = 12.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ChipChoice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(Dimens.Inner), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { (v, label) ->
            FilterChip(selected = v == selected, onClick = { onSelect(v) }, label = { Text(label) })
        }
    }
}

/** [ChipChoice] with a title, for a sheet. */
@Composable
fun <T> ChipSection(title: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        ChipChoice(options, selected, onSelect)
    }
}

/** A switch in a sheet. The row takes the tap, so for a screen reader it's one thing. */
@Composable
fun SwitchLine(label: String, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, enabled, Role.Switch, onValueChange = onChange),
        Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = LocalContentColor.current.enabledIf(enabled))
        Switch(on, onCheckedChange = null, Modifier.padding(vertical = Dimens.Inner), enabled = enabled)
    }
}

fun formatDuration(sec: Long): String {
    if (sec <= 0) return ""
    val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
