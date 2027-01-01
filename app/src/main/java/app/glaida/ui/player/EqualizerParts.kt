package app.glaida.ui.player

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.glaida.R
import app.glaida.player.eq.EqCurve
import app.glaida.player.eq.EqProfile
import app.glaida.player.eq.SimpleEq
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.enabledIf
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** At most two decimals, and none that are zero. */
internal fun plainNumber(value: Double): String =
    BigDecimal(value).setScale(2, RoundingMode.HALF_UP).let { if (it.signum() == 0) "0" else it.stripTrailingZeros().toPlainString() }

/** With its sign, also a plus, as in "+3" and "−2.5". */
internal fun signedNumber(value: Double): String =
    plainNumber(value).let { if (it.startsWith("-")) "\u2212" + it.drop(1) else if (it == "0") it else "+$it" }

/** What was typed, with a comma or a point. Null when it isn't a number in [range]. */
internal fun typedNumber(text: String, range: ClosedFloatingPointRange<Double>): Double? =
    text.trim().replace(',', '.').replace('\u2212', '-').toDoubleOrNull()?.takeIf { it in range }

/** A number of a filter that a slider sets: how the way along the slider becomes a value, and how fine the steps are. */
internal enum class EqNumber(
    @StringRes val label: Int, val unit: String, val slider: ClosedFloatingPointRange<Double>, val typed: ClosedFloatingPointRange<Double>,
    /** The [label], with more about it if there's room. */
    @StringRes val title: Int = label,
) {
    Frequency(R.string.eq_frequency, " Hz", 20.0..20_000.0, EqProfile.MIN_HZ..EqProfile.MAX_HZ),
    Gain(R.string.eq_gain, " dB", -24.0..24.0, -EqProfile.MAX_DB..EqProfile.MAX_DB),
    Q(R.string.eq_q, "", 0.1..10.0, EqProfile.MIN_Q..EqProfile.MAX_Q, R.string.eq_q_title),
    Preamp(R.string.eq_preamp, " dB", -24.0..24.0, -EqProfile.MAX_DB..EqProfile.MAX_DB);

    val signed get() = slider.start < 0
    fun text(value: Double) = (if (signed) signedNumber(value) else plainNumber(value)) + unit

    /** Where [value] is on the slider, from 0 to 1. Frequencies and widths are heard as ratios, so equal ways are equal ratios. */
    fun place(value: Double): Float {
        val v = value.coerceIn(slider)
        return if (signed) ((v - slider.start) / (slider.endInclusive - slider.start)).toFloat()
        else (ln(v / slider.start) / ln(slider.endInclusive / slider.start)).toFloat()
    }

    fun at(place: Float): Double {
        val v = if (signed) slider.start + place * (slider.endInclusive - slider.start)
        else slider.start * exp(place * ln(slider.endInclusive / slider.start))
        val rounded = when (this) {
            Frequency -> (if (v < 200) 1.0 else if (v < 2000) 10.0 else 100.0).let { (v / it).roundToInt() * it }
            Gain, Preamp -> (v * 2).roundToInt() / 2.0
            Q -> (if (v < 2) 20.0 else 10.0).let { (v * it).roundToInt() / it }
        }
        return rounded.coerceIn(slider)
    }
}

/** The color of filter number [index], on its card and in the graph. Neighbors get very different ones. */
@Composable
internal fun bandColor(index: Int): Color =
    Color.hsl((210 + index * 137.5f) % 360, 0.6f, if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) 0.68f else 0.42f)

private fun spots() = (0..POINTS).map { LOWEST * (HIGHEST / LOWEST).pow(it.toDouble() / POINTS) }

/**
 * Draws what [profile] does to each frequency, and with [eachBand] also every filter in its own color. The numbers are on the
 * bars and knobs, so TalkBack skips it.
 */
@Composable
internal fun EqGraph(profile: EqProfile, on: Boolean, eachBand: Boolean, modifier: Modifier = Modifier) {
    // The bands' own frequencies too, or a narrow peak could fall between two points.
    val hz = remember(profile) { (spots() + profile.bands.map { it.hz }.filter { it in LOWEST..HIGHEST }).sorted() }
    val points = remember(profile) { EqCurve(profile).let { curve -> hz.map(curve::db) } }
    val single = remember(profile, eachBand) { if (eachBand) profile.bands.map { band -> EqCurve(EqProfile(listOf(band))).let { curve -> hz.map(curve::db) } } else emptyList() }
    val colors = List(single.size) { bandColor(it).enabledIf(on) }
    val top = max(12.0, ceil((points + single.flatten()).maxOf { abs(it) } / 6) * 6)
    val texts = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val color = MaterialTheme.colorScheme.primary.enabledIf(on)
    Canvas(modifier.clearAndSetSemantics {}) {
        val height = size.height - 16.dp.toPx()
        val highest = texts.measure("${signedNumber(top)} dB", style)
        val lowest = texts.measure("${signedNumber(-top)} dB", style)
        // Beside the curve, which can be anywhere in its own area.
        val left = max(highest.size.width, lowest.size.width) + 6.dp.toPx()
        fun x(hz: Double) = left + (ln(hz / LOWEST) / ln(HIGHEST / LOWEST)).toFloat() * (size.width - left)
        fun y(db: Double) = ((top - db) / (2 * top)).toFloat() * height
        fun line(values: List<Double>) = Path().apply { values.forEachIndexed { i, db -> if (i == 0) moveTo(x(hz[i]), y(db)) else lineTo(x(hz[i]), y(db)) } }
        for (db in listOf(top, 0.0, -top)) drawLine(grid, Offset(left, y(db)), Offset(size.width, y(db)), if (db == 0.0) 1.5.dp.toPx() else 0.5.dp.toPx())
        for ((at, text) in listOf(100.0 to "100", 1000.0 to "1k", 10_000.0 to "10k")) {
            drawLine(grid, Offset(x(at), 0f), Offset(x(at), height), 0.5.dp.toPx())
            val label = texts.measure(text, style)
            drawText(label, topLeft = Offset(x(at) - label.size.width / 2, height + 2.dp.toPx()))
        }
        drawText(highest, topLeft = Offset.Zero)
        drawText(lowest, topLeft = Offset(0f, height - lowest.size.height))
        single.forEachIndexed { i, values ->
            val path = line(values)
            drawPath(path, colors[i], style = Stroke(1.dp.toPx()))
            path.lineTo(x(hz.last()), y(0.0)); path.lineTo(x(hz.first()), y(0.0)); path.close()
            drawPath(path, colors[i], alpha = 0.3f)
        }
        drawPath(line(points), color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}

private const val LOWEST = 20.0
private const val HIGHEST = 20_000.0
private const val POINTS = 160

/** Only the shape of the curve, to tell presets and kinds of filters apart. */
@Composable
internal fun SmallCurve(profile: EqProfile, modifier: Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    val points = remember(profile) { EqCurve(profile).let { curve -> List(49) { curve.db(LOWEST * (HIGHEST / LOWEST).pow(it / 48.0)) } } }
    val zero = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        fun y(db: Double) = ((SimpleEq.MAX_DB - db.coerceIn(-SimpleEq.MAX_DB, SimpleEq.MAX_DB)) / (2 * SimpleEq.MAX_DB)).toFloat() * size.height
        drawLine(zero, Offset(0f, y(0.0)), Offset(size.width, y(0.0)), 1.dp.toPx())
        val path = Path()
        points.forEachIndexed { i, db -> (size.width * i / points.lastIndex).let { x -> if (i == 0) path.moveTo(x, y(db)) else path.lineTo(x, y(db)) } }
        drawPath(path, color, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
    }
}

/**
 * An upright bar for a gain between minus and plus [limit]. It moves as far as the finger does and not to where it was touched, so
 * touching one while scrolling changes nothing. [onChange] is called while it moves, and [onDone] when it's let go. Tapping the
 * numbers below lets you type. The [note] is shown before the number.
 */
@Composable
internal fun GainBar(
    label: String, spoken: String, db: Double, limit: Double, on: Boolean, modifier: Modifier = Modifier, note: String? = null,
    color: Color = MaterialTheme.colorScheme.primary, onType: () -> Unit, onChange: (Double) -> Unit, onDone: () -> Unit,
) {
    val type = stringResource(R.string.eq_type_value)
    var length by remember { mutableDoubleStateOf(1.0) }
    var finger by remember { mutableDoubleStateOf(0.0) }
    fun snap(value: Double) = (value.coerceIn(-limit, limit) * 2).roundToInt() / 2.0
    val drag = rememberDraggableState { delta ->
        finger = (finger - delta / length * 2 * limit).coerceIn(-limit, limit)
        onChange(snap(finger))
    }
    val fill = color.enabledIf(on)
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
    val zero = MaterialTheme.colorScheme.outline
    Column(
        modifier
            .draggable(drag, Orientation.Vertical, onDragStarted = { finger = db }, onDragStopped = { onDone() })
            .clearAndSetSemantics {
                contentDescription = spoken
                stateDescription = "${signedNumber(db)} dB" + if (note == null) "" else ", $note"
                // Steps of 1 dB for TalkBack.
                progressBarRangeInfo = ProgressBarRangeInfo(db.toFloat(), -limit.toFloat()..limit.toFloat(), (2 * limit).toInt() - 1)
                setProgress { target ->
                    val new = snap(target.toDouble())
                    if (new == db) false else { onChange(new); onDone(); true }
                }
                onClick(type) { onType(); true }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val wide = 18.dp.toPx()
            length = size.height.toDouble().coerceAtLeast(1.0)
            fun y(value: Double) = ((limit - value.coerceIn(-limit, limit)) / (2 * limit)).toFloat() * size.height
            val x = size.width / 2
            val end = size.height - wide / 2
            // The round end is above where a line stops, and has to touch the value. A dot is left at the lowest one.
            fun bar(color: Color, value: Double) = drawLine(color, Offset(x, (y(value) + wide / 2).coerceAtMost(end)), Offset(x, end), wide, StrokeCap.Round)
            bar(track, limit)
            bar(fill, db)
            // Where nothing changes, on both sides of the bar.
            for (side in listOf(-1, 1)) drawLine(zero, Offset(x + side * wide * 0.6f, y(0.0)), Offset(x + side * wide * 0.8f, y(0.0)), 1.5.dp.toPx())
        }
        Column(Modifier.fillMaxWidth().clickable(onClick = onType).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(6.sp, MaterialTheme.typography.labelMedium.fontSize))
            Text(listOfNotNull(note, signedNumber(db).removePrefix("+").takeIf { note == null || db != 0.0 }).joinToString(" "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
        }
    }
}

/** How far a finger turns a knob, in degrees to the right, when it moves between two places seen from the knob's middle. */
internal fun turned(from: Offset, to: Offset): Float {
    // Next to the middle, a tiny move would be half a turn.
    if (from.getDistance() < 1f || to.getDistance() < 1f) return 0f
    val degrees = Math.toDegrees((atan2(to.y, to.x) - atan2(from.y, from.x)).toDouble()).toFloat()
    return if (degrees > 180) degrees - 360 else if (degrees < -180) degrees + 360 else degrees
}

private const val TURN = 270f

/** A knob that turns with the finger, with its value below. Further from the middle it turns more finely. Tapping the value lets you type it. */
@Composable
internal fun Knob(kind: EqNumber, value: Double, color: Color, on: Boolean, modifier: Modifier = Modifier, onChange: (Double) -> Unit, onDone: () -> Unit) {
    var typing by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(kind.title)
    val type = stringResource(R.string.eq_type_value)
    val now by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val fill = color.enabledIf(on)
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
    Column(
        modifier.clearAndSetSemantics {
            contentDescription = title
            stateDescription = kind.text(value)
            progressBarRangeInfo = ProgressBarRangeInfo(kind.place(value), 0f..1f, 29)
            setProgress { target ->
                val new = kind.at(target.coerceIn(0f, 1f))
                if (new == value) false else { onChange(new); onDone(); true }
            }
            onClick(type) { typing = true; true }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(80.dp).pointerInput(kind) {
            var place = 0f
            detectDragGestures(onDragStart = { place = kind.place(now) }, onDragEnd = { done() }, onDragCancel = { done() }) { touch, _ ->
                touch.consume()
                val middle = Offset(size.width / 2f, size.height / 2f)
                place = (place + turned(touch.previousPosition - middle, touch.position - middle) / TURN).coerceIn(0f, 1f)
                kind.at(place).let { if (it != now) change(it) }
            }
        }) {
            val wide = 7.dp.toPx()
            val box = Size(size.width - wide, size.height - wide)
            val angle = kind.place(value) * TURN
            drawArc(track, 135f, TURN, false, Offset(wide / 2, wide / 2), box, style = Stroke(wide, cap = StrokeCap.Round))
            drawArc(fill, 135f, angle, false, Offset(wide / 2, wide / 2), box, style = Stroke(wide, cap = StrokeCap.Round))
            val way = Math.toRadians(135.0 + angle)
            val far = size.width / 2 - wide * 2.4f
            drawCircle(fill, 4.dp.toPx(), center + Offset((cos(way) * far).toFloat(), (sin(way) * far).toFloat()))
        }
        Column(Modifier.clickable { typing = true }.padding(horizontal = Dimens.Inner, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(kind.label), style = MaterialTheme.typography.labelMedium)
            Text(kind.text(value), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
    if (typing) NumberDialog(kind, value, onDismiss = { typing = false }) { typing = false; onChange(it); onDone() }
}

/** All of [text] selected, so typing replaces it. */
internal fun selected(text: String) = TextFieldValue(text, TextRange(0, text.length))

/** For the field of a dialog: it's ready for typing when the dialog opens. */
@Composable
internal fun Modifier.focusedFirst(): Modifier {
    val focus = remember { FocusRequester() }
    LaunchedEffect(focus) { focus.requestFocus() }
    return focusRequester(focus)
}

/** For typing a number of a filter. With [onAutomatic] there's also a button to go back to the automatic value. */
@Composable
internal fun NumberDialog(
    kind: EqNumber, value: Double, title: String = stringResource(kind.title), range: ClosedFloatingPointRange<Double> = kind.typed, onAutomatic: (() -> Unit)? = null,
    onDismiss: () -> Unit, onSave: (Double) -> Unit,
) {
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(selected(plainNumber(value))) }
    val number = typedNumber(field.text, range)
    val changeSign = stringResource(R.string.eq_change_sign)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                field, { if (it.text.length <= 12) field = it }, Modifier.focusedFirst(), singleLine = true, isError = number == null,
                suffix = if (kind.unit.isEmpty()) null else ({ Text(kind.unit.trim()) }),
                supportingText = { Text(stringResource(R.string.eq_range, plainNumber(range.start), plainNumber(range.endInclusive))) },
                // Some keyboards for numbers have no minus.
                trailingIcon = if (!kind.signed) null else ({
                    TextButton({
                        val new = if (field.text.startsWith("-")) field.text.drop(1) else "-${field.text}"
                        field = TextFieldValue(new, TextRange(new.length))
                    }, Modifier.semantics { contentDescription = changeSign }) { Text("+/\u2212") }
                }),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = { TextButton({ number?.let(onSave) }, enabled = number != null) { Text(stringResource(R.string.save)) } },
        dismissButton = {
            if (onAutomatic != null) TextButton(onAutomatic) { Text(stringResource(R.string.eq_automatic)) }
            TextButton(onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
