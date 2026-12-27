package app.glaida.ui.folders

import app.glaida.data.SongDetails.Tag
import app.glaida.data.TagWriter

/** The fields for editing tags. A track or disc is "3/12" here, as in [app.glaida.data.TagChanges]. */
internal object TagForm {
    /** What each of several songs has for itself, so one text for all would be wrong. */
    private val OWN = setOf(Tag.Title, Tag.Track, Tag.Lyrics)

    fun fields(songs: Int): List<Tag> = if (songs == 1) TagWriter.EDITABLE else TagWriter.EDITABLE - OWN

    fun isNumber(tag: Tag) = tag == Tag.Track || tag == Tag.Disc

    /** What the fields show at first: what all of [songs] have, or null where they differ. */
    fun start(songs: List<Map<Tag, String>>): Map<Tag, String?> = fields(songs.size).associateWith { tag ->
        songs.map { s -> s[tag].orEmpty().let { if (isNumber(tag)) it.replace(" of ", "/") else it } }.distinct().singleOrNull()
    }

    /** What to save of the [typed] texts. A field where the songs differ stays as it is while it's empty. */
    fun changes(start: Map<Tag, String?>, typed: Map<Tag, String>): Map<Tag, String> =
        typed.mapValues { (tag, text) -> if (isNumber(tag)) number(text) else text.trim() }
            .filter { (tag, text) -> tag in start && text != start[tag].orEmpty() }

    /** Without zeros in front. A total alone means nothing. */
    private fun number(text: String): String {
        fun known(s: String) = s.filter { it in '0'..'9' }.trimStart('0')
        val n = known(text.substringBefore('/'))
        val total = known(text.substringAfter('/', ""))
        return if (n.isEmpty() || total.isEmpty()) n else "$n/$total"
    }
}
