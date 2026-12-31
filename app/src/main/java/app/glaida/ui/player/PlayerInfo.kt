package app.glaida.ui.player

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.MediaFiles
import app.glaida.data.MediaInfo
import app.glaida.data.MediaQuality
import app.glaida.data.P
import app.glaida.player.NowPlaying
import app.glaida.ui.common.LocalApp
import app.glaida.ui.common.LocalSettingsState
import java.io.File
import kotlinx.coroutines.launch

/** What the bubble between the times can say about the song. A tap goes to the next one, in this order. */
internal enum class PlayerInfo(val id: String, val icon: ImageVector?, @StringRes val spoken: Int, @StringRes val show: Int) {
    Quality("quality", null, R.string.quality, R.string.show_quality),
    Folder("folder", Icons.Rounded.Folder, R.string.filter_folder, R.string.show_folder),
    Queue("queue", Icons.AutoMirrored.Rounded.QueueMusic, R.string.info_queue, R.string.show_queue_place),
    Next("next", Icons.Rounded.ChevronRight, R.string.info_next, R.string.show_next_song);

    companion object {
        /** The one with this [id], or if there's nothing to say about that now, the first one after it that has something. */
        fun shown(id: String, texts: Map<PlayerInfo, String>): PlayerInfo? = (entries.firstOrNull { it.id == id } ?: Quality).let { if (it in texts) it else it.after(texts) }
    }

    /** The one that a tap goes to. Null if there's no other. */
    fun after(texts: Map<PlayerInfo, String>): PlayerInfo? =
        (1 until entries.size).map { entries[(ordinal + it) % entries.size] }.firstOrNull { it in texts }
}

/** What there is to say about the song, each without anything that's missing. */
internal fun infoTexts(quality: String?, folder: String?, place: Int, count: Int, next: String?): Map<PlayerInfo, String> = listOf(
    PlayerInfo.Quality to quality, PlayerInfo.Folder to folder, PlayerInfo.Queue to if (place in 1..count) "$place / $count" else null, PlayerInfo.Next to next,
).mapNotNull { (info, text) -> text?.takeIf { it.isNotBlank() }?.let { info to it } }.toMap()

/** "Title - Artist", or the file's name while its tags are loading. */
internal fun songLine(path: String, info: MediaInfo.Info?): String =
    if (info == null) MediaFiles.baseName(File(path).name) else listOfNotNull(info.title, info.artist).joinToString(" - ")

/** The bubble between the times. The last choice is remembered. */
@Composable
internal fun InfoBubble(np: NowPlaying, colors: PlayerColors, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val path = np.path ?: return
    val dir = remember(path) { File(path).parentFile }
    val folders by remember { app.db.destinations().observeAll() }.collectAsState(emptyList())
    val next = np.nextPath?.let { songLine(it, rememberInfo(it)) }
    val texts = infoTexts(rememberQuality(path)?.let(MediaQuality::full), folders.firstOrNull { it.path == dir?.path }?.name ?: dir?.name, np.place, np.count, next)
    val shown = PlayerInfo.shown(LocalSettingsState.current[P.playerInfo], texts) ?: return
    val after = shown.after(texts)
    val shape = RoundedCornerShape(50)
    AnimatedContent(
        shown,
        modifier.clip(shape).border(1.dp, colors.content.copy(alpha = 0.25f), shape)
            .clickable(after != null, onClickLabel = after?.let { stringResource(it.show) }, role = Role.Button) {
                after?.let { scope.launch { app.settings.set(P.playerInfo, it.id) } }
            }
            .padding(horizontal = 12.dp, vertical = 4.dp),
        transitionSpec = { fadeIn() togetherWith fadeOut() }, contentAlignment = Alignment.Center, label = "info",
    ) { info ->
        val text = texts[info].orEmpty()
        val spoken = stringResource(R.string.title_and_text, stringResource(info.spoken), text)
        Row(
            Modifier.clearAndSetSemantics { contentDescription = spoken },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            info.icon?.let { Icon(it, null, Modifier.size(14.dp), tint = colors.dim) }
            Text(text, style = MaterialTheme.typography.labelMedium, color = colors.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
