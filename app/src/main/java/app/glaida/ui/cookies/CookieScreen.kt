package app.glaida.ui.cookies

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import app.glaida.R
import app.glaida.data.P
import app.glaida.data.UiText
import app.glaida.download.Files
import app.glaida.ui.common.LocalSettingsState
import java.net.URI

/** Sign in inside a WebView, then export its cookies as a Netscape cookies.txt for yt-dlp. */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CookieScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val st = LocalSettingsState.current
    var current by remember { mutableStateOf("https://accounts.google.com/ServiceLogin?service=youtube") }
    var web by remember { mutableStateOf<WebView?>(null) }

    // The root scaffold already pads for the navigation bar at the bottom. In landscape the phone's buttons can be at the side.
    Scaffold(contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal), topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.sign_in)) },
            navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
            actions = {
                TextButton({
                    val n = export(ctx, current)
                    if (n > 0) { st.set(P.cookies, true); Toast.makeText(ctx, UiText.count(R.plurals.saved_cookies, n).text(ctx), Toast.LENGTH_SHORT).show(); onBack() }
                    else Toast.makeText(ctx, UiText(R.string.finish_signing_in).text(ctx), Toast.LENGTH_SHORT).show()
                }) { Text(stringResource(R.string.done)) }
            },
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { c ->
                    WebView(c).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView, url: String) { current = url }
                        }
                        CookieManager.getInstance().setAcceptCookie(true)
                        loadUrl(current)
                        web = this
                    }
                },
                onRelease = { it.destroy() },
            )
        }
    }
}

/** Collects cookies for the current host and each parent domain, plus common Google/YouTube domains. */
private fun export(ctx: android.content.Context, pageUrl: String): Int {
    val cm = CookieManager.getInstance()
    cm.flush()
    val host = runCatching { URI(pageUrl).host }.getOrNull().orEmpty()
    val labels = host.split('.')
    val domains = linkedSetOf<String>()
    for (i in 0 until (labels.size - 1).coerceAtLeast(0)) domains += labels.drop(i).joinToString(".")
    if (host.endsWith("google.com") || host.endsWith("youtube.com")) domains += listOf("youtube.com", "google.com", "accounts.google.com", "www.youtube.com")
    val lines = linkedSetOf<String>()
    for (d in domains) {
        for (scheme in listOf("https://")) {
            val raw = cm.getCookie("$scheme$d") ?: continue
            raw.split(';').forEach { pair ->
                val name = pair.substringBefore('=').trim()
                val value = pair.substringAfter('=', "").trim()
                if (name.isNotEmpty()) lines += ".$d\tTRUE\t/\tTRUE\t2147483647\t$name\t$value"
            }
        }
    }
    if (lines.isEmpty()) return 0
    Files.cookieFile(ctx).writeText("# Netscape HTTP Cookie File\n" + lines.joinToString("\n") + "\n")
    return lines.size
}
