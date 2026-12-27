package app.glaida.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import app.glaida.data.Covers
import app.glaida.data.MediaInfo
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import coil.size.Size as CoilSize

/**
 * The cover's way from the bar to its place in the open player. In between, one picture grows from one to the other, and
 * the bar and the player leave theirs out.
 */
@Stable
internal class CoverFlight(private val state: PlayerOverlayState) {
    var panel: LayoutCoordinates? = null

    /** The places of the cover in the bar and of the cover pager in the player, inside the panel. */
    var bar by mutableStateOf(Rect.Zero)
    var pager by mutableStateOf(Rect.Zero)
        private set

    /** Songs without a cover have nothing to grow. */
    var loaded by mutableStateOf(false)

    val flying by derivedStateOf { loaded && state.visible && !state.settled }
    val barShows by derivedStateOf { state.progress < BAR_GONE }
    val progress get() = state.progress

    fun pagerIsAt(c: LayoutCoordinates) { panel?.takeIf { it.isAttached }?.let { pager = it.localBoundingBoxOf(c, clipBounds = false) } }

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

/** The picture between the bar and the player. [square] as in [CoverPager]. */
@Composable
internal fun FlyingCover(path: String, square: Boolean, flight: CoverFlight) = key(path) {
    val ctx = LocalContext.current
    val loaded by produceState(Covers.peek(path), path, MediaInfo.version(path)) { value = Covers.load(ctx, path) }
    val cover = loaded?.cover
    if (cover != null) {
        // In full size, or it would wait for its first drawing.
        val painter = rememberAsyncImagePainter(ImageRequest.Builder(ctx).data(cover.file).size(CoilSize.ORIGINAL).build())
        val success = painter.state is AsyncImagePainter.State.Success
        DisposableEffect(success) { flight.loaded = success; onDispose { flight.loaded = false } }
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            if (!flight.flying || flight.pager.isEmpty) return@Canvas
            val p = flight.progress
            val slot = if (square) flight.pager else CoverSpace.run {
                flight.pager.run { Rect(left + Horizontal.toPx(), top + Vertical.toPx(), right - Horizontal.toPx(), bottom - Vertical.toPx()) }
            }
            val to = fit(slot, if (square) 1f else cover.width.toFloat() / cover.height)
            val at = lerp(flight.bar, to, p)
            val corner = CornerRadius(lerp(8.dp, CoverSpace.Corner, p).toPx())
            // Cropped to fill its place, as in the bar.
            val scale = maxOf(at.width / cover.width, at.height / cover.height)
            val size = Size(cover.width * scale, cover.height * scale)
            clipPath(Path().apply { addRoundRect(RoundRect(at, corner)) }) {
                translate(at.center.x - size.width / 2, at.center.y - size.height / 2) { with(painter) { draw(size) } }
            }
        }
    }
}
