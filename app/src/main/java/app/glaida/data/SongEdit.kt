package app.glaida.data

import java.io.File
import java.io.RandomAccessFile

/** Changes a song without ever having half a song in its place: a hidden copy is changed, and then replaces it in one step. */
internal object SongEdit {
    enum class Result { Done, NoSpace, Failed }

    /** How the names of copies start. */
    const val COPY = ".glaida-edit-"
    /** Room for the longer tags and for the phone itself. */
    private const val SPARE_BYTES = 10_000_000L
    /** SD cards only store every other second. */
    private const val LATER_MS = 2000L

    /** [write] changes the copy and throws if it can't. */
    fun run(
        song: File,
        space: (File) -> Long = { it.usableSpace },
        rename: (File, File) -> Boolean = { a, b -> a.renameTo(b) },
        write: (File) -> Unit,
    ): Result {
        val dir = song.parentFile ?: return Result.Failed
        if (!song.isFile) return Result.Failed
        val bytes = song.length()
        val modified = song.lastModified()
        if (space(dir) < bytes + SPARE_BYTES) return Result.NoSpace
        // With the song's ending, because that's how the format is recognized.
        val copy = File(dir, "$COPY${song.name.hashCode()}.${song.extension}")
        val ok = runCatching {
            song.copyTo(copy, overwrite = true)
            check(copy.length() == bytes) { "The copy isn't complete" }
            write(copy)
            // On the phone's storage before it takes the song's place, or both could be lost if the phone turns off.
            RandomAccessFile(copy, "rw").use { it.fd.sync() }
            // Keeps the songs in order by date, but what's cached about the file is made again.
            copy.setLastModified(modified + LATER_MS)
            check(song.length() == bytes && song.lastModified() == modified) { "The song was changed meanwhile" }
            rename(copy, song)
        }.getOrDefault(false)
        if (!ok) copy.delete()
        return if (ok) Result.Done else Result.Failed
    }

    /** Deletes copies in [dir] that are left from when the app was closed while saving. */
    fun clean(dir: File) {
        dir.listFiles { f -> f.name.startsWith(COPY) }?.forEach { it.delete() }
    }

    /** Deletes the picture files that [songs] use as their covers, unless another song or video uses them too. Returns those that are gone. */
    fun deletePictures(songs: Collection<File>): List<File> = pictures(songs).filter { it.delete() }

    /** The picture files that [deletePictures] would delete. */
    fun pictures(songs: Collection<File>): List<File> = songs.groupBy { it.parentFile }.flatMap { (dir, here) ->
        val names = here.map { it.name }
        val others = dir?.list()?.toList().orEmpty() - names.toSet()
        val free = MediaDelete.extras(names, others).toSet()
        names.mapNotNull { MediaFiles.sidecar(it, others) }.distinct().filter { it in free }.map { File(dir, it) }
    }

    /** [songs] in groups that can share a picture file, such as a song and its video. */
    fun sharing(songs: List<File>): List<List<File>> = songs.groupBy(::base).values.toList()

    /** What a song and its picture file have in common. */
    fun base(file: File) = File(file.parentFile, MediaFiles.baseName(file.name))
}
