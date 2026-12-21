package app.glaida.ui.common

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.glaida.data.Storage

/** Storage access state, rechecked on resume, plus the right way to ask for it on this Android version. */
class StorageAccess(val granted: Boolean, val request: () -> Unit) {
    companion object {
        val title: String get() = if (Storage.usesLegacyPermission) "Storage access" else "All files access"
    }
}

@Composable
fun rememberStorageAccess(): StorageAccess {
    val ctx = LocalContext.current
    val activity = LocalActivity.current
    var granted by remember { mutableStateOf(Storage.hasAllFilesAccess(ctx)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = Storage.hasAllFilesAccess(ctx) }
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = Storage.hasAllFilesAccess(ctx)
        // Denied with "Don't ask again": Android no longer shows the prompt, so the app's settings page
        // is the only place left to grant it.
        val blocked = !ok && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        if (blocked) ctx.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
        )
    }
    return StorageAccess(granted) {
        if (Storage.usesLegacyPermission) legacy.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        else ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))
        )
    }
}
