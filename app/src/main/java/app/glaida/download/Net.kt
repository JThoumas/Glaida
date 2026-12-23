package app.glaida.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.system.Os
import app.glaida.data.P
import app.glaida.data.Settings
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

object Files {
    fun cookieFile(ctx: Context) = File(ctx.filesDir, "cookies.txt")
    fun archiveFile(ctx: Context) = File(ctx.filesDir, "download_archive.txt")
    /** What a linked playlist has already downloaded, separate from the global archive. */
    fun playlistArchive(ctx: Context, id: Long) = File(File(ctx.filesDir, "playlists").also { it.mkdirs() }, "$id.txt")
    fun tempDir(ctx: Context) = File(ctx.cacheDir, "ytdl-tmp").also { it.mkdirs() }
}

/** Whether the phone is online through mobile data only. */
fun Context.onMobileData(): Boolean {
    val cm = getSystemService(ConnectivityManager::class.java)
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    return caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
        !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
        !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
}

/** Options shared by info lookups and real downloads: proxy, cookies, user agent, IPv4. */
fun YoutubeDLRequest.applyNetwork(ctx: Context, s: Settings): YoutubeDLRequest {
    if (s[P.proxy] && s[P.proxyUrl].isNotBlank()) addOption("--proxy", s[P.proxyUrl].trim())
    if (s[P.forceIpv4]) addOption("-4")
    if (s[P.customUserAgent] && s[P.userAgent].isNotBlank()) addOption("--user-agent", s[P.userAgent].trim())
    val cookies = Files.cookieFile(ctx)
    if (s[P.cookies] && cookies.exists() && cookies.length() > 0) addOption("--cookies", cookies.absolutePath)
    return this
}

/**
 * The key exchange list OpenSSL used before 3.5. The bundled Python has 3.5, whose own list starts with a post-quantum
 * one, and Bandcamp answers that with a "Client Challenge" page instead of the album.
 */
internal val OPENSSL_CONF = """
    openssl_conf = init
    [init]
    ssl_conf = ssl
    [ssl]
    system_default = defaults
    [defaults]
    Groups = X25519:P-256:X448:P-521:P-384:ffdhe2048:ffdhe3072:ffdhe4096:ffdhe6144:ffdhe8192
""".trimIndent() + "\n"

/** Makes yt-dlp's Python read [OPENSSL_CONF]. Call it before the first run: child processes inherit the app's environment. */
fun configureOpenSsl(ctx: Context) {
    val conf = File(ctx.noBackupFilesDir, "openssl.cnf")
    conf.writeText(OPENSSL_CONF)
    Os.setenv("OPENSSL_CONF", conf.absolutePath, true)
}
