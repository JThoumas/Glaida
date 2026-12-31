package app.glaida

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.glaida.data.AppLanguage
import app.glaida.data.P
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.LocalSettingsState
import app.glaida.ui.common.SettingsState
import app.glaida.ui.cookies.CookieScreen
import app.glaida.player.PlayMode
import app.glaida.player.PlayerConnection
import app.glaida.ui.folders.FolderScreen
import app.glaida.ui.folders.FoldersScreen
import app.glaida.ui.player.LocalPlayer
import app.glaida.ui.player.LocalPlayerOpener
import app.glaida.ui.player.PlayerOpener
import app.glaida.ui.player.PlayerPanel
import app.glaida.ui.player.rememberPlayerOverlayState
import app.glaida.ui.history.HistoryScreen
import app.glaida.ui.home.HomeScreen
import app.glaida.ui.onboarding.Onboarding
import app.glaida.ui.settings.LicenseTextScreen
import app.glaida.ui.settings.SettingsHome
import app.glaida.ui.settings.SettingsPage
import app.glaida.ui.sheet.ConfigureSheet
import app.glaida.ui.theme.GlaidaTheme
import kotlinx.coroutines.launch

/** A link shared to Glaida. The [id] is for sharing the same link twice: that's two shares, each with its own sheet. */
private class Share(val url: String, val id: Long = System.nanoTime()) {
    /** Its download has started, though the sheet may still be closing. */
    var queued = false
}

class MainActivity : ComponentActivity() {
    private var shared by mutableStateOf<Share?>(null)
    /** The folder a tapped download notification asks for. */
    private var folder by mutableStateOf<Long?>(null)

    override fun attachBaseContext(base: Context) = super.attachBaseContext(AppLanguage.context(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A recreation (rotation, theme change) must not replay a share that was already handled.
        shared = if (savedInstanceState == null) extractUrl(intent)?.let { Share(it) }
        else savedInstanceState.getString(KEY_SHARED)?.let { Share(it, savedInstanceState.getLong(KEY_SHARED_ID)) }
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
        shared?.takeIf { !it.queued }?.let {
            outState.putString(KEY_SHARED, it.url)
            outState.putLong(KEY_SHARED_ID, it.id)
        }
    }

    companion object {
        private const val KEY_SHARED = "shared_url"
        private const val KEY_SHARED_ID = "shared_id"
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

private const val FOLDER = "folder/{id}"

/** The tab to highlight in the navigation bar, or null where the bar is hidden. */
internal fun selectedTab(route: String?, inFolders: Boolean): String? =
    if (route == FOLDER) "folders".takeIf { inFolders } else route.takeIf { r -> tabs.any { it.route == r } }

/** Goes to the tab with this [route], to where it was left. Home always shows itself, and never a folder that was opened from it. */
internal fun NavController.openTab(route: String) {
    // It's always at the bottom. What lies on it is saved for the other tabs.
    if (route == "home") { popBackStack("home", inclusive = false, saveState = true); return }
    // Inside a folder, Folders leads to the list of folders and not back to this folder.
    val up = route == "folders" && currentDestination?.route == FOLDER
    if (!up || !popBackStack("folders", inclusive = false)) navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true; restoreState = !up
    }
}

private data class Tab(val route: String, @StringRes val label: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val tabs = listOf(
    Tab("home", R.string.tab_home, Icons.Rounded.Home),
    Tab("folders", R.string.tab_folders, Icons.Rounded.Folder),
    Tab("history", R.string.tab_history, Icons.Rounded.History),
    Tab("settings", R.string.tab_settings, Icons.Rounded.Settings),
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
    val tab = selectedTab(route, LocalSettingsState.current[P.folderNavBar])

    val sheet = LocalSettingsState.current[P.playerSize] == "sheet"
    val classic = LocalSettingsState.current[P.playerStyle] == "classic"
    val playerState = rememberPlayerOverlayState()
    // A shared link's sheet, and then its progress on Home, are what matters now. `visible` and not `open`: a player that
    // was caught while closing could still settle open.
    LaunchedEffect(shared) { if (shared != null && playerState.visible) playerState.go(false) }
    val scope = rememberCoroutineScope()
    val player = LocalPlayer.current
    val opener = remember(player, playerState) { PlayerOpener(player.state, scope) { playerState.go(true) } }
    fun openFolder(id: Long) = nav.navigate("folder/$id") { popUpTo("home") }
    // While files are selected in a folder, their buttons take the player's place.
    var selecting by remember { mutableStateOf(false) }
    LaunchedEffect(folder) {
        if (folder == null) return@LaunchedEffect
        openFolder(folder)
        if (playerState.visible) playerState.go(false)
        onFolderOpened()
    }

    val phoneBar = WindowInsets.navigationBars.asPaddingValues()
    Scaffold(
        bottomBar = {
            // Not on the cookie login page, which needs the whole screen for the web view.
            PlayerPanel(
                playerState, sheet, classic, shown = route != "cookies" && !selecting,
                onFolder = { openFolder(it); scope.launch { playerState.go(false) } },
            ) {
                if (tab != null) NavigationBar {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t.route,
                            onClick = { nav.openTab(t.route) },
                            icon = { Icon(t.icon, null) },
                            // With large text, a long name such as "Einstellungen" gets smaller instead of breaking in the middle.
                            label = { Text(stringResource(t.label), maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(6.sp, MaterialTheme.typography.labelMedium.fontSize)) },
                        )
                    }
                }
            }
        },
    ) { pad ->
        CompositionLocalProvider(LocalPlayerOpener provides opener) { NavHost(
            nav, startDestination = "home",
            // Behind the open player, the app isn't drawn if it's covered, and TalkBack doesn't read it.
            // On pages without tabs or a player the bar is empty, and the scaffold then leaves no room for the phone's buttons.
            modifier = Modifier.padding(bottom = maxOf(pad.calculateBottomPadding(), phoneBar.calculateBottomPadding()))
                .drawWithContent { if (sheet || !playerState.settled) drawContent() }
                .then(if (playerState.settled) Modifier.clearAndSetSemantics {} else Modifier),
            // The back gesture fades like every other page change. By default the page shrinks and then vanishes at once.
            predictivePopEnterTransition = { fadeIn(tween(700)) }, predictivePopExitTransition = { fadeOut(tween(700)) },
        ) {
            composable("home") {
                HomeScreen(
                    onOpenFolders = { nav.navigate("folders") { launchSingleTop = true } },
                    onOpenFolder = { nav.navigate("folder/$it") },
                )
            }
            composable("folders") { FoldersScreen(onOpen = { nav.navigate("folder/$it") }) }
            composable(FOLDER) { e ->
                FolderScreen(e.arguments?.getString("id")?.toLongOrNull() ?: -1L, onBack = { nav.popBackStack() }, onSelecting = { selecting = it })
            }
            composable("history") { HistoryScreen() }
            composable("settings") { SettingsHome(onOpen = { nav.navigate("settings/$it") }) }
            composable("settings/{page}") { e ->
                SettingsPage(
                    e.arguments?.getString("page").orEmpty(), onBack = { nav.popBackStack() },
                    onOpen = { nav.navigate("settings/$it") }, onOpenCookies = { nav.navigate("cookies") },
                    onOpenLicense = { nav.navigate("license/$it") }, onOpenFolder = { nav.navigate("folder/$it") },
                )
            }
            composable("license/{file}") { e ->
                LicenseTextScreen(e.arguments?.getString("file").orEmpty(), onBack = { nav.popBackStack() })
            }
            composable("cookies") { CookieScreen(onBack = { nav.popBackStack() }) }
        } }
    }

    // Here and not in a screen, so a share opens it wherever the app was. The key gives each share its own sheet, also after turning the phone.
    shared?.let { share ->
        key(share.id) {
            ConfigureSheet(
                share.url, onDismiss = { onConsumed(share) }, onStarted = { share.queued = true },
                // Home shows the download's progress.
                onQueued = { onConsumed(share); nav.popBackStack("home", inclusive = false) },
            )
        }
    }
}
