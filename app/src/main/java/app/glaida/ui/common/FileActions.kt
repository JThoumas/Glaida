package app.glaida.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.core.content.FileProvider
import app.glaida.R
import app.glaida.data.MediaFiles
import app.glaida.data.UiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private fun uriOf(ctx: Context, f: File): Uri? = runCatching { FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f) }.getOrNull()

private fun typeOf(f: File): String = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?:
    if (MediaFiles.isVideo(f.name)) "video/*" else if (MediaFiles.isMedia(f.name)) "audio/*" else "*/*"

private fun toast(ctx: Context, @StringRes text: Int) = Toast.makeText(ctx, UiText(text).text(ctx), Toast.LENGTH_SHORT).show()

/** Opens [f] in another app, such as a video player. */
fun openFile(ctx: Context, f: File) {
    val uri = uriOf(ctx, f) ?: return
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, typeOf(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    } catch (_: ActivityNotFoundException) {
        toast(ctx, R.string.no_app_for_file)
    }
}

/** Offers those of [files] that still exist to other apps. */
suspend fun shareFiles(ctx: Context, files: List<File>) {
    val there = withContext(Dispatchers.IO) { files.filter { it.isFile } }
    val uris = there.mapNotNull { uriOf(ctx, it) }
    if (uris.isEmpty()) return toast(ctx, if (files.size == 1) R.string.file_gone else R.string.files_gone)
    if (!fitsInShare(uris.map { it.toString() })) return toast(ctx, R.string.too_many_to_share)
    val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
    else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    send.setType(sharedType(there.map(::typeOf))).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, null))
}

/** The narrowest type that covers all of [types], so apps that take only audio are offered for songs. */
internal fun sharedType(types: List<String>): String {
    types.distinct().singleOrNull()?.let { return it }
    return types.map { it.substringBefore('/') }.distinct().singleOrNull()?.let { "$it/*" } ?: "*/*"
}

/** Android passes at most 1 MB between apps. The addresses take two bytes a letter and are sent more than once. */
internal fun fitsInShare(uris: List<String>) = uris.sumOf { it.length } <= 100_000
