package app.glaida.ui.folders

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.runtime.key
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.glaida.R
import app.glaida.data.MediaFiles
import app.glaida.data.NewCover
import app.glaida.data.PickedCover
import app.glaida.data.SongDetails
import app.glaida.data.SongDetails.Tag
import app.glaida.data.SongEdit
import app.glaida.data.TagChanges
import app.glaida.data.TagWriter
import app.glaida.data.UiText
import app.glaida.data.editSongs
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.SwitchLine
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

/** What a song has before anything is changed. */
private class Loaded(val tags: Map<Tag, String>, val hasCover: Boolean)

/** Why the tags of a file can't be edited, for the buttons that are off. */
@StringRes internal val CANT_EDIT = R.string.cannot_edit_tags

/**
 * For changing the tags and the covers of [files]. With several, a change is for all of them, except for those that are set
 * to be edited separately. A dialog as large as the screen, because it also opens over the player. [onSaved] is called when
 * saving starts, and [onDismiss] always.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditTagsPage(files: List<File>, onDismiss: () -> Unit, onSaved: () -> Unit = {}) {
    val app = LocalApp.current
    val songs = remember(files) { files.distinct().filter { TagWriter.canEdit(it.name) } }
    val loaded by produceState<Map<String, Loaded>?>(null, songs) { value = load(app, songs) }
    var drafts by rememberSaveable { mutableStateOf(TagDrafts()) }
    // The picture that was just picked and the song it was picked on, until it's in the draft. Saving earlier would leave it out.
    var picked by rememberSaveable { mutableStateOf<Uri?>(null) }
    var pickedOn by rememberSaveable { mutableStateOf("") }
    var leaving by rememberSaveable { mutableStateOf(false) }
    val changes = remember(loaded, drafts) { loaded?.let { all -> drafts.changes(all.mapValues { it.value.tags }) }.orEmpty() }
    fun close() { if (changes.isEmpty() && picked == null) onDismiss() else leaving = true }

    val ctx = LocalContext.current
    LaunchedEffect(picked) {
        val picture = PickedCover.load(ctx, picked ?: return@LaunchedEffect)
        if (picture != null) drafts = drafts.with(pickedOn, drafts[pickedOn].copy(cover = picture))
        else Toast.makeText(ctx, UiText(R.string.could_not_open_picture).text(ctx), Toast.LENGTH_LONG).show()
        picked = null
    }

    Dialog(::close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(
            Modifier.fillMaxSize().imePadding(),
            topBar = {
                TopAppBar(
                    { Text(if (songs.size == 1) stringResource(R.string.edit_tags) else pluralStringResource(R.plurals.edit_songs, songs.size, songs.size)) },
                    navigationIcon = { IconButton(::close) { Icon(Icons.Rounded.Close, stringResource(R.string.close)) } },
                    actions = {
                        TextButton(
                            { app.editSongs(changes.mapKeys { File(it.key) }); onSaved(); onDismiss() }, enabled = changes.isNotEmpty() && picked == null,
                        ) { Text(stringResource(R.string.save)) }
                    },
                )
            },
        ) { pad ->
            val start = loaded
            if (start == null) Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else Box(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(bottom = Dimens.Gutter), verticalArrangement = Arrangement.spacedBy(Dimens.Gap),
                ) {
                    val skipped = files.distinct().size - songs.size
                    if (skipped > 0) Text(
                        pluralStringResource(R.plurals.files_cannot_change, skipped, skipped), Modifier.padding(horizontal = Dimens.Gutter),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val pager = rememberPagerState { songs.size }
                    if (songs.size > 1) SongPager(pager, songs, start, drafts, changes)
                    val song = songs[pager.currentPage.coerceIn(songs.indices)]
                    Column(Modifier.padding(horizontal = Dimens.Gutter), verticalArrangement = Arrangement.spacedBy(Dimens.Gap)) {
                        Draft(
                            song, songs, start, drafts, picked != null,
                            onPick = { pickedOn = song.path; picked = it },
                            onRevert = { picked = null; drafts = drafts.with(song.path, TagDraft()) },
                        ) { drafts = it }
                    }
                }
            }
        }
        if (leaving) AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text(stringResource(R.string.discard_changes)) },
            text = { Text(stringResource(R.string.changes_not_saved)) },
            confirmButton = { TextButton({ leaving = false; onDismiss() }) { Text(stringResource(R.string.discard)) } },
            dismissButton = { TextButton({ leaving = false }) { Text(stringResource(R.string.keep_editing)) } },
        )
    }
}

/** A song that can't be read counts as one without tags, or the page would never open. */
private suspend fun load(app: Context, songs: List<File>): Map<String, Loaded> = coroutineScope {
    val turns = Semaphore(4)
    songs.map { song ->
        async {
            val details = turns.withPermit { runCatching { SongDetails.load(app, song) }.getOrDefault(SongDetails()) }
            song.path to Loaded(details.tags, details.cover != null)
        }
    }.awaitAll().toMap()
}

/** Width of a song to swipe to. */
private val COVER = 176.dp

/** The songs as they will be, to swipe through. */
@Composable
private fun SongPager(pager: PagerState, songs: List<File>, start: Map<String, Loaded>, drafts: TagDrafts, changes: Map<String, TagChanges>) {
    // The song in the middle is the one that's edited, with its neighbours beside it, also on a wide screen.
    BoxWithConstraints {
        HorizontalPager(
            pager, contentPadding = PaddingValues(horizontal = (maxWidth - COVER) / 2), pageSize = PageSize.Fixed(COVER), beyondViewportPageCount = 1,
            pageSpacing = Dimens.Gutter, key = { songs[it].path },
        ) { page ->
            val song = songs[page]
            fun text(tag: Tag) = (changes[song.path]?.tags?.get(tag) ?: start[song.path]?.tags?.get(tag)).orEmpty()
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Cover(song, drafts[song.path].cover, COVER)
                Spacer(Modifier.height(Dimens.Inner))
                Text(text(Tag.Title).ifEmpty { MediaFiles.baseName(song.name) }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                Text(
                    text(Tag.Artist), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.place_of, page + 1, songs.size) + if (song.path in drafts.own) "  ·  " + stringResource(R.string.separate) else "",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Everything that can be changed for [song], or for all [songs] while it isn't edited separately. */
@Composable
private fun ColumnScope.Draft(
    song: File, songs: List<File>, start: Map<String, Loaded>, drafts: TagDrafts, reading: Boolean,
    onPick: (Uri) -> Unit, onRevert: () -> Unit, onChange: (TagDrafts) -> Unit,
) {
    val shared = remember(start) { TagForm.start(start.values.map { it.tags }) }
    val separate = song.path in drafts.own
    // The songs that these fields are for.
    val scope = when {
        separate || songs.size == 1 -> listOf(song)
        else -> songs.filter { it.path !in drafts.own }
    }
    val several = songs.size > 1 && !separate
    val first = if (several) shared else remember(start, song) { TagForm.start(listOf(start[song.path]?.tags.orEmpty())) }
    val draft = drafts[song.path]
    fun change(new: TagDraft) = onChange(drafts.with(song.path, new))

    if (songs.size > 1) {
        Column {
            // Not while a picture is on its way into the draft that counts now.
            SwitchLine(stringResource(R.string.edit_separately), separate, enabled = !reading) { onChange(if (it) drafts.separate(song.path, shared) else drafts.join(song.path)) }
            Text(
                when {
                    separate -> stringResource(R.string.changes_for_separate)
                    drafts.own.isEmpty() ->
                        if (songs.size == 2) stringResource(R.string.changes_for_both) else stringResource(R.string.changes_for_all, songs.size)
                    scope.size == 1 -> stringResource(R.string.changes_for_last)
                    else -> stringResource(R.string.changes_for_others, scope.size)
                },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val bare = songs.filter { drafts[it.path].cover == NewCover.None }
    val pictures by produceState(emptyList<File>(), bare) { value = withContext(Dispatchers.IO) { SongEdit.pictures(bare) } }
    val bases = scope.mapTo(hashSetOf(), SongEdit::base)
    CoverField(
        song.takeIf { songs.size == 1 }, scope.size, draft.cover, scope.any { start[it.path]?.hasCover == true },
        pictures.filter { SongEdit.base(it) in bases }.map { it.name }, reading, onPick,
    ) { change(draft.copy(cover = it)) }
    TextButton(onRevert, Modifier.align(Alignment.End), enabled = !draft.isEmpty) {
        Text(if (several) stringResource(R.string.revert_all) else if (separate) stringResource(R.string.revert_song) else stringResource(R.string.revert))
    }
    // New fields for a song that's edited separately, so the cursor doesn't stay in one of another song.
    key(song.path.takeIf { separate }) {
        for (tag in if (several) TagForm.fields(songs.size) else TagForm.fields(1)) {
            val text = draft.typed[tag] ?: first[tag].orEmpty()
            fun type(new: String) = change(draft.copy(typed = draft.typed + (tag to new)))
            val mixed = first[tag] == null && text.isEmpty()
            if (TagForm.isNumber(tag)) NumberField(tag, text, mixed, ::type) else TagField(tag, text, mixed, ::type)
        }
    }
}

/** Below the field, because a hint inside it only shows once it's tapped. */
private fun different(mixed: Boolean): (@Composable () -> Unit)? = if (mixed) ({ Text(stringResource(R.string.different_values)) }) else null

/** One of the text fields. [mixed] says that the songs differ in it. */
@Composable
private fun TagField(tag: Tag, text: String, mixed: Boolean, onChange: (String) -> Unit) {
    val long = tag == Tag.Lyrics || tag == Tag.Comment
    OutlinedTextField(
        text, { new -> onChange(if (tag == Tag.Year) new.filter { it in '0'..'9' }.take(4) else new) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(tag.label)) }, supportingText = different(mixed),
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
            label = { Text(stringResource(tag.label)) }, supportingText = different(mixed), singleLine = true, keyboardOptions = keyboard,
        )
        OutlinedTextField(
            total, { new -> onChange(digits(new).let { if (it.isEmpty()) n else "$n/$it" }) }, Modifier.weight(1f),
            // A total alone can't be saved.
            enabled = n.isNotEmpty(), label = { Text(stringResource(R.string.number_of)) }, singleLine = true, keyboardOptions = keyboard,
        )
    }
}

/** The cover [song] will have. */
@Composable
private fun Cover(song: File, new: NewCover?, size: Dp) {
    val shape = RoundedCornerShape(12.dp)
    when (new) {
        is NewCover.Picture -> AsyncImage(new.jpeg, stringResource(R.string.new_cover), Modifier.size(size).clip(shape), contentScale = ContentScale.Crop)
        null -> Artwork(song.path, size, corner = 12.dp)
        NewCover.None -> Box(Modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(size / 2))
        }
    }
}

/**
 * The buttons that change the cover of [songs] songs, next to the cover of [one] if it's given. [pictures] are the files that
 * are deleted with it, and [reading] says that a picked picture isn't ready yet.
 */
@Composable
private fun CoverField(
    one: File?, songs: Int, cover: NewCover?, hasCover: Boolean, pictures: List<String>, reading: Boolean,
    onPick: (Uri) -> Unit, onChange: (NewCover?) -> Unit,
) {
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> if (uri != null) onPick(uri) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Gutter)) {
        if (one != null) Cover(one, cover, 112.dp)
        Column(Modifier.weight(1f)) {
            Row {
                TextButton({ picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }, enabled = !reading) { Text(stringResource(R.string.change_cover)) }
                if (cover != null) TextButton({ onChange(null) }) { Text(stringResource(R.string.undo)) }
                else if (hasCover) TextButton({ onChange(NewCover.None) }) { Text(stringResource(R.string.remove)) }
            }
            val note = when {
                cover == NewCover.None && pictures.isNotEmpty() -> when {
                    songs == 1 -> stringResource(R.string.cover_and_file_removed, pictures.first())
                    else -> pluralStringResource(R.plurals.covers_and_files_removed, pictures.size, pictures.size)
                }
                cover == NewCover.None -> if (songs == 1) stringResource(R.string.cover_removed) else stringResource(R.string.covers_removed, songs)
                songs == 1 -> null
                cover != null -> stringResource(R.string.songs_get_cover, songs)
                else -> stringResource(R.string.songs_keep_cover)
            }
            if (note != null) Text(
                note, Modifier.padding(horizontal = Dimens.Gap), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
