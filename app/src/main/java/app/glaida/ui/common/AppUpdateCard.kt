package app.glaida.ui.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.glaida.R
import app.glaida.data.string
import app.glaida.update.AppUpdate

/** Offers a new version of Glaida: download, progress, then install. Shows nothing when there is none. */
@Composable
fun AppUpdateCard() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val update by app.updater.state.collectAsState()
    val tasks by app.downloads.tasks.collectAsState()
    val release = when (val u = update) {
        AppUpdate.None -> return
        is AppUpdate.Available -> u.release
        is AppUpdate.Downloading -> u.release
        is AppUpdate.Ready -> u.release
    }
    ContentCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
        Text(stringResource(R.string.update_available, release.version), style = MaterialTheme.typography.titleMedium)
        when (val u = update) {
            AppUpdate.None -> Unit
            is AppUpdate.Available -> {
                u.error?.let { Text(it.string(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                Button({ app.updater.download() }) { Text(if (u.error == null) stringResource(R.string.download) else stringResource(R.string.try_again)) }
            }
            is AppUpdate.Downloading -> {
                LinearProgressIndicator(progress = { u.percent / 100f }, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.downloading_percent, u.percent), style = MaterialTheme.typography.bodyMedium)
            }
            is AppUpdate.Ready -> {
                // Android closes the app to replace it, which would cut off running downloads.
                val busy = tasks.any { it.active }
                Text(
                    if (busy) stringResource(R.string.update_when_finished) else stringResource(R.string.update_closes_app),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button({ app.updater.install(ctx) }, enabled = !busy) { Text(stringResource(R.string.install)) }
            }
        }
    }
}
