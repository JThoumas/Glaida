package app.glaida.ui.player

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.glaida.R
import app.glaida.data.Waveform

/** Where a horizontal drag is, as a fraction of the width, then once more when it ends. A tap only ends. */
@Composable
private fun Modifier.scrub(enabled: Boolean, onMove: (Float) -> Unit, onEnd: (Float) -> Unit, onCancel: () -> Unit): Modifier {
    val move by rememberUpdatedState(onMove)
    val end by rememberUpdatedState(onEnd)
    val cancel by rememberUpdatedState(onCancel)
    if (!enabled) return this
    return this
        .pointerInput(Unit) { detectTapGestures { end((it.x / size.width).coerceIn(0f, 1f)) } }
        .pointerInput(Unit) {
            var last = 0f
            detectHorizontalDragGestures(
                onDragStart = { last = (it.x / size.width).coerceIn(0f, 1f); move(last) },
                onDragEnd = { end(last) },
                onDragCancel = { cancel() },
            ) { change, _ ->
                change.consume()
                last = (change.position.x / size.width).coerceIn(0f, 1f)
                move(last)
            }
        }
}

/**
 * The seek bar: the song's loudness as bars over a dimmer reflection, filled up to [position]. The bars are flat until
 * [values] arrives, and stay flat without it. They move from one song's values to the next one's. [position] is read while drawing, so it can change on every frame.
 */
@Composable
fun WaveformBar(
    values: FloatArray?, position: () -> Float, color: Color, enabled: Boolean, valueText: () -> String,
    onScrub: (Float) -> Unit, onSeek: (Float) -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier,
) {
    val name = stringResource(R.string.song_position)
    var heights by remember { mutableStateOf<FloatArray?>(null) }
    LaunchedEffect(values) {
        val from = heights
        if (values == null) heights = null
        else animate(0f, 1f, animationSpec = tween(SONG_CHANGE_MS, easing = SongChangeEasing)) { part, _ -> heights = Waveform.between(from, values, part) }
    }
    val at by rememberUpdatedState(position)
    // In whole percents, so TalkBack isn't told about every frame.
    val percent by remember { derivedStateOf { (at().coerceIn(0f, 1f) * 100).toInt() } }
    Spacer(
        modifier
            .scrub(enabled, onScrub, onSeek, onCancel)
            .semantics {
                contentDescription = name
                stateDescription = valueText()
                progressBarRangeInfo = ProgressBarRangeInfo(percent / 100f, 0f..1f)
                if (enabled) setProgress { onSeek(it.coerceIn(0f, 1f)); true }
            }
            .padding(vertical = 6.dp) // The bars are lower than the area that takes touches.
            .drawWithCache {
                val step = 5.dp.toPx()
                val thick = 2.5.dp.toPx()
                val count = (size.width / step).toInt().coerceIn(1, Waveform.POINTS)
                val pitch = size.width / count
                val bars = heights?.let { Waveform.resample(it, count) }
                val gap = 1.dp.toPx()
                val middle = size.height * 0.56f
                val top = Path()
                val reflection = Path()
                val r = CornerRadius(thick / 2)
                for (i in 0 until count) {
                    val v = bars?.getOrNull(i) ?: 0f
                    val x = i * pitch + (pitch - thick) / 2
                    val up = thick + (middle - gap - thick) * v
                    val down = thick + (size.height - middle - gap - thick) * v
                    top.addRoundRect(RoundRect(Rect(x, middle - gap - up, x + thick, middle - gap), r))
                    reflection.addRoundRect(RoundRect(Rect(x, middle + gap, x + thick, middle + gap + down), r))
                }
                onDrawBehind {
                    drawPath(top, color, alpha = 0.38f)
                    drawPath(reflection, color, alpha = 0.2f)
                    clipRect(right = size.width * position().coerceIn(0f, 1f)) {
                        drawPath(top, color)
                        drawPath(reflection, color, alpha = 0.5f)
                    }
                }
            },
    )
}

/** A thin bar without a thumb, filled up to [fraction]. */
@Composable
fun VolumeBar(fraction: Float, color: Color, track: Color, onChange: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val name = stringResource(R.string.volume)
    Canvas(
        modifier
            .scrub(true, onChange, { onChange(it); onDone() }, onDone)
            .semantics {
                contentDescription = name
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                setProgress { onChange(it.coerceIn(0f, 1f)); onDone(); true }
            },
    ) {
        val h = 6.dp.toPx()
        val y = (size.height - h) / 2
        val r = CornerRadius(h / 2)
        drawRoundRect(track, Offset(0f, y), Size(size.width, h), r)
        val w = size.width * fraction.coerceIn(0f, 1f)
        if (w > 0f) drawRoundRect(color, Offset(0f, y), Size(w.coerceAtLeast(h), h), r)
    }
}
