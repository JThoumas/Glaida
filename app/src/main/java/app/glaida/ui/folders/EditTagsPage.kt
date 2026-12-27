package app.glaida.ui.folders

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.glaida.data.MediaInfo
import app.glaida.data.NewCover
import app.glaida.data.PickedCover
import app.glaida.data.SongDetails
import app.glaida.data.SongDetails.Tag
import app.glaida.data.SongEdit
import app.glaida.data.TagChanges
import app.glaida.data.TagWriter
import app.glaida.data.editSongs
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.count
import app.glaida.ui.player.Artwork
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/** What the songs have before anything is changed. */
private class Loaded(val tags: Map<Tag, String?>, val hasCover: Boolean, val pictures: List<String>)

/** Why the tags of a file can't be edited, for the buttons that are off. */
internal const val CANT_EDIT = "The tags of this format can't be changed"

/**
 * For changing the tags and the cover of [files]. Of several, only what's changed here is saved to all of them. A dialog as
 * large as the screen, because it also opens over the player. [onSaved] is called when saving starts, and [onDismiss] always.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditTagsPage(files: List<File>, onDismiss: () -> Unit, onSaved: () -> Unit = {}) {
    val app = LocalApp.current
    val songs = remember(files) { files.filter { TagWriter.canEdit(it.name) } }
    val one = songs.singleOrNull()
    val loaded by produceState<Loaded?>(null, songs) { value = load(app, songs) }
    var typed by rememberSaveable { mutableStateOf(mapOf<Tag, String>()) }
    var cover by rememberSaveable { mutableStateOf<NewCover?>(null) }
    // The picture that was just picked, until it has become a [cover]. Saving earlier would leave it out.
    var picked by rememberSaveable { mutableStateOf<Uri?>(null) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    val changes = loaded?.let { TagChanges(TagForm.changes(it.tags, typed), cover) } ?: TagChanges()
    fun close() { if (changes.isEmpty && picked == null) onDismiss() else leaving = true }

    val ctx = LocalContext.current
    LaunchedEffect(picked) {
        val picture = PickedCover.load(ctx, picked ?: return@LaunchedEffect)
        if (picture != null) cover = picture else Toast.makeText(ctx, "Couldn't open this picture", Toast.LENGTH_LONG).show()
        picked = null
    }

    Dialog(::close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(
            Modifier.fillMaxSize().imePadding(),
            topBar = {
                TopAppBar(
                    { Text(if (songs.size == 1) "Edit tags" else "Edit ${count(songs.size, "song")}") },
                    navigationIcon = { IconButton(::close) { Icon(Icons.Rounded.Close, "Close") } },
                    actions = {
                        TextButton({ app.editSongs(songs, changes); onSaved(); onDismiss() }, enabled = !changes.isEmpty && picked == null) { Text("Save") }
                    },
                )
            },
        ) { pad ->
            val start = loaded
            if (start == null) Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else Box(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = Dimens.Gutter).padding(bottom = Dimens.Gutter),
                    verticalArrangement = Arrangement.spacedBy(Dimens.Gap),
                ) {
                    val hint = listOfNotNull(
                        "Only what you change is saved to all of them.".takeIf { one == null },
                        (files.size - songs.size).takeIf { it > 0 }?.let { "${count(it, "file")} can't be changed because of the format." },
                    )
                    if (hint.isNotEmpty()) Text(
                        hint.joinToString(" "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    CoverField(one, start, cover, picked != null, { picked = it }) { cover = it }
                    for (tag in TagForm.fields(songs.size)) {
                        val text = typed[tag] ?: start.tags[tag].orEmpty()
                        fun type(new: String) { typed = typed + (tag to new) }
                        val hidden = start.tags[tag] == null && text.isEmpty()
                        if (TagForm.isNumber(tag)) NumberField(tag, text, hidden, ::type) else TagField(tag, text, hidden, ::type)
                    }
                }
            }
        }
        if (leaving) AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text("Discard your changes?") },
            text = { Text("They haven't been saved yet.") },
            confirmButton = { TextButton({ leaving = false; onDismiss() }) { Text("Discard") } },
            dismissButton = { TextButton({ leaving = false }) { Text("Keep editing") } },
        )
    }
}

/** A song that can't be read counts as one without tags, or the page would never open. */
private suspend fun load(app: android.content.Context, songs: List<File>): Loaded = coroutineScope {
    val turns = Semaphore(4)
    val details = songs.map { async { turns.withPermit { runCatching { SongDetails.load(app, it) }.getOrDefault(SongDetails()) } } }.awaitAll()
    val pictures = withContext(Dispatchers.IO) { SongEdit.pictures(songs).map { it.name } }
    Loaded(TagForm.start(details.map { it.tags }), details.any { it.cover != null }, pictures)
}

/** Below the field, because a hint inside it only shows once it's tapped. */
private fun different(mixed: Boolean): (@Composable () -> Unit)? = if (mixed) ({ Text("Different values") }) else null

/** One of the text fields. [mixed] says that the songs differ in it. */
@Composable
private fun TagField(tag: Tag, text: String, mixed: Boolean, onChange: (String) -> Unit) {
    val long = tag == Tag.Lyrics || tag == Tag.Comment
    OutlinedTextField(
        text, { new -> onChange(if (tag == Tag.Year) new.filter { it in '0'..'9' }.take(4) else new) }, Modifier.fillMaxWidth(),
        label = { Text(tag.label) }, supportingText = different(mixed),
        singleLine = !long, minLines = if (tag == Tag.Lyrics) 3 else 1, maxLines = if (long) 12 else 1,
        keyboardOptions = when (tag) {
            Tag.Year -> KeyboardOptions(keyboardType = KeyboardType.Number)
            Tag.Comment, Tag.Lyrics -> KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
            else -> KeyboardOptions(capitalization = KeyboardCapitalization.Words)
        },
    )
}

/** A track or disc with how many there are. */
@Composable
private fun NumberField(tag: Tag, text: String, mixed: Boolean, onChange: (String) -> Unit) {
    val n = text.substringBefore('/')
    val total = text.substringAfter('/', "")
    fun digits(s: String) = s.filter { it in '0'..'9' }.take(4)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
        val keyboard = KeyboardOptions(keyboardType = KeyboardType.Number)
        OutlinedTextField(
            n, { new -> onChange(digits(new).let { if (total.isEmpty()) it else "$it/$total" }) }, Modifier.weight(1f),
            label = { Text(tag.label) }, supportingText = different(mixed), singleLine = true, keyboardOptions = keyboard,
        )
        OutlinedTextField(
            total, { new -> onChange(digits(new).let { if (it.isEmpty()) n else "$n/$it" }) }, Modifier.weight(1f),
            // A total alone can't be saved.
            enabled = n.isNotEmpty(), label = { Text("Of") }, singleLine = true, keyboardOptions = keyboard,
        )
    }
}

/** The cover as it will be, with the buttons to change it. [one] is null for several songs, and [reading] says that a picked picture isn't ready yet. */
@Composable
private fun CoverField(one: File?, start: Loaded, cover: NewCover?, reading: Boolean, onPick: (Uri) -> Unit, onChange: (NewCover?) -> Unit) {
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> if (uri != null) onPick(uri) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gutter)) {
        val shape = RoundedCornerShape(12.dp)
        if (cover is NewCover.Picture) AsyncImage(cover.jpeg, "New cover", Modifier.size(112.dp).clip(shape), contentScale = ContentScale.Crop)
        else if (cover == null && one != null) Artwork(one.path, 112.dp, corner = 12.dp)
        else Box(Modifier.size(112.dp).clip(shape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(56.dp))
        }
        Column(Modifier.weight(1f)) {
            Row {
                TextButton({ picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }, enabled = !reading) { Text("Change cover") }
                if (cover != null) TextButton({ onChange(null) }) { Text("Undo") }
                else if (start.hasCover) TextButton({ onChange(NewCover.None) }) { Text("Remove") }
            }
            val note = when {
                cover == NewCover.None && start.pictures.isNotEmpty() -> when {
                    one != null -> "The cover is removed, and the file ${start.pictures.first()} next to the song is deleted."
                    else -> "The covers are removed, and ${count(start.pictures.size, "picture file")} next to the songs ${if (start.pictures.size == 1) "is" else "are"} deleted."
                }
                cover == NewCover.None -> if (one != null) "The cover is removed." else "The covers of all these songs are removed."
                cover != null && one == null -> "All these songs get this cover."
                cover == null && one == null -> "Each song keeps its cover."
                else -> null
            }
            if (note != null) Text(
                note, Modifier.padding(horizontal = Dimens.Gap), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
