package app.glaida.data

import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import java.io.File

object Storage {
    val root: String get() = Environment.getExternalStorageDirectory().absolutePath

    fun hasAllFilesAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager() else true

    /** Converts a folder-picker tree URI ("primary:Music/Podcasts") into a real filesystem path. */
    fun treeUriToPath(uri: Uri): String? {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
        val volume = docId.substringBefore(':')
        val rel = docId.substringAfter(':', "")
        val base = if (volume.equals("primary", true)) root else "/storage/$volume"
        return if (rel.isEmpty()) base else "$base/$rel"
    }

    /** Accepts absolute paths or paths relative to internal storage ("Music/Lo-fi"). */
    fun resolve(input: String): String {
        val t = input.trim().trimEnd('/')
        return when {
            t.isEmpty() -> root
            t.startsWith("/") -> t
            else -> "$root/${t.trimStart('/')}"
        }
    }

    /** Shows the path without the internal-storage prefix, e.g. "Music/Podcasts". */
    fun display(path: String): String =
        if (path == root) "Internal storage" else path.removePrefix("$root/")

    fun ensureDir(path: String): Boolean {
        val f = File(path)
        return f.isDirectory || f.mkdirs()
    }

    fun humanSize(bytes: Long): String {
        if (bytes <= 0) return "—"
        val units = arrayOf("B", "KB", "MB", "GB")
        var v = bytes.toDouble()
        var i = 0
        while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
        return if (i == 0) "${v.toInt()} ${units[i]}" else "%.1f %s".format(v, units[i])
    }
}
