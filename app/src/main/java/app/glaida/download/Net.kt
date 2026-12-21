package app.glaida.download

import android.content.Context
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

/** Options shared by info lookups and real downloads: proxy, cookies, user agent, IPv4. */
fun YoutubeDLRequest.applyNetwork(ctx: Context, s: Settings): YoutubeDLRequest {
    if (s[P.proxy] && s[P.proxyUrl].isNotBlank()) addOption("--proxy", s[P.proxyUrl].trim())
    if (s[P.forceIpv4]) addOption("-4")
    if (s[P.customUserAgent] && s[P.userAgent].isNotBlank()) addOption("--user-agent", s[P.userAgent].trim())
    val cookies = Files.cookieFile(ctx)
    if (s[P.cookies] && cookies.exists() && cookies.length() > 0) addOption("--cookies", cookies.absolutePath)
    return this
}
