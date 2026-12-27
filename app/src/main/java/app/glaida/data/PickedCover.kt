package app.glaida.data

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Makes a cover for a song from any picture on the phone. */
object PickedCover {
    /** As large as the full player shows it. */
    private const val PX = 1080

    /** A JPEG in the cache, or null when [uri] can't be read as a picture. */
    suspend fun load(ctx: Context, uri: Uri): NewCover.Picture? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val big = maxOf(bounds.outWidth, bounds.outHeight)
            if (big <= 0) return@runCatching null
            var sample = 1
            while (big / (sample * 2) >= PX) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val picture = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return@runCatching null
            val done = finish(picture, turn(ctx, uri))
            val dir = File(ctx.cacheDir, "covers").apply { mkdirs() }
            // One that's still being saved into songs must stay.
            dir.listFiles { f -> System.currentTimeMillis() - f.lastModified() > DAY_MS }?.forEach { it.delete() }
            val file = File.createTempFile("cover", ".jpg", dir)
            // It says so instead of throwing, for example when the storage is full.
            check(file.outputStream().use { done.compress(Bitmap.CompressFormat.JPEG, 90, it) }) { "Couldn't save the cover" }
            NewCover.Picture(file, done.width, done.height)
        }.getOrNull()
    }

    private const val DAY_MS = 24 * 60 * 60_000L

    /** Turned, scaled down, and on white where it's transparent, because a JPEG can't be. */
    internal fun finish(picture: Bitmap, turn: Matrix): Bitmap {
        val scale = minOf(1f, PX.toFloat() / maxOf(picture.width, picture.height))
        val m = Matrix(turn).apply { postScale(scale, scale) }
        val turned = Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, m, true)
        if (!turned.hasAlpha()) return turned
        return Bitmap.createBitmap(turned.width, turned.height, Bitmap.Config.ARGB_8888).also {
            Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(turned, 0f, 0f, null) }
        }
    }

    /** Cameras save the picture as the sensor sees it, and next to it how to turn it. */
    @SuppressLint("ExifInterface") // Android's own is enough for photos, and doesn't need another library.
    private fun turn(ctx: Context, uri: Uri): Matrix {
        val how = runCatching {
            ctx.contentResolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0) }
        }.getOrNull()
        return Matrix().apply {
            when (how) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
                ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(270f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
            }
        }
    }
}
