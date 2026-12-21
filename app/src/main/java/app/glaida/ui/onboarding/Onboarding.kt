package app.glaida.ui.onboarding

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.glaida.R
import app.glaida.data.Folders
import app.glaida.data.P
import app.glaida.data.Storage
import app.glaida.data.db.Destination
import app.glaida.ui.common.ChipChoice
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.common.StorageAccess
import app.glaida.ui.common.rememberStorageAccess
import app.glaida.ui.folders.starterFolders
import kotlinx.coroutines.launch

@Composable
fun Onboarding(onDone: () -> Unit) {
    val app = LocalApp.current
    val st = LocalSettingsState.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableIntStateOf(0) }
    val storage = rememberStorageAccess()
    val access = storage.granted
    var notif by remember { mutableStateOf(Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) }
    var battery by remember { mutableStateOf(ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)) }
    val picked = remember { mutableStateListOf("Music", "Podcasts", "Movies") }
    // Folders you already keep media in, added with the system picker on the last step (D7).
    val own = remember { mutableStateListOf<Destination>() }
    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val p = uri?.let { Storage.treeUriToPath(it) }
        when {
            uri == null -> Unit
            p == null -> android.widget.Toast.makeText(ctx, "Pick a folder on internal storage or an SD card", android.widget.Toast.LENGTH_SHORT).show()
            own.none { it.path == p } -> own += Destination(name = p.substringAfterLast('/').ifBlank { "Folder" }, path = p, kind = "any")
        }
    }
    val lastStep = 3

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        battery = ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notif = it }

    // Surface, not Modifier.background: it also sets LocalContentColor, so uncolored Text is onSurface (not black).
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(Dimens.Gutter)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    repeat(lastStep + 1) { i ->
                        Box(
                            Modifier.padding(4.dp).size(if (i == step) 24.dp else 8.dp, 8.dp).clip(CircleShape)
                                .background(if (i <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                        )
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Dimens.Gutter)) {
                    when (step) {
                        0 -> {
                            Spacer(Modifier.height(24.dp))
                            Box(Modifier.align(Alignment.CenterHorizontally).size(140.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                                Image(painterResource(R.drawable.ic_glider), null, Modifier.size(120.dp), colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onPrimaryContainer))
                            }
                            Text("Welcome to Glaida", style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                            Text(
                                "Download audio and video, then glide it straight into the folders your player scans. Pick a destination for each download instead of digging through settings.",
                                style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        1 -> {
                            Text("Permissions", style = MaterialTheme.typography.headlineMedium)
                            Text("${StorageAccess.title} is required. The others are optional.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            PermissionCard(
                                StorageAccess.title, "Required to save downloads to the folders you choose.",
                                access,
                            ) { storage.request() }
                            PermissionCard("Notifications", "Shows download progress and completed downloads.", notif) {
                                if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            PermissionCard("Battery optimization", "Keeps downloads running when the app is minimized.", battery) {
                                ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
                            }
                        }
                        2 -> {
                            Text("Download folders", style = MaterialTheme.typography.headlineMedium)
                            Text("Select the folders to create. You can add or change folders later in the Folders tab.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            starterFolders.forEach { (name, path, _) ->
                                Row(
                                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(name in picked, { if (it) picked += name else picked -= name })
                                    Column { Text(name, style = MaterialTheme.typography.titleMedium); Text(path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                }
                            }
                        }
                        else -> {
                            Text("Your folders", style = MaterialTheme.typography.headlineMedium)
                            Text(
                                "Already keep songs or videos somewhere? Add those folders so downloads can go there too. This step is optional.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            own.forEachIndexed { i, d ->
                                Column(
                                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainer)
                                        .padding(start = Dimens.Gutter, end = 4.dp, top = 4.dp, bottom = Dimens.Inner),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(d.name, style = MaterialTheme.typography.titleMedium)
                                            Text(Storage.display(d.path), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        IconButton({ own.removeAt(i) }) { Icon(Icons.Rounded.Close, "Remove") }
                                    }
                                    ChipChoice(
                                        listOf("any" to "Anything", "audio" to "Audio", "video" to "Video"),
                                        d.kind, { own[i] = d.copy(kind = it) },
                                    )
                                }
                            }
                            FilledTonalButton({ treePicker.launch(null) }, Modifier.fillMaxWidth().height(Dimens.ActionHeight)) {
                                Icon(Icons.Rounded.CreateNewFolder, null)
                                Spacer(Modifier.size(Dimens.Inner))
                                Text("Add a folder")
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    if (step > 0) TextButton({ step-- }) { Text("Back") } else Spacer(Modifier.size(1.dp))
                    Button(
                        enabled = step != 1 || access,
                        onClick = {
                            if (step < lastStep) step++ else scope.launch {
                                val dao = app.db.destinations()
                                var audioDefaultSet = false
                                var videoDefaultSet = false
                                starterFolders.filter { it.first in picked }.forEach { (n, p, k) ->
                                    val abs = Storage.resolve(p)
                                    if (dao.getAll().none { it.path == abs }) {
                                        val id = dao.insert(Destination(name = n, path = abs, kind = k, sortOrder = dao.nextOrder()))
                                        if (access) Storage.ensureDir(abs)
                                        if (k == "audio" && !audioDefaultSet) { st.set(P.defaultAudioDestination, id); audioDefaultSet = true }
                                        if (k == "video" && !videoDefaultSet) { st.set(P.defaultVideoDestination, id); videoDefaultSet = true }
                                    }
                                }
                                // Folders.save skips a path that is already saved, for example a starter folder.
                                own.forEach { Folders.save(app.db, app.settings, it) }
                                st.set(P.onboarded, true)
                                onDone()
                            }
                        },
                    ) { Text(if (step < lastStep) "Continue" else if (own.isEmpty()) "Skip and get started" else "Get started") }
                }
            }
        }
    }
}

@Composable
private fun PermissionCard(title: String, body: String, granted: Boolean, onGrant: () -> Unit) {
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(Modifier.padding(Dimens.Gutter), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
            Icon(
                if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
            )
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!granted) OutlinedButton(onGrant) { Text("Allow") }
        }
    }
}
