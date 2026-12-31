package app.glaida.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.glaida.data.Storage
import app.glaida.data.StorageUse
import app.glaida.data.StorageUse.Part
import app.glaida.data.clearCaches
import app.glaida.data.db.Destination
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

private fun name(part: Part) = when (part) {
    Part.Songs -> "Songs"
    Part.Videos -> "Videos"
    Part.Engine -> "App and download engine"
    Part.Covers -> "Covers and waveforms"
    Part.Pictures -> "Online pictures"
    Part.EngineCache -> "Download engine cache"
    Part.Unfinished -> "Unfinished downloads"
    Part.Update -> "App update"
    Part.AppData -> "App data"
}

/** What clearing a cache means. */
private fun about(part: Part) = when (part) {
    Part.Covers -> "Made again when needed"
    Part.Pictures -> "Loaded again when needed"
    Part.EngineCache -> "Speeds up YouTube downloads"
    Part.Unfinished -> "Lets failed downloads continue"
    Part.Update -> "The downloaded new version"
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

private fun sizeText(bytes: Long) = if (bytes <= 0) "0 B" else Storage.humanSize(bytes)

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
            if (!all) Toast.makeText(app, "Not everything could be cleared", Toast.LENGTH_SHORT).show()
        }
    }
    /** Why [part] can't be cleared now. */
    fun inUse(part: Part): String? = when (part) {
        Part.EngineCache, Part.Unfinished -> "In use while downloading".takeIf { downloading }
        Part.Update -> "Downloading".takeIf { updating }
        else -> null
    }

    UseCard(use)
    GroupCard("Your folders") {
        if (!access.granted) RowScaffold(StorageAccess.title, "Needed to see how large your folders are", onClick = access.request) { Chevron() }
        else FolderRows(folders.orEmpty(), use, onOpenFolder)
    }
    GroupCard("Caches") {
        val caches = Part.entries.filter { it.isCache }
        caches.forEach { part ->
            ClearRow(name(part), inUse(part) ?: about(part), use?.get(part), enabled = !clearing && inUse(part) == null) {
                if (part == Part.Unfinished) asking = listOf(part) else clear(listOf(part))
            }
        }
        val free = caches.filter { inUse(it) == null }
        ClearRow("All caches", if (free.size < caches.size) "Except those in use" else null, use?.let { u -> free.sumOf { u[it] } }, enabled = !clearing) { asking = free }
    }
    GroupCard {
        RowScaffold(
            "Open Android app storage", "Clearing data there also deletes settings and history",
            onClick = { runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))) } },
        ) { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }

    asking?.let { parts ->
        val unfinished = Part.Unfinished in parts && (use?.get(Part.Unfinished) ?: 0) > 0
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text(if (parts.size == 1) "Clear unfinished downloads?" else "Clear all caches?") },
            text = { Text((if (unfinished) "Failed and canceled downloads start over when you retry them. " else "") + "Your songs and videos stay.") },
            confirmButton = { TextButton({ asking = null; clear(parts) }) { Text("Clear") } },
            dismissButton = { TextButton({ asking = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Chevron() = Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun FolderRows(folders: List<Destination>, use: StorageUse.Use?, onOpen: (Long) -> Unit) {
    if (folders.isEmpty()) RowScaffold("No folders yet", "Add one in the Folders tab")
    folders.sortedByDescending { use?.folders?.get(it.id) ?: 0L }.forEach { f ->
        val size = use?.folders?.get(f.id)?.let(::sizeText) ?: "…"
        RowScaffold(f.name, "$size · ${Storage.display(f.path)}", onClick = { onOpen(f.id) }) { Chevron() }
    }
}

/** [bytes] is null while it's being measured. */
@Composable
private fun ClearRow(title: String, summary: String?, bytes: Long?, enabled: Boolean, onClear: () -> Unit) {
    RowScaffold(title, summary) {
        TextButton(onClear, enabled = enabled && (bytes ?: 0) > 0) { Text(if (bytes == null) "…" else "Clear (${sizeText(bytes)})") }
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
                use?.let { "${sizeText(it.free)} free on this phone" } ?: "Measuring",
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
                            Text(name(part), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface.enabledIf(there))
                            Text(
                                bytes?.let(::sizeText) ?: "…",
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
