package app.glaida.ui.common

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.glaida.R

/** What's selected in a list, by key. A long press selects the first item, and it's over when none is left. */
@Stable
class Selection<K : Any>(initial: Collection<K> = emptyList()) {
    var keys by mutableStateOf(initial.toSet())
        private set

    val active: Boolean get() = keys.isNotEmpty()

    /** The item under a long press, what was selected [before] it, and the item the finger went [to]. */
    private class Hold<K>(val key: K, var before: Set<K>, var to: K = key)
    private var hold: Hold<K>? = null
    val held: Boolean get() = hold != null

    operator fun contains(key: K) = key in keys
    fun toggle(key: K) { keys = if (key in keys) keys - key else keys + key }
    fun clear() { release(); keys = emptySet() }

    /** A long press on [key]. Until it's [release]d, [dragTo] does the same to the items up to another one. */
    fun hold(key: K) { hold = Hold(key, keys); toggle(key) }
    fun release() { hold = null }

    /** Selects from the held item to [key] in the list of [shown], or deselects them if the long press did that. Others are as they were before. */
    fun dragTo(key: K, shown: List<K>) {
        val h = hold ?: return
        if (key == h.to) return
        val a = shown.indexOf(h.key)
        val b = shown.indexOf(key)
        if (a < 0 || b < 0) return
        h.to = key
        val range = shown.subList(minOf(a, b), maxOf(a, b) + 1).toSet()
        keys = if (h.key in h.before) h.before - range else h.before + range
    }

    /** Selects all of [shown], or nothing when they all were already. */
    fun toggleAll(shown: Collection<K>) { release(); keys = if (keys.containsAll(shown)) emptySet() else shown.toSet() }

    /** Drops what isn't in [shown], so nothing is ever deleted that isn't on the screen's list. */
    fun keep(shown: Collection<K>) {
        val all = shown.toSet()
        keys = keys intersect all
        hold?.let { it.before = it.before intersect all }
    }
}

/** Keeps the selection when the phone is turned. [K] has to be something a Bundle can hold. */
@Composable
fun <K : Any> rememberSelection(): Selection<K> =
    rememberSaveable(saver = listSaver<Selection<K>, K>(save = { it.keys.toList() }, restore = { Selection(it) })) { Selection() }

/** Replaces a page's title and buttons while something is selected. The [panel] is for more actions, at the bottom. */
class SelectionBar(
    val count: Int, val onAll: () -> Unit, val onClose: () -> Unit, val panel: (@Composable () -> Unit)? = null, val actions: @Composable () -> Unit,
)

/** The bar for this selection in a list of [shown], null while it's loading, or null when nothing is selected. Back ends it. */
@Composable
fun <K : Any> Selection<K>.bar(shown: List<K>?, panel: (@Composable () -> Unit)? = null, actions: @Composable () -> Unit = {}): SelectionBar? {
    LaunchedEffect(shown) { if (shown != null) keep(shown) }
    BackHandler(active) { clear() }
    return if (active) SelectionBar(keys.size, onAll = { toggleAll(shown.orEmpty()) }, onClose = ::clear, panel, actions) else null
}

/** The buttons of a [SelectionBar], with Select all in front. */
@Composable
internal fun SelectionActions(bar: SelectionBar) {
    IconButton(bar.onAll) { Icon(Icons.Rounded.SelectAll, stringResource(R.string.select_all)) }
    bar.actions()
}

/** Opens an item with a tap and selects it with a long press. While there's a selection, a tap adds or removes it. */
@Composable
fun <K : Any> Modifier.selectable(selection: Selection<K>, key: K, onClick: () -> Unit): Modifier {
    val selecting = selection.active
    val isSelected = key in selection
    val select = stringResource(R.string.select)
    return combinedClickable(
        onClickLabel = if (selecting) (if (isSelected) stringResource(R.string.deselect) else select) else null,
        onLongClickLabel = select,
        onLongClick = { selection.hold(key) },
        onClick = { if (selecting) selection.toggle(key) else onClick() },
    ).semantics { if (selecting) selected = isSelected }
}

/** Puts a check mark over an item's picture while it's selected, or else bars of size [bars] while it's [playing]. */
@Composable
fun SelectionMark(
    selected: Boolean, modifier: Modifier = Modifier, corner: Dp = 8.dp, playing: Boolean = false, bars: Dp = 24.dp, picture: @Composable () -> Unit,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        picture()
        if (selected || playing) Box(
            Modifier.matchParentSize().clip(RoundedCornerShape(corner))
                .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.8f) else Color.Black.copy(alpha = 0.5f)),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.onPrimary)
            else Icon(Icons.Rounded.GraphicEq, null, Modifier.size(bars), tint = Color.White)
        }
    }
}
