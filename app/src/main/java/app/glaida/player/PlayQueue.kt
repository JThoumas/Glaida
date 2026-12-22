package app.glaida.player

/** Works out which files are in the queue, and how to change it without touching the song that's playing. */
object PlayQueue {
    /** Every folder's files in the folders' order, each file once. */
    fun allFolders(folders: List<List<String>>): List<String> = folders.flatten().distinct()

    /**
     * How to turn a queue into another one around the current song: drop everything outside [keep], then add [before]
     * in front of what's left and [after] behind it.
     */
    data class Change(val keep: IntRange, val before: List<String>, val after: List<String>)

    /**
     * Keeps the longest run around the song at [index] that is the same in [current] and [target]. A song that isn't
     * in [target] (its file is gone, or its folder was removed) stays, in front of everything else.
     */
    fun change(current: List<String>, index: Int, target: List<String>): Change {
        val at = target.indexOf(current[index])
        if (at < 0) return Change(index..index, emptyList(), target)
        var back = 0
        while (index - back > 0 && at - back > 0 && current[index - back - 1] == target[at - back - 1]) back++
        var ahead = 0
        while (index + ahead < current.lastIndex && at + ahead < target.lastIndex && current[index + ahead + 1] == target[at + ahead + 1]) ahead++
        return Change(
            keep = (index - back)..(index + ahead),
            before = target.subList(0, at - back),
            after = target.subList(at + ahead + 1, target.size),
        )
    }
}
