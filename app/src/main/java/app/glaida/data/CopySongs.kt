package app.glaida.data

import app.glaida.R
import java.io.File

/** Copies the songs and videos of a download to its other folders, with the cover and subtitle files that belong to them. */
object CopySongs {
    /** [There] if the folder had a file of that name already, which is never overwritten. */
    enum class Outcome { Copied, There, Failed }

    /**
     * Where the copy of [song] goes in the folder [to]: into the same subfolders that it has in [root], except the one at the
     * place [without], if there is any.
     */
    fun place(song: File, root: File, to: File, without: Int?): File {
        val parts = song.toRelativeStringOrNull(root)?.split('/') ?: listOf(song.name)
        return File(to, parts.filterIndexed { i, _ -> i != without || i == parts.lastIndex }.joinToString("/"))
    }

    private fun File.toRelativeStringOrNull(root: File) = path.takeIf { it.startsWith("${root.path}/") }?.removePrefix("${root.path}/")

    /**
     * Copies [song] to the file [to]. [siblings] are the names of all files next to the song. Once [goOn] says no it stops, and
     * then nothing of this song is left behind, nor is any after a failure. Call on IO.
     */
    fun copy(song: File, to: File, siblings: List<String>, goOn: () -> Boolean = { true }): Outcome {
        if (to.exists()) return Outcome.There
        val dir = to.parentFile ?: return Outcome.Failed
        // The innermost first, which is the order they can be deleted in.
        val made = generateSequence(dir) { it.parentFile }.takeWhile { !it.exists() }.toList()
        dir.mkdirs()
        val base = MediaFiles.baseName(song.name)
        // Only these can belong to it, and a long playlist asks for each of its songs.
        val near = siblings.filter { it.startsWith("$base.") && !MediaFiles.isMedia(it) }
        fun step(name: String) = SongTransfer.Step(File(song.parentFile, name), File(dir, name), move = false)
        val result = SongTransfer.run(SongTransfer.Group(listOf(step(song.name)), MediaDelete.extras(listOf(song.name), near).map(::step)), goOn = goOn)
        if (result.done == 1 && goOn()) return Outcome.Copied
        result.copied.forEach { File(it).delete() }
        made.forEach { it.delete() }
        return Outcome.Failed
    }
}

/** What a download says about the folders that not all of its [songs] could be copied to, or null. [failed] is how many, by folder. */
internal fun notCopiedText(songs: Int, failed: Map<String, Int>): UiText? = UiText.joined(
    failed.filterValues { it > 0 }
        .map { (folder, n) -> if (n >= songs) UiText(R.string.could_not_copy_to, folder) else UiText(R.string.could_not_copy_some_to, n, songs, folder) },
)
