package app.glaida.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import app.glaida.data.Covers
import app.glaida.data.MediaInfo
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import coil.size.Size as CoilSize

/**
 * The cover's way from the bar to its place in the open player, and from there to the page with the [lyrics]. In between,
 * one picture goes from one to the other, and the bar, the player and the page leave theirs out. The title and the artist
 * go from the player to the page as well.
 */
@Stable
internal class CoverFlight(private val state: PlayerOverlayState, private val lyrics: PlayerOverlayState) {
    /** After a rotation, the page with the lyrics can have its place before the panel around it, and doesn't get it again. */
    private val early = mutableListOf<() -> Unit>()
    var panel: LayoutCoordinates? = null
        set(value) {
            field = value
            early.toList().also { early.clear() }.forEach { it() }
        }

    /** The places of the cover in the bar, of the cover pager in the player, and of the cover on the page, inside the panel. */
    var bar by mutableStateOf(Rect.Zero)
    var pager by mutableStateOf(Rect.Zero)
        private set
    var page by mutableStateOf(Rect.Zero)
        private set
    /** The corners of the cover on the page. */
    var pageCorner by mutableStateOf(8.dp)

    /** The proportions of the cover in the player, which is cropped if it's [square]. */
    var square by mutableStateOf(false)
    var aspect by mutableFloatStateOf(1f)

    var playerName by mutableStateOf(NamePlace.None)
    var pageName by mutableStateOf(NamePlace.None)

    /** Whether there's a picture to fly, or it's known that the song has none. Neither while it loads. */
    var loaded by mutableStateOf(false)
    var bare by mutableStateOf(false)

    private val turning by derivedStateOf { lyrics.visible && !lyrics.settled }
    /** Songs without a cover have nothing to grow in the bar. */
    val flying by derivedStateOf { state.visible && if (loaded) !state.settled || turning else bare && turning }
    val barShows by derivedStateOf { state.progress < BAR_GONE }
    /** Whether the page with the lyrics is there, at least in part. */
    val onLyrics get() = lyrics.visible
    /** All of it, so nothing of the player shows. */
    val lyricsOpen get() = lyrics.settled
    val progress get() = state.progress
    val lyricsProgress get() = lyrics.progress

    fun pagerIsAt(c: LayoutCoordinates) = place(c) { pager = it }
    fun pageIsAt(c: LayoutCoordinates) = place(c) { page = it }

    /** Tells [then] where [c] is inside the panel. */
    fun place(c: LayoutCoordinates, then: (Rect) -> Unit) {
        val p = panel
        if (p == null) early += { place(c, then) }
        else if (p.isAttached && c.isAttached) then(p.localBoundingBoxOf(c, clipBounds = false))
    }

    companion object {
        /** The bar has faded out by then. */
        const val BAR_GONE = 0.25f
    }
}

/** The largest place in [slot] with the proportions [aspect], in the middle. */
internal fun fit(slot: Rect, aspect: Float): Rect {
    val width = minOf(slot.width, slot.height * aspect)
    val height = width / aspect
    return Rect(Offset(slot.center.x - width / 2, slot.center.y - height / 2), Size(width, height))
}

/** Where the cover is when the player is open as far as [panel] and its lyrics as far as [lyrics]. A place that's empty isn't known yet. */
internal fun coverAt(bar: Rect, player: Rect, page: Rect, panel: Float, lyrics: Float): Rect {
    val open = if (player.isEmpty) page else if (page.isEmpty) player else lerp(player, page, lyrics)
    return lerp(bar, open, panel)
}

/** A block with the title and the artist: where it is, and the size of the title. */
@Immutable
internal data class NamePlace(val at: Rect, val size: Float) {
    /** How to move and scale this block, from its top left corner, to be [part] of the way to [other]. */
    fun towards(other: NamePlace, part: Float): NameShift =
        if (part == 0f || at.isEmpty || other.at.isEmpty) NameShift(0f, 0f, 1f)
        else NameShift((other.at.left - at.left) * part, (other.at.top - at.top) * part, lerp(1f, other.size / size, part))

    companion object { val None = NamePlace(Rect.Zero, 1f) }
}

internal data class NameShift(val dx: Float, val dy: Float, val scale: Float)

/**
 * How much further down the title is on its way from the place [from] to [to], which it's [part] of the way to. It would run
 * into a high cover otherwise, so it stays below [cover], which was at [coverBefore], and goes to its side at the very end.
 */
internal fun nameDrop(from: Rect, to: Rect, coverBefore: Rect, cover: Rect, part: Float, gap: Float): Float =
    (cover.bottom + gap.coerceAtMost(from.top - coverBefore.bottom) - lerp(from.top, to.top, part)).coerceAtLeast(0f) * (1f - part(part, 0.85f, 1f))

/**
 * For the block with the title and the artist, in the player or [onPage] with the lyrics. Both go the same way together, and
 * one takes over from the other in the middle, because their sizes and line breaks differ. In landscape the cover would be in
 * the way, so they only fade.
 */
internal fun Modifier.fliesToLyrics(flight: CoverFlight, size: TextUnit, onPage: Boolean = false) = onPlaced { c ->
    flight.place(c) { at -> NamePlace(at, size.value).let { if (onPage) flight.pageName = it else flight.playerName = it } }
}.graphicsLayer {
    val p = flight.lyricsProgress
    compositingStrategy = CompositingStrategy.ModulateAlpha
    val before = playerCover(flight)
    val from = flight.playerName.at
    if (from.isEmpty || flight.pageName.at.isEmpty || from.top < before.bottom) {
        alpha = if (onPage) part(p, 0.5f, 1f) else 1f - part(p, 0f, 0.4f)
        return@graphicsLayer
    }
    val shift = if (onPage) flight.pageName.towards(flight.playerName, 1f - p) else flight.playerName.towards(flight.pageName, p)
    val cover = coverAt(flight.bar, before, flight.page, 1f, p)
    transformOrigin = TransformOrigin(0f, 0f)
    translationX = shift.dx
    translationY = shift.dy + nameDrop(from, flight.pageName.at, before, cover, p, 12.dp.toPx())
    scaleX = shift.scale
    scaleY = shift.scale
    alpha = part(p, 0.45f, 0.55f).let { if (onPage) it else 1f - it }
}

/** For everything in the player that isn't on the page with the lyrics. */
internal fun Modifier.leavesForLyrics(flight: CoverFlight) = graphicsLayer {
    alpha = 1f - part(flight.lyricsProgress, 0f, 0.4f)
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

/** The picture between the bar, the player and its lyrics. [square] as in [CoverPager]. */
@Composable
internal fun FlyingCover(path: String, square: Boolean, content: Color, flight: CoverFlight) = key(path) {
    val ctx = LocalContext.current
    val loaded by produceState(Covers.peek(path), path, MediaInfo.version(path)) { value = Covers.load(ctx, path) }
    val cover = loaded?.cover
    val aspect = if (square || cover == null) 1f else cover.width.toFloat() / cover.height
    SideEffect { flight.square = square; flight.aspect = aspect }
    if (loaded != null && cover == null) FlyingNote(content, flight)
    if (cover != null) {
        // In full size, or it would wait for its first drawing.
        val painter = rememberAsyncImagePainter(ImageRequest.Builder(ctx).data(cover.file).size(CoilSize.ORIGINAL).build())
        val success = painter.state is AsyncImagePainter.State.Success
        DisposableEffect(success) { flight.loaded = success; onDispose { flight.loaded = false } }
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            if (!flight.flying || (flight.pager.isEmpty && flight.page.isEmpty)) return@Canvas
            val to = playerCover(flight)
            val at = coverAt(flight.bar, to, flight.page, flight.progress, flight.lyricsProgress)
            val corner = CornerRadius(lerp(8.dp, lerp(CoverSpace.Corner, flight.pageCorner, flight.lyricsProgress), flight.progress).toPx())
            // Cropped to fill its place, as in the bar.
            val scale = maxOf(at.width / cover.width, at.height / cover.height)
            val size = Size(cover.width * scale, cover.height * scale)
            clipPath(Path().apply { addRoundRect(RoundRect(at, corner)) }) {
                translate(at.center.x - size.width / 2, at.center.y - size.height / 2) { with(painter) { draw(size) } }
            }
        }
    }
}

/** The place of the cover in the open player. */
private fun Density.playerCover(flight: CoverFlight): Rect {
    val pager = flight.pager
    if (pager.isEmpty) return Rect.Zero
    return fit(
        if (flight.square) pager else CoverSpace.run { pager.run { Rect(left + Horizontal.toPx(), top + Vertical.toPx(), right - Horizontal.toPx(), bottom - Vertical.toPx()) } },
        flight.aspect,
    )
}

/** What stands for the cover of a song without one, between the player and its lyrics. */
@Composable
private fun FlyingNote(content: Color, flight: CoverFlight) {
    val note = rememberVectorPainter(Icons.Rounded.MusicNote)
    val small = MaterialTheme.colorScheme.secondaryContainer
    val onSmall = MaterialTheme.colorScheme.onSecondaryContainer
    DisposableEffect(Unit) { flight.bare = true; onDispose { flight.bare = false } }
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = part(flight.progress, 0.3f, 0.8f) }) {
        if (!flight.flying) return@Canvas
        val p = flight.lyricsProgress
        val at = coverAt(flight.bar, playerCover(flight), flight.page, 1f, p)
        drawRoundRect(lerp(content.copy(alpha = 0.08f), small, p), at.topLeft, at.size, CornerRadius(lerp(CoverSpace.Corner, flight.pageCorner, p).toPx()))
        val size = lerp(96.dp.toPx(), flight.page.width / 2, p)
        translate(at.center.x - size / 2, at.center.y - size / 2) {
            with(note) { draw(Size(size, size), colorFilter = ColorFilter.tint(lerp(content.copy(alpha = 0.5f), onSmall, p))) }
        }
    }
}
