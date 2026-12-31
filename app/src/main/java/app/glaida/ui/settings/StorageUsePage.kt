package app.glaida.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.glaida.R
import app.glaida.data.Storage
import app.glaida.data.StorageUse
import app.glaida.data.StorageUse.Part
import app.glaida.data.UiText
import app.glaida.data.clearCaches
import app.glaida.data.db.Destination
import app.glaida.data.string
import app.glaida.ui.common.ContentCard
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.GroupCard
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.RowScaffold
import app.glaida.ui.common.StorageAccess
import app.glaida.ui.common.enabledIf
import app.glaida.ui.common.rememberStorageAccess
import app.glaida.ui.player.LocalPlayer
import app.glaida.update.AppUpdate
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@StringRes
private fun name(part: Part) = when (part) {
    Part.Songs -> R.string.use_songs
    Part.Videos -> R.string.use_videos
    Part.Engine -> R.string.use_engine
    Part.Covers -> R.string.use_covers
    Part.Pictures -> R.string.use_pictures
    Part.EngineCache -> R.string.use_engine_cache
    Part.Unfinished -> R.string.use_unfinished
    Part.Update -> R.string.use_update
    Part.AppData -> R.string.use_app_data
}

/** What clearing a cache means. */
@StringRes
private fun about(part: Part) = when (part) {
    Part.Covers -> R.string.use_covers_text
    Part.Pictures -> R.string.use_pictures_text
    Part.EngineCache -> R.string.use_engine_cache_text
    Part.Unfinished -> R.string.use_unfinished_text
    Part.Update -> R.string.use_update_text
    else -> null
}

/** Neighbors stay apart for color-blind people too, so the order matters. The rest is gray. */
private fun color(part: Part, dark: Boolean) = Color(
    when (part) {
        Part.Songs -> if (dark) 0xFF338CED else 0xFF257DE0
        Part.Videos -> if (dark) 0xFFE76624 else 0xFFF47230
        Part.Engine -> if (dark) 0xFF00A888 else 0xFF00B894
        Part.Covers -> if (dark) 0xFFD28E05 else 0xFFF2A600
        Part.Pictures -> if (dark) 0xFFE24D8B else 0xFFEE7FAC
        Part.EngineCache -> if (dark) 0xFF0AAC23 else 0xFF008A17
        Part.Unfinished -> if (dark) 0xFF9887EF else 0xFF6A4CE2
        Part.Update -> if (dark) 0xFFEB6263 else 0xFFEC4647
        Part.AppData -> if (dark) 0xFF8B8E96 else 0xFF7A7D85
    },
)

@Composable
private fun sizeText(bytes: Long) = (if (bytes <= 0) UiText(R.string.size_b, 0) else Storage.humanSize(bytes)).string()

@OptIn(ExperimentalCoilApi::class)
@Composable
internal fun StorageUsePage(onOpenFolder: (Long) -> Unit) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val player = LocalPlayer.current
    val scope = rememberCoroutineScope()
    val access = rememberStorageAccess()
    val folders by app.db.destinations().observeAll().collectAsState(null)
    val downloading by remember { app.downloads.tasks.map { l -> l.any { it.active } }.distinctUntilChanged() }.collectAsState(false)
    val update by app.updater.state.collectAsState()
    val updating = update is AppUpdate.Downloading
    // The songs in the queue keep their covers.
    val queued by remember { player.state.map { it.count }.distinctUntilChanged() }.collectAsState(0)
    var use by remember { mutableStateOf(StorageUse.last) }
    var changes by remember { mutableIntStateOf(0) }
    var clearing by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf<List<Part>?>(null) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { changes++ }
    LaunchedEffect(folders, access.granted, downloading, updating, queued, changes) {
        val all = folders ?: return@LaunchedEffect
        val pictures = withContext(Dispatchers.IO) { runCatching { app.imageLoader.diskCache?.size }.getOrNull() ?: 0L }
        use = StorageUse.measure(app, all, player.queue, pictures)
    }

    fun clear(parts: List<Part>) {
        clearing = true
        scope.launch {
            val all = app.clearCaches(parts, player.queue)
            clearing = false
            changes++
            if (!all) Toast.makeText(app, UiText(R.string.not_all_cleared).text(app), Toast.LENGTH_SHORT).show()
        }
    }
    /** Why [part] can't be cleared now. */
    fun inUse(part: Part): Int? = when (part) {
        Part.EngineCache, Part.Unfinished -> R.string.in_use_while_downloading.takeIf { downloading }
        Part.Update -> R.string.item_downloading.takeIf { updating }
        else -> null
    }

    UseCard(use)
    GroupCard(stringResource(R.string.your_folders)) {
        if (!access.granted) RowScaffold(stringResource(StorageAccess.title), stringResource(R.string.folders_need_access), onClick = access.request) { Chevron() }
        else FolderRows(folders.orEmpty(), use, onOpenFolder)
    }
    GroupCard(stringResource(R.string.caches)) {
        val caches = Part.entries.filter { it.isCache }
        caches.forEach { part ->
            ClearRow(stringResource(name(part)), (inUse(part) ?: about(part))?.let { stringResource(it) }, use?.get(part), enabled = !clearing && inUse(part) == null) {
                if (part == Part.Unfinished) asking = listOf(part) else clear(listOf(part))
            }
        }
        val free = caches.filter { inUse(it) == null }
        ClearRow(
            stringResource(R.string.all_caches), if (free.size < caches.size) stringResource(R.string.except_in_use) else null,
            use?.let { u -> free.sumOf { u[it] } }, enabled = !clearing,
        ) { asking = free }
    }
    GroupCard {
        RowScaffold(
            stringResource(R.string.open_app_storage), stringResource(R.string.open_app_storage_text),
            onClick = { runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) } },
        ) { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }

    asking?.let { parts ->
        val unfinished = Part.Unfinished in parts && (use?.get(Part.Unfinished) ?: 0) > 0
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text(if (parts.size == 1) stringResource(R.string.clear_unfinished) else stringResource(R.string.clear_all_caches)) },
            text = { Text(stringResource(if (unfinished) R.string.clear_unfinished_text else R.string.clear_caches_text)) },
            confirmButton = { TextButton({ asking = null; clear(parts) }) { Text(stringResource(R.string.clear)) } },
            dismissButton = { TextButton({ asking = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Chevron() = Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun FolderRows(folders: List<Destination>, use: StorageUse.Use?, onOpen: (Long) -> Unit) {
    if (folders.isEmpty()) RowScaffold(stringResource(R.string.no_folders_yet), stringResource(R.string.add_in_folders_tab))
    folders.sortedByDescending { use?.folders?.get(it.id) ?: 0L }.forEach { f ->
        val size = use?.folders?.get(f.id)?.let { sizeText(it) } ?: "…"
        RowScaffold(f.name, "$size · ${Storage.display(f.path).string()}", onClick = { onOpen(f.id) }) { Chevron() }
    }
}

/** [bytes] is null while it's being measured. */
@Composable
private fun ClearRow(title: String, summary: String?, bytes: Long?, enabled: Boolean, onClear: () -> Unit) {
    RowScaffold(title, summary) {
        TextButton(onClear, enabled = enabled && (bytes ?: 0) > 0) { Text(if (bytes == null) "…" else stringResource(R.string.clear_size, sizeText(bytes))) }
    }
}

/** The total, and a bar with all parts next to their names and sizes. */
@Composable
private fun UseCard(use: StorageUse.Use?) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    ContentCard {
        Column(Modifier.fillMaxWidth().padding(bottom = Dimens.Inner), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(use?.let { sizeText(it.total) } ?: "…", style = MaterialTheme.typography.displaySmall)
            Text(
                use?.let { stringResource(R.string.free_on_this_phone, sizeText(it.free)) } ?: stringResource(R.string.measuring),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Dimens.RowInset)) {
            val empty = MaterialTheme.colorScheme.surfaceContainerHighest
            // The names and sizes next to it say the same to a screen reader.
            Canvas(Modifier.width(36.dp).fillMaxHeight().clip(CircleShape)) {
                val parts = Part.entries.filter { (use?.get(it) ?: 0) > 0 }
                if (parts.isEmpty()) drawRect(empty)
                val gap = 2.dp.toPx()
                var top = 0f
                barHeights(parts.map { use!![it] }, size.height - gap * (parts.size - 1), 4.dp.toPx()).forEachIndexed { i, h ->
                    drawRect(color(parts[i], dark), Offset(0f, top), Size(size.width, h))
                    top += h + gap
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Dimens.Inner)) {
                Part.entries.forEach { part ->
                    val bytes = use?.get(part)
                    val there = bytes == null || bytes > 0
                    Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(color(part, dark).enabledIf(there)))
                        Column(Modifier.padding(start = Dimens.Gap)) {
                            Text(stringResource(name(part)), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface.enabledIf(there))
                            Text(
                                bytes?.let { sizeText(it) } ?: "…",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant.enabledIf(there),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Shares [height] out by the size of the [parts], none of which is 0. Each gets at least [min], so a small one can be seen too. */
internal fun barHeights(parts: List<Long>, height: Float, min: Float): List<Float> {
    if (parts.isEmpty()) return emptyList()
    if (height <= min * parts.size) return parts.map { height / parts.size }
    val small = hashSetOf<Int>()
    while (true) {
        val left = height - min * small.size
        val sum = parts.filterIndexed { i, _ -> i !in small }.sumOf { it.toDouble() }
        fun share(i: Int) = (parts[i] / sum * left).toFloat()
        val more = parts.indices.filter { it !in small && share(it) < min }
        if (more.isEmpty()) return parts.indices.map { if (it in small) min else share(it) }
        small += more
    }
}
