package app.glaida.data

import app.glaida.GlaidaApp
import app.glaida.data.StorageUse.Part
import app.glaida.download.Files
import app.glaida.update.YtDlpEngine
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async

/**
 * Clears the caches among [parts], and returns whether all of them could be. Those that a download uses are left alone while
 * one is running. The songs at the paths in [queue] keep their covers. Goes on if the caller leaves the screen.
 */
@OptIn(ExperimentalCoilApi::class)
suspend fun GlaidaApp.clearCaches(parts: Collection<Part>, queue: List<String>): Boolean = appScope.async(Dispatchers.IO) {
    parts.map { part ->
        // The image loader can fail to write its list when the storage is full. The others are still cleared then.
        runCatching { when (part) {
            Part.Covers -> { MediaInfo.clear(this@clearCaches, queue); true }
            // Not by deleting the files, because the image loader has its own list of them.
            Part.Pictures -> { imageLoader.diskCache?.clear(); true }
            Part.EngineCache -> {
                // A link that is being looked up uses it too, which the downloads don't know about.
                var cleared = false
                downloads.whenIdle { cleared = YtDlpEngine.clearCache(this@clearCaches) }
                cleared
            }
            Part.Unfinished -> downloads.whenIdle { Files.tempDir(this@clearCaches).listFiles()?.forEach { it.deleteRecursively() } }
            Part.Update -> updater.clear()
            Part.Songs, Part.Videos, Part.Engine, Part.AppData -> error("$part isn't a cache")
        } }.getOrDefault(false)
    }.all { it }
}.await()
