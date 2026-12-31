package app.glaida.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * A song's cover for the full player: the picture with its size, a tiny blurred version for the background, and its
 * most useful color ([seed], null for a gray cover).
 */
class Cover(val file: File, val width: Int, val height: Int, val backdrop: Bitmap, val seed: Int?)

object Covers {
    /** [cover] is null when the file has none, which is worth remembering too. [key] changes when the file does. */
    class Loaded(val cover: Cover?, internal val key: String)

    private val memory = LruCache<String, Loaded>(12)
    /** The background and the picture ask for the same cover at the same time; the second one waits for the first. */
    private val loading = ConcurrentHashMap<String, Mutex>()

    /** What's already loaded for the file at [path], without touching the disk. [load] notices when the file has changed. */
    fun peek(path: String): Loaded? = memory.get(path)

    suspend fun load(ctx: Context, path: String): Loaded = withContext(Dispatchers.IO) {
        val file = File(path)
        loading.getOrPut(path) { Mutex() }.withLock {
            val key = MediaInfo.key(file)
            peek(path)?.takeIf { it.key == key && it.cover?.file?.exists() != false } ?: Loaded(MediaInfo.cover(ctx, file)?.let(::read), key).also { memory.put(path, it) }
        }
    }

    internal fun clear() = memory.evictAll()

    internal fun moved(from: String, to: String, oldKey: String, newKey: String) {
        peek(from)?.takeIf { it.key == oldKey }?.let { memory.put(to, Loaded(it.cover, newKey)) }
    }

    private fun read(file: File): Cover? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 64) sample *= 2
        val small = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        return Cover(file, bounds.outWidth, bounds.outHeight, blur(small), seed(small))
    }

    /** Shrinks to a few pixels and grows again in steps, which is a strong blur that works on every Android version. */
    private fun blur(b: Bitmap): Bitmap {
        var out = b
        while (maxOf(out.width, out.height) > 6) out = Bitmap.createScaledBitmap(out, (out.width / 2).coerceAtLeast(1), (out.height / 2).coerceAtLeast(1), true)
        while (maxOf(out.width, out.height) < 96) out = Bitmap.createScaledBitmap(out, out.width * 2, out.height * 2, true)
        return out
    }

    private fun seed(b: Bitmap): Int? {
        val pixels = IntArray(b.width * b.height)
        b.getPixels(pixels, 0, b.width, 0, 0, b.width, b.height)
        return Score.score(QuantizerCelebi.quantize(pixels, 64), 1, null, true).firstOrNull()
    }
}
