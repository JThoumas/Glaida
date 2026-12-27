package app.glaida.ui.folders

import app.glaida.data.NewCover
import app.glaida.data.SongDetails.Tag
import app.glaida.data.TagChanges
import java.io.Serializable

/** What's typed on the page that edits tags, and the cover that was chosen there. Nothing of it is saved in a song yet. */
internal data class TagDraft(val typed: Map<Tag, String> = emptyMap(), val cover: NewCover? = null) : Serializable {
    val isEmpty get() = typed.isEmpty() && cover == null

    /** [start] is what the fields show without the draft, from [TagForm.start]. */
    fun changes(start: Map<Tag, String?>) = TagChanges(TagForm.changes(start, typed), cover)
}

/** One draft for [all] songs, and an [own] one for each song that's edited separately, by its path. */
internal data class TagDrafts(val all: TagDraft = TagDraft(), val own: Map<String, TagDraft> = emptyMap()) : Serializable {
    /** The draft that counts for the song at [path]. */
    operator fun get(path: String): TagDraft = own[path] ?: all

    /** Changes the draft that counts for the song at [path], so for one that isn't separate it's the draft of all. */
    fun with(path: String, draft: TagDraft) = if (path in own) copy(own = own + (path to draft)) else copy(all = draft)

    /** The song at [path] goes on with the changes made for all so far. [start] is what the fields of all songs show at first. */
    fun separate(path: String, start: Map<Tag, String?>): TagDrafts {
        val now = all.changes(start)
        return copy(own = own + (path to TagDraft(now.tags, now.cover)))
    }

    /** The song at [path] gets what all get again, and loses its own draft. */
    fun join(path: String) = copy(own = own - path)

    /** What to save in each of [songs], which are the tags by path. Songs that stay as they are aren't in it. */
    fun changes(songs: Map<String, Map<Tag, String>>): Map<String, TagChanges> {
        val shared = all.changes(TagForm.start(songs.values.toList()))
        return songs.mapValues { (path, tags) -> own[path]?.changes(TagForm.start(listOf(tags))) ?: shared }.filterValues { !it.isEmpty }
    }
}
