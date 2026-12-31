package app.glaida.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import app.glaida.R
import java.io.File

object Storage {
    val root: String get() = Environment.getExternalStorageDirectory().absolutePath

    /** True when Glaida can write into shared folders: all-files access on 11+, the storage permission before. */
    fun hasAllFilesAccess(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager()
        else ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    /** Android 8 to 10 use the runtime storage permission instead of the all-files access screen. */
    val usesLegacyPermission: Boolean get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.R

    /**
     * Converts a folder-picker tree URI into a real filesystem path, or null when the picked location is
     * not a plain folder on internal storage or an SD card (Downloads shortcut, cloud providers, …).
     */
    fun treeUriToPath(uri: Uri): String? {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
        val path = Paths.fromTreeDocument(uri.authority, docId, root) ?: return null
        return path.takeIf { File(it).isDirectory }
    }

    /** Accepts absolute paths or paths relative to internal storage ("Music/Lo-fi"). */
    fun resolve(input: String): String = Paths.resolve(input, root)

    /** Shows the path without the internal-storage prefix, e.g. "Music/Podcasts". */
    fun display(path: String): UiText = if (path == root) UiText(R.string.internal_storage) else UiText.Plain(typed(path))

    /** The same for a text field: [resolve] turns it back into [path]. */
    fun typed(path: String): String = path.removePrefix("$root/")

    fun ensureDir(path: String): Boolean {
        val f = File(path)
        return f.isDirectory || f.mkdirs()
    }

    fun humanSize(bytes: Long): UiText {
        if (bytes <= 0) return UiText.Plain("—")
        val units = listOf(R.string.size_b, R.string.size_kb, R.string.size_mb, R.string.size_gb)
        var v = bytes.toDouble()
        var i = 0
        while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
        return UiText(units[i], if (i == 0) v.toInt() else UiText.Number(v, 1))
    }
}

/** Pure path logic, kept free of Android types so it can be unit tested. */
object Paths {
    const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

    /** "primary:Music/Podcasts" → "<root>/Music/Podcasts"; "1234-ABCD:Songs" → "/storage/1234-ABCD/Songs". */
    fun fromTreeDocument(authority: String?, docId: String, root: String): String? {
        if (authority != EXTERNAL_STORAGE_AUTHORITY) return null
        if (!docId.contains(':')) return null
        val volume = docId.substringBefore(':')
        if (volume.isBlank() || volume.contains('/')) return null
        val rel = docId.substringAfter(':')
        val base = if (volume.equals("primary", true)) root else "/storage/$volume"
        return normalize(if (rel.isEmpty()) base else "$base/$rel", root)
    }

    /** Relative input is under [root]; blank input is [root]. */
    fun resolve(input: String, root: String): String {
        val t = input.trim()
        return when {
            t.isEmpty() || t == "/" -> root
            t.startsWith("/") -> normalize(t, root)
            else -> normalize("$root/$t", root)
        }
    }

    /** Collapses "//", "." and "..", drops a trailing slash, and maps /sdcard onto [root]. */
    fun normalize(path: String, root: String): String {
        val parts = ArrayDeque<String>()
        path.split('/').forEach { seg ->
            when (seg) {
                "", "." -> Unit
                ".." -> parts.removeLastOrNull()
                else -> parts.addLast(seg)
            }
        }
        val joined = "/" + parts.joinToString("/")
        return when {
            joined == "/sdcard" -> root
            joined.startsWith("/sdcard/") -> root + joined.removePrefix("/sdcard")
            else -> joined
        }
    }
}
