package app.glaida

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.glaida.data.P
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.common.SettingsState
import app.glaida.ui.cookies.CookieScreen
import app.glaida.player.PlayMode
import app.glaida.player.PlayerConnection
import app.glaida.ui.folders.FolderScreen
import app.glaida.ui.folders.FoldersScreen
import app.glaida.ui.player.ClassicPlayer
import app.glaida.ui.player.FullScreenPlayer
import app.glaida.ui.player.LocalPlayer
import app.glaida.ui.player.MiniPlayer
import app.glaida.ui.player.ModernPlayer
import app.glaida.ui.player.PlayerDesign
import app.glaida.ui.player.SheetPlayer
import app.glaida.ui.player.dragsPlayer
import app.glaida.ui.player.rememberPlayerOverlayState
import app.glaida.ui.player.swipesUp
import app.glaida.ui.history.HistoryScreen
import app.glaida.ui.home.HomeScreen
import app.glaida.ui.onboarding.Onboarding
import app.glaida.ui.settings.LicenseTextScreen
import app.glaida.ui.settings.SettingsHome
import app.glaida.ui.settings.SettingsPage
import app.glaida.ui.sheet.ConfigureSheet
import app.glaida.ui.theme.GlaidaTheme
import kotlinx.coroutines.launch

/** A link shared to Glaida. Not a data class: sharing the same link twice is two shares, each with its own sheet. */
private class Share(val url: String) {
    /** Its download has started, though the sheet may still be closing. */
    var queued = false
}

class MainActivity : ComponentActivity() {
    private var shared by mutableStateOf<Share?>(null)
    /** The folder a tapped download notification asks for. */
    private var folder by mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A recreation (rotation, theme change) must not replay a share that was already handled.
        shared = (if (savedInstanceState == null) extractUrl(intent) else savedInstanceState.getString(KEY_SHARED))?.let(::Share)
        if (savedInstanceState == null) folder = extractFolder(intent)
        val app = application as GlaidaApp
        setContent {
            val settings by app.settings.flow.collectAsState(initial = null)
            val s = settings ?: return@setContent
            val scope = rememberCoroutineScope()
            val state = remember(s) { SettingsState(s, scope, app.settings) }
            CompositionLocalProvider(LocalApp provides app, LocalSettingsState provides state) {
                GlaidaTheme(s) {
                    if (!s[P.onboarded]) Onboarding(onDone = {}) else Root(
                        shared,
                        // A newer share may have arrived while the old one's sheet was closing.
                        onConsumed = { if (shared === it) shared = null },
                        folder, onFolderOpened = { folder = null },
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as GlaidaApp).updater.checkOnOpen()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractUrl(intent)?.let { shared = Share(it) }
        extractFolder(intent)?.let { folder = it }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SHARED, shared?.takeIf { !it.queued }?.url)
    }

    companion object {
        private const val KEY_SHARED = "shared_url"
        const val ACTION_OPEN_FOLDER = "app.glaida.OPEN_FOLDER"
        const val EXTRA_FOLDER = "folder"
    }
}

/** The folder a download notification points to, or null when the app was opened another way. */
internal fun extractFolder(i: Intent?): Long? {
    // Reopened from Recents, as below: that tap was already handled.
    if (i == null || i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
    if (i.action?.startsWith(MainActivity.ACTION_OPEN_FOLDER) != true) return null
    return i.getLongExtra(MainActivity.EXTRA_FOLDER, 0).takeIf { it > 0 }
}

/** The link in a share or view intent, or null when there is none. */
internal fun extractUrl(i: Intent?): String? {
    i ?: return null
    // Reopened from Recents: Android delivers the original intent again, but that share was already handled.
    if (i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
    val raw = when (i.action) {
        Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)
        Intent.ACTION_VIEW -> i.dataString
        else -> null
    } ?: return null
    return Regex("https?://\\S+").find(raw)?.value
}

private data class Tab(val route: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val tabs = listOf(
    Tab("home", "Home", Icons.Rounded.Home),
    Tab("folders", "Folders", Icons.Rounded.Folder),
    Tab("history", "History", Icons.Rounded.History),
    Tab("settings", "Settings", Icons.Rounded.Settings),
)

@Composable
private fun Root(shared: Share?, onConsumed: (Share) -> Unit, folder: Long?, onFolderOpened: () -> Unit) {
    val app = LocalApp.current
    val savedMode = LocalSettingsState.current[P.playMode]
    val player = remember { PlayerConnection(app, PlayMode.of(savedMode)) }
    DisposableEffect(player) { player.connect(); onDispose { player.release() } }
    CompositionLocalProvider(LocalPlayer provides player) { Screens(shared, onConsumed, folder, onFolderOpened) }
}

@Composable
private fun Screens(shared: Share?, onConsumed: (Share) -> Unit, folder: Long?, onFolderOpened: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val showBar = route in tabs.map { it.route }

    val sheet = LocalSettingsState.current[P.playerSize] == "sheet"
    val scope = rememberCoroutineScope()
    val fullPlayer = rememberPlayerOverlayState()
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    // A shared link's sheet, and then its progress on Home, are what matters now. `visible` and not `open`: a player that
    // was caught while closing could still settle open.
    LaunchedEffect(shared) { if (shared != null) { sheetOpen = false; if (fullPlayer.visible) fullPlayer.go(false) } }
    LaunchedEffect(folder) {
        if (folder == null) return@LaunchedEffect
        sheetOpen = false
        nav.navigate("folder/$folder") { popUpTo("home") }
        if (fullPlayer.visible) fullPlayer.go(false)
        onFolderOpened()
    }

    Scaffold(
        // While the full screen player covers it, the app below isn't drawn and TalkBack doesn't read it.
        modifier = Modifier
            .onSizeChanged { fullPlayer.height = it.height.toFloat().coerceAtLeast(1f) }
            .drawWithContent { if (!fullPlayer.covers) drawContent() }
            .then(if (fullPlayer.covers) Modifier.clearAndSetSemantics {} else Modifier),
        bottomBar = {
            Column {
                // Not on the cookie login page, which needs the whole screen for the web view.
                if (route != "cookies") MiniPlayer(
                    insetBottom = !showBar,
                    modifier = if (sheet) Modifier.swipesUp { sheetOpen = true } else Modifier.dragsPlayer(fullPlayer),
                    onOpen = { if (sheet) sheetOpen = true else scope.launch { fullPlayer.go(true) } },
                )
                if (showBar) NavigationBar {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = route == t.route,
                            onClick = {
                                nav.navigate(t.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true; restoreState = true
                                }
                            },
                            icon = { Icon(t.icon, null) }, label = { Text(t.label) },
                        )
                    }
                }
            }
        },
    ) { pad ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(bottom = pad.calculateBottomPadding())) {
            composable("home") {
                HomeScreen(
                    onOpenFolders = { nav.navigate("folders") { launchSingleTop = true } },
                    onOpenFolder = { nav.navigate("folder/$it") },
                )
            }
            composable("folders") { FoldersScreen(onOpen = { nav.navigate("folder/$it") }) }
            composable("folder/{id}") { e ->
                FolderScreen(e.arguments?.getString("id")?.toLongOrNull() ?: -1L, onBack = { nav.popBackStack() })
            }
            composable("history") { HistoryScreen() }
            composable("settings") { SettingsHome(onOpen = { nav.navigate("settings/$it") }) }
            composable("settings/{page}") { e ->
                SettingsPage(
                    e.arguments?.getString("page").orEmpty(), onBack = { nav.popBackStack() },
                    onOpen = { nav.navigate("settings/$it") }, onOpenCookies = { nav.navigate("cookies") },
                    onOpenLicense = { nav.navigate("license/$it") },
                )
            }
            composable("license/{file}") { e ->
                LicenseTextScreen(e.arguments?.getString("file").orEmpty(), onBack = { nav.popBackStack() })
            }
            composable("cookies") { CookieScreen(onBack = { nav.popBackStack() }) }
        }
    }

    val classic = LocalSettingsState.current[P.playerStyle] == "classic"
    val design: PlayerDesign = { np, colors, settled -> if (classic) ClassicPlayer(np, colors, fullScreen = !sheet) else ModernPlayer(np, colors, settled) }
    if (!sheet) FullScreenPlayer(fullPlayer, design)
    else if (sheetOpen) SheetPlayer(onDismiss = { sheetOpen = false }, tall = !classic, design)

    // Here and not in a screen, so a share opens it wherever the app was. The key gives each share its own sheet.
    shared?.let { share ->
        key(share) {
            ConfigureSheet(
                share.url, onDismiss = { onConsumed(share) }, onStarted = { share.queued = true },
                // Home shows the download's progress.
                onQueued = { onConsumed(share); nav.popBackStack("home", inclusive = false) },
            )
        }
    }
}
