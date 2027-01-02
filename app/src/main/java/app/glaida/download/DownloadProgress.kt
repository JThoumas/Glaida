package app.glaida.download

import androidx.annotation.StringRes
import app.glaida.R
import app.glaida.data.UiText
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.util.Locale

/** One line of progress from yt-dlp or aria2c. Sizes are in bytes, speeds in bytes a second, times in seconds. */
internal sealed interface ProgressEvent {
    /**
     * yt-dlp starts on a video. [index] and [count] are null outside a playlist. [parts] is 2 for separate video and sound.
     * [file] is where it goes, but the ending can still change.
     */
    data class Item(
        val index: Int?, val count: Int?, val key: String, val id: String,
        val bytes: Long?, val parts: Int, val listTitle: String?, val thumbnail: String?, val file: String?, val title: String,
    ) : ProgressEvent

    /** How far one part is. [id] is null for aria2c, which doesn't know which video it works for. */
    data class Bytes(val id: String?, val finished: Boolean, val done: Long?, val total: Long?, val speed: Double?, val eta: Long?) : ProgressEvent

    /** What happens to the file after its download, by yt-dlp's name for it. */
    data class Step(val id: String, val name: String) : ProgressEvent

    companion object {
        private const val ITEM = "@glaida-item|"
        private const val BYTES = "@glaida-dl|"
        private const val STEP = "@glaida-pp|"

        /**
         * Makes yt-dlp print the lines [parse] reads. The text after "|" in a field is what it prints for an unknown value.
         * There are tabs around the titles, because "|" is common in them.
         */
        fun request(r: YoutubeDLRequest) {
            r.addOption("--no-quiet") // --print alone would hide what it's doing
            r.addOption(
                "--print",
                "before_dl:$ITEM%(playlist_index|)s|%(n_entries|)s|%(extractor_key)s|%(id)s|%(filesize,filesize_approx|)s|%(format_id|)s|%(playlist_title|)s\t%(thumbnail|)s\t%(filename|)s\t%(title)s",
            )
            r.addOption(
                "--progress-template",
                "download:$BYTES%(info.id)s|%(progress.status)s|%(progress.downloaded_bytes|)s|" +
                    "%(progress.total_bytes,progress.total_bytes_estimate|)s|%(progress.speed|)s|%(progress.eta|)s",
            )
            r.addOption("--progress-template", "postprocess:$STEP%(info.id)s|%(progress.status)s|%(progress.postprocessor)s")
        }

        fun parse(line: String): ProgressEvent? = when {
            // Not at the start only, because aria2c may leave its last line open.
            ITEM in line -> item(line.substringAfter(ITEM).split('|', limit = 7))
            BYTES in line -> bytes(line.substringAfter(BYTES).split('|'))
            STEP in line -> line.substringAfter(STEP).split('|').takeIf { it.size == 3 }?.let { Step(it[0], it[2]) }
            line.startsWith("[#") || line.startsWith("[DL:") -> aria(line)
            else -> null
        }

        private fun item(f: List<String>): Item? {
            val (listTitle, thumbnail, file, title) = f.getOrNull(6)?.split('\t', limit = 4)?.takeIf { it.size == 4 } ?: return null
            return Item(
                index = f[0].toIntOrNull(), count = f[1].toIntOrNull(), key = PlaylistSync.archiveKey(f[2], f[3]), id = f[3],
                bytes = number(f[4]), parts = f[5].count { it == '+' } + 1, listTitle = listTitle.ifBlank { null },
                thumbnail = thumbnail.ifBlank { null }, file = file.ifBlank { null }, title = title,
            )
        }

        private fun bytes(f: List<String>): Bytes? {
            if (f.size < 6) return null
            return Bytes(f[0], f[1] == "finished", number(f[2]), number(f[3]), f[4].toDoubleOrNull(), number(f[5]))
        }

        /** Sizes may be estimates with decimals. */
        private fun number(s: String): Long? = s.toDoubleOrNull()?.toLong()

        private val ariaSize = Regex("""^\[#\w+ ([\d.]+\w*B)/([\d.]+\w*B)""")
        private val ariaSpeed = Regex("""\bDL:([\d.]+\w*B)""")
        private val ariaEta = Regex("""\bETA:(?:(\d+)h)?(?:(\d+)m)?(?:(\d+)s)?""")

        /** "[#923958 2.1MiB/3.2MiB(65%) CN:3 DL:685KiB ETA:1s]", or "[DL:1.5MiB][#…][#…]" while it loads several fragments. */
        private fun aria(line: String): Bytes {
            val size = ariaSize.find(line)?.groupValues
            val eta = ariaEta.find(line)?.groupValues?.drop(1)?.map { it.toLongOrNull() ?: 0 }?.let { (h, m, s) -> h * 3600 + m * 60 + s }
            return Bytes(
                null, false, size?.get(1)?.let(::ariaBytes)?.toLong(), size?.get(2)?.let(::ariaBytes)?.toLong()?.takeIf { it > 0 },
                ariaSpeed.find(line)?.groupValues?.get(1)?.let(::ariaBytes), eta,
            )
        }

        private fun ariaBytes(s: String): Double? {
            val value = s.takeWhile { it.isDigit() || it == '.' }.toDoubleOrNull() ?: return null
            return value * when (s.dropWhile { it.isDigit() || it == '.' }) { "KiB" -> KB; "MiB" -> KB * KB; "GiB" -> KB * KB * KB; else -> 1.0 }
        }
    }
}

private const val KB = 1024.0

/** What a download shows. [percent] is 0 to 100; [title] and [thumbnail] are null until yt-dlp has said them. */
internal data class ProgressView(
    val percent: Float, val indeterminate: Boolean, val text: UiText,
    val items: List<TaskItem>, val title: String?, val thumbnail: String?, val isPlaylist: Boolean,
)

/**
 * Turns yt-dlp's output into what a download shows. [items] are the songs it's expected to try, in order, or empty when
 * that isn't known, and then the list fills in as they start.
 */
internal class ProgressTracker(items: List<TaskItem>, private val isVideo: Boolean, private val clock: () -> Long = System::currentTimeMillis) {
    private val began = clock()
    private var items = items
    private val known = items.isNotEmpty()

    /** The place in [items] of the song being downloaded, or -1 between two songs. */
    private var current = -1
    private var event: ProgressEvent.Item? = null
    /** Songs that are over, whatever came of them. */
    private var passed = 0
    /** The places in the playlist of the songs that YouTube refused, but may give the normal way. */
    private val refused = linkedSetOf<Int>()
    /** Songs that took time to download, for the time left. */
    private var loaded = 0

    // The song being downloaded. Its video and sound are separate parts.
    private var partsDone = 0
    private var bytesDone = 0L
    private var bytes: ProgressEvent.Bytes? = null
    private var fraction = 0f
    private var step: UiText? = null

    /** What it does before the first song starts. */
    private var stage = Stage.Starting

    /** The archive key of the song being downloaded. */
    val key: String? get() = event?.key.takeIf { current >= 0 }

    /** Where the last song that started goes, but the ending can still change. */
    val file: String? get() = event?.file

    /** The last line changed nothing but the numbers, so it can go unseen. */
    var onlyNumbers = false; private set

    /** Whether [line] was progress. */
    fun accept(line: String): Boolean {
        val e = ProgressEvent.parse(line)
        onlyNumbers = e is ProgressEvent.Bytes && !e.finished
        when (e) {
            null -> return message(line)
            is ProgressEvent.Item -> start(e)
            is ProgressEvent.Bytes -> if (current >= 0 && (e.id == null || e.id == event?.id)) load(e)
            is ProgressEvent.Step -> if (current >= 0 && e.id == event?.id && e.name != "ThumbnailsConvertor") {
                step = if (e.name == "ExtractAudio" || e.name == "VideoConvertor") UiText(R.string.progress_converting) else SAVING
                fraction = 1f
            }
        }
        return true
    }

    /** What yt-dlp says about itself, such as "[youtube] jNQXAC9IVRw: Downloading webpage". False for errors and other text. */
    private fun message(line: String): Boolean {
        if (!line.startsWith("[")) return false
        val now = if ("[jsc:" in line) Stage.Preparing else Stage.Reading
        val isNew = event == null && now > stage
        if (isNew) stage = now
        onlyNumbers = !isNew
        return true
    }

    private fun start(e: ProgressEvent.Item) {
        val waiting = { i: TaskItem -> i.status == ItemStatus.Waiting }
        var at = items.indexOfFirst { it.key == e.key && it.index == e.index }
        if (at < 0) at = items.indexOfFirst { it.key == e.key && waiting(it) }
        if (at < 0 && e.index != null) at = items.indexOfFirst { it.index == e.index && waiting(it) }
        if (at < 0) {
            items = items + TaskItem(e.index ?: (items.size + 1), e.title, e.key)
            at = items.lastIndex
        }
        // yt-dlp goes through a playlist in order and says nothing about a song it passes over, such as an archived one.
        items = items.mapIndexed { i, item ->
            when {
                i == at -> item.copy(title = e.title, status = ItemStatus.Downloading, reason = null)
                i < at && item.status.open -> item.copy(status = ItemStatus.Skipped)
                else -> item
            }
        }
        current = at
        passed = if (known) over() else (e.index ?: (at + 1)) - 1
        event = e
        partsDone = 0; bytesDone = 0; bytes = null; fraction = 0f; step = null
    }

    private fun load(e: ProgressEvent.Bytes) {
        bytes = e
        val now = if ((e.total ?: 0) > 0) partFraction(e) else 0f
        if (e.finished) {
            partsDone++
            bytesDone += e.done ?: e.total ?: 0
            bytes = null
        }
        fraction = maxOf(fraction, now).coerceAtMost(1f)
    }

    private fun partFraction(e: ProgressEvent.Bytes): Float {
        val all = size(e)
        if (all != null) return (bytesDone + (e.done ?: 0)).toFloat() / all
        val part = (e.done ?: 0).toFloat() / (e.total ?: 1)
        return (partsDone + part) / maxOf(event?.parts ?: 1, partsDone + 1)
    }

    /** The size of the whole song. The part being downloaded may know better than the guess made at the start. */
    private fun size(e: ProgressEvent.Bytes): Long? {
        val part = e.total?.takeIf { it > 0 }
        val whole = event?.bytes?.takeIf { it > 0 }
        // Without a guess, the size of the first part would pass for the size of everything.
        if (whole == null) return part?.takeIf { (event?.parts ?: 1) <= partsDone + 1 }?.plus(bytesDone)
        // aria2c rounds its sizes, so a small difference isn't one.
        return if (part != null && bytesDone + part > whole * 1.05) bytesDone + part else whole
    }

    /** The song being downloaded is in the folder now, or was there already. */
    fun saved(isNew: Boolean) {
        if (current < 0) return
        if (isNew) loaded++
        end(current, if (isNew) ItemStatus.Done else ItemStatus.There, if (isNew) null else UiText(R.string.already_in_this_folder))
    }

    /** An error line of yt-dlp, such as "ERROR: [youtube] BaW_jenozKc: Private video". */
    fun error(line: String) {
        val named = items.indexOfFirst { it.status.open && it.key != null && PlaylistSync.isAbout(line, it.key) }
        val at = if (named >= 0) named else current
        if (at < 0) return
        if (ShortRoute.isRefused(line)) refused += items[at].index
        end(at, if (PlaylistSync.isGone(line)) ItemStatus.Unavailable else ItemStatus.Failed, UiText.Plain(PlaylistSync.message(line)))
    }

    /** Has the songs that YouTube refused wait again, and returns their places in the playlist. */
    fun retryRefused(): List<Int> {
        val again = refused.sorted()
        refused.clear()
        items = items.map { if (it.index in again) it.reset() else it }
        if (known) passed = over()
        return again
    }

    private fun over() = items.count { !it.status.open }

    private fun end(at: Int, status: ItemStatus, reason: UiText?) {
        items = items.mapIndexed { i, item -> if (i == at) item.copy(status = status, reason = reason) else item }
        passed = if (known) over() else passed + 1
        if (at == current) current = -1
    }

    /** yt-dlp is done, so songs that never started were skipped. */
    fun finish() {
        current = -1
        items = items.map { if (it.status.open) it.copy(status = ItemStatus.Skipped) else it }
    }

    fun view(): ProgressView {
        val e = event
        val isPlaylist = known || (e?.index != null && (e.count ?: 0) > 1)
        val title = if (isPlaylist) e?.listTitle else e?.title
        if (!isPlaylist) {
            val text = when {
                e == null -> stage.text
                step != null || partsDone >= e.parts -> step ?: SAVING
                else -> UiText.joined(percent(), sizes(), speed(), left())
                    ?: UiText(R.string.progress_downloading)
            }
            return ProgressView(fraction * 100, fraction <= 0 || fraction >= 1, text, items, title, e?.thumbnail, false)
        }
        val total = maxOf(items.size, if (known) 0 else e?.count ?: 0)
        val place = UiText(if (isVideo) R.string.progress_video else R.string.progress_song, (passed + 1).coerceAtMost(total), total)
        val song = when {
            e == null || current < 0 -> null
            step != null || partsDone >= e.parts -> step ?: SAVING
            else -> percent()
        }
        val text = UiText.joined(place, song, speed(), playlistLeft(total)) ?: place
        val done = passed + if (current >= 0) fraction else 0f
        return ProgressView(done / total * 100, done <= 0, text, items, title, e?.thumbnail, true)
    }

    /** How far the current song is. */
    private fun percent(): UiText? = (fraction * 100).toInt().takeIf { fraction > 0 }?.let { UiText(R.string.percent, it) }

    private fun sizes(): UiText? {
        val e = bytes ?: return null
        val done = bytesDone + (e.done ?: return null)
        val all = size(e) ?: return Sizes.one(done)
        return Sizes.of(done.coerceAtMost(all), all)
    }

    private fun speed(): UiText? = bytes?.speed?.takeIf { it >= 1 && current >= 0 }?.let { UiText(R.string.progress_speed, Sizes.one(it.toLong())) }

    private fun left(): UiText? {
        val e = bytes ?: return null
        val speed = e.speed ?: 0.0
        val all = size(e)
        val sec = if (all != null && speed > 0) ((all - bytesDone - (e.done ?: 0)) / speed).toLong() else e.eta
        // aria2c's own time is steadier than one from its rounded sizes.
        return (if (e.id == null && e.eta != null && (event?.parts ?: 1) == 1) e.eta else sec)?.takeIf { it > 0 }?.let { UiText(R.string.progress_time_left, clockTime(it)) }
    }

    /** From the average time per song so far, which includes looking it up and converting it. Null for less than a minute. */
    private fun playlistLeft(total: Int): UiText? {
        if (loaded == 0) return null
        val part = if (current >= 0) fraction else 0f
        val sec = (clock() - began) / 1000.0 / (loaded + part) * (total - passed - part)
        val min = Math.round(sec / 60)
        return when {
            min < 1 -> null
            min < 60 -> UiText(R.string.progress_minutes_left, min)
            else -> UiText(R.string.progress_hours_left, min / 60, min % 60)
        }
    }

    private fun clockTime(sec: Long): String =
        if (sec >= 3600) "%d:%02d:%02d".format(Locale.ROOT, sec / 3600, sec % 3600 / 60, sec % 60) else "%d:%02d".format(Locale.ROOT, sec / 60, sec % 60)
}

private val SAVING = UiText(R.string.progress_saving)

private enum class Stage(@StringRes id: Int) {
    Starting(R.string.progress_starting), Reading(R.string.progress_reading),
    /** Works out YouTube's player script, which takes long when the script is new. */
    Preparing(R.string.progress_preparing);

    val text = UiText(id)
}

private object Sizes {
    private val units = listOf(R.string.size_b, R.string.size_kb, R.string.size_mb, R.string.size_gb)
    private val ofUnits = listOf(R.string.sizes_b, R.string.sizes_kb, R.string.sizes_mb, R.string.sizes_gb)

    private fun unit(bytes: Long): Int {
        var v = bytes.toDouble(); var i = 0
        while (v >= KB && i < units.lastIndex) { v /= KB; i++ }
        return i
    }

    /** Small numbers get a decimal, so they still move. */
    private fun number(bytes: Long, unit: Int): UiText {
        val v = bytes / Math.pow(KB, unit.toDouble())
        return UiText.Number(v, if (unit <= 1 || v >= 9.95) 0 else 1)
    }

    fun one(bytes: Long) = unit(bytes).let { UiText(units[it], number(bytes, it)) }

    /** "5.2 of 12 MB" */
    fun of(done: Long, all: Long) = unit(all).let { UiText(ofUnits[it], number(done, it), number(all, it)) }
}

/** How a download ended: "Saved", or "Saved 31 files · 1 unavailable". [errors] is whether yt-dlp reported any. */
internal fun savedText(files: Int, items: List<TaskItem>, errors: Boolean): UiText {
    val unavailable = items.count { it.status == ItemStatus.Unavailable }
    val failed = items.count { it.status == ItemStatus.Failed }
    val saved = if (files == 1) UiText(R.string.saved) else UiText.count(R.plurals.saved_files, files)
    return UiText.joined(
        saved,
        UiText.count(R.plurals.songs_unavailable, unavailable).takeIf { unavailable > 0 },
        UiText.count(R.plurals.songs_failed, failed).takeIf { failed > 0 },
        UiText(R.string.some_items_skipped).takeIf { errors && unavailable + failed == 0 },
    ) ?: saved
}

/**
 * The songs a download of [entries] will try, or an empty list when that can't be told: for a channel's tabs, which are
 * playlists themselves, and for a [choice] of numbers that isn't as simple as "1,3,5-7".
 */
internal fun taskItems(entries: List<PlaylistEntry>, choice: String?): List<TaskItem> {
    if (entries.any { it.archiveKey == null }) return emptyList()
    val ranges = choice?.takeIf { it.isNotBlank() }?.split(',')?.map { part ->
        val m = Regex("""\s*(\d+)(?:\s*[-:]\s*(\d+))?\s*""").matchEntire(part) ?: return emptyList()
        // Null for a number too large for a playlist, too.
        val first = m.groupValues[1].toIntOrNull() ?: return emptyList()
        first..(if (m.groupValues[2].isEmpty()) first else m.groupValues[2].toIntOrNull() ?: return emptyList())
    }
    return entries.filter { e -> ranges == null || ranges.any { e.index in it } }.map { TaskItem(it.index, it.title, it.archiveKey) }
}
