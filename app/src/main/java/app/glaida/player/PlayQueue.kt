package app.glaida.player

import kotlin.random.Random

/** Works out which files are in the queue, and how to change it without touching the song that's playing. */
object PlayQueue {
    /** Every folder's files in the folders' order, each file once. */
    fun allFolders(folders: List<List<String>>): List<String> = folders.flatten().distinct()

    /**
     * Where to start once the songs that aren't [there] are left out: still at the song at [start], or if that one is gone
     * too, at the next one that's left.
     */
    fun startAmong(there: List<Boolean>, start: Int): Int =
        there.take(start).count { it }.coerceAtMost((there.count { it } - 1).coerceAtLeast(0))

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

    /**
     * [target] with the songs that were put in the [current] queue by hand, which no change of the mode may lose. Each
     * follows the song it's behind now, and none is there twice.
     */
    fun withAdded(current: List<String>, added: Set<String>, target: List<String>): List<String> {
        val own = target.filter { it !in added }
        val places = own.toSet()
        val behind = mutableMapOf<String?, List<String>>()
        var last: String? = null
        for (song in current) {
            if (song in added) behind[last] = behind[last].orEmpty() + song
            else if (song in places) last = song
        }
        return behind[null].orEmpty() + own.flatMap { listOf(it) + behind[it].orEmpty() }
    }

    /**
     * The song whose folder the queue was made from: the one at [index], or the closest one that wasn't [added] by hand.
     * Null when all of them were.
     */
    fun folderSong(current: List<String>, added: Set<String>, index: Int): String? =
        (index downTo 0).firstOrNull { current[it] !in added }?.let(current::get)
            ?: current.drop(index + 1).firstOrNull { it !in added }

    /**
     * The shuffled [order] for a queue that now has the songs in [queue]. Those that were there keep their turn, so none that
     * was heard already comes again. New ones get a random turn after the [current] song.
     */
    fun reshuffle(order: List<String>, current: String, queue: List<String>, random: Random = Random): List<String> {
        val songs = queue.toSet()
        val kept = order.filter { it in songs }
        val heard = kept.indexOf(current) + 1
        val ahead = kept.drop(heard).toMutableList()
        (songs - kept.toSet()).forEach { ahead.add(random.nextInt(ahead.size + 1), it) }
        return kept.take(heard) + ahead
    }

    /**
     * The songs in [queue] with each [folder] in one piece, and the [folders], the [songs] in them or both mixed. What is in
     * [kept] keeps its turn, as in [reshuffle]: with only the [current] song there, it's the first to play of everything mixed.
     */
    fun inFolders(
        queue: List<String>, kept: List<String>, current: String, songs: Boolean, folders: Boolean, random: Random = Random,
        folder: (String) -> String = { it.substringBeforeLast('/') },
    ): List<String> {
        val all = queue.groupBy(folder)
        val before = kept.groupBy(folder)
        val names = all.keys.toList()
        return (if (folders) reshuffle(before.keys.toList(), folder(current), names, random) else names).flatMap { name ->
            val own = all.getValue(name)
            if (songs) reshuffle(before[name].orEmpty(), current, own, random) else own
        }
    }

    /** The songs [added] by hand that play right after the [current] one, and those that play at the very end. */
    fun handPlaced(order: List<String>, current: String, added: Set<String>): Pair<List<String>, List<String>> {
        val rest = order.drop(order.indexOf(current) + 1)
        val next = rest.takeWhile { it in added }
        return next to rest.drop(next.size).takeLastWhile { it in added }
    }

    /** The playing [order] with [next] right after the [current] song and [last] at the end. */
    fun arrange(order: List<String>, current: String, next: List<String>, last: List<String>): List<String> {
        val placed = (next + last).toSet()
        val rest = order.filter { it !in placed }
        val at = rest.indexOf(current) + 1
        return rest.take(at) + next + rest.drop(at) + last
    }
}
