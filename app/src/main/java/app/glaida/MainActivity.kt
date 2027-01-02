package app.glaida

import android.annotation.SuppressLint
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.isUnspecified
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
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

/** The space below a page: as high as the bar is [now], or for a page that was left, as high as it was at the [last] moment there. */
internal fun spaceBelow(open: Boolean, now: Dp, last: Dp): Dp = if (open || last.isUnspecified) now else last

/** The [height] of the app's bottom bar, and the [page] it was measured for. Together, because a page can change before its bar. */
private data class MeasuredBar(val page: String?, val height: Int)

/**
 * A page above the app's bottom bar. While it fades out it keeps its height, even if the next page has no bar. Otherwise a
 * list that is scrolled to its end would jump.
 */
@Composable
private fun AboveBar(id: String, bar: () -> MeasuredBar, phoneBar: PaddingValues, content: @Composable () -> Unit) {
    // Saved with the page, because the back gesture shows it again before it's open.
    val last = rememberSaveable { floatArrayOf(Dp.Unspecified.value) }
    // The height is read here and not before, because the bar is measured first. A page that opens has the right one from the start.
    Box(Modifier.layout { page, c ->
        val b = bar()
        val open = b.page == id
        // On pages without tabs or a player the bar is empty, but the phone's buttons still need room.
        val now = maxOf(b.height.toDp(), phoneBar.calculateBottomPadding())
        val space = spaceBelow(open, now, Dp(last[0])).also { if (open) last[0] = it.value }.roundToPx()
        val p = page.measure(c.offset(vertical = -space))
        layout(p.width, c.constrainHeight(p.height + space)) { p.place(0, 0) }
    }, propagateMinConstraints = true) { content() }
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
    val page = entry?.id
    var bar by remember { mutableStateOf(MeasuredBar(null, 0)) }
    // The pages take the height from `bar`, because the scaffold's padding is sometimes still the last page's after going back.
    @SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
    Scaffold(
        bottomBar = {
            // Not on the cookie login page, which needs the whole screen for the web view.
            PlayerPanel(
                playerState, sheet, classic, shown = route != "cookies" && !selecting,
                onFolder = { openFolder(it); scope.launch { playerState.go(false) } },
                Modifier.layout { content, c ->
                    val p = content.measure(c)
                    bar = MeasuredBar(page, p.height)
                    layout(p.width, p.height) { p.place(0, 0) }
                },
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
    ) {
        fun NavGraphBuilder.page(route: String, content: @Composable (NavBackStackEntry) -> Unit) = composable(route) { e ->
            AboveBar(e.id, { bar }, phoneBar) { content(e) }
        }
        CompositionLocalProvider(LocalPlayerOpener provides opener) { NavHost(
            nav, startDestination = "home",
            // Behind the open player, the app isn't drawn if it's covered, and TalkBack doesn't read it.
            modifier = Modifier.drawWithContent { if (sheet || !playerState.settled) drawContent() }
                .then(if (playerState.settled) Modifier.clearAndSetSemantics {} else Modifier),
            // The back gesture fades like every other page change. By default the page shrinks and then vanishes at once.
            predictivePopEnterTransition = { fadeIn(tween(700)) }, predictivePopExitTransition = { fadeOut(tween(700)) },
        ) {
            page("home") {
                HomeScreen(
                    onOpenFolders = { nav.navigate("folders") { launchSingleTop = true } },
                    onOpenFolder = { nav.navigate("folder/$it") },
                )
            }
            page("folders") { FoldersScreen(onOpen = { nav.navigate("folder/$it") }) }
            page(FOLDER) { e ->
                FolderScreen(e.arguments?.getString("id")?.toLongOrNull() ?: -1L, onBack = { nav.popBackStack() }, onSponsorBlock = { nav.navigate("settings/sponsorblock") }, onSelecting = { selecting = it })
            }
            page("history") { HistoryScreen() }
            page("settings") { SettingsHome(onOpen = { nav.navigate("settings/$it") }) }
            page("settings/{page}") { e ->
                SettingsPage(
                    e.arguments?.getString("page").orEmpty(), onBack = { nav.popBackStack() },
                    onOpen = { nav.navigate("settings/$it") }, onOpenCookies = { nav.navigate("cookies") },
                    onOpenLicense = { nav.navigate("license/$it") }, onOpenFolder = { nav.navigate("folder/$it") },
                )
            }
            page("license/{file}") { e ->
                LicenseTextScreen(e.arguments?.getString("file").orEmpty(), onBack = { nav.popBackStack() })
            }
            page("cookies") { CookieScreen(onBack = { nav.popBackStack() }) }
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
