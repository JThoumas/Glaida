package app.glaida.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.glaida.player.eq.EqCurve
import app.glaida.player.eq.EqProfile
import app.glaida.player.eq.SimpleEq
import app.glaida.ui.common.Dimens
import app.glaida.ui.common.enabledIf
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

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
internal enum class EqNumber(val label: String, val unit: String, val slider: ClosedFloatingPointRange<Double>, val typed: ClosedFloatingPointRange<Double>) {
    Frequency("Frequency", " Hz", 20.0..20_000.0, EqProfile.MIN_HZ..EqProfile.MAX_HZ),
    Gain("Gain", " dB", -24.0..24.0, -EqProfile.MAX_DB..EqProfile.MAX_DB),
    Q("Q (higher is narrower)", "", 0.1..10.0, EqProfile.MIN_Q..EqProfile.MAX_Q),
    Preamp("Preamp", " dB", -24.0..24.0, -EqProfile.MAX_DB..EqProfile.MAX_DB);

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

/** Draws what [profile] does to each frequency. The numbers are on the sliders and filters, so TalkBack skips it. */
@Composable
internal fun EqGraph(profile: EqProfile, on: Boolean, modifier: Modifier = Modifier) {
    val points = remember(profile) {
        val curve = EqCurve(profile)
        // The bands' own frequencies too, or a narrow peak could fall between two points.
        val hz = (0..POINTS).map { LOWEST * (HIGHEST / LOWEST).pow(it.toDouble() / POINTS) } + profile.bands.map { it.hz }.filter { it in LOWEST..HIGHEST }
        hz.sorted().map { it to curve.db(it) }
    }
    val top = max(12.0, ceil(points.maxOf { abs(it.second) } / 6) * 6)
    val texts = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val color = MaterialTheme.colorScheme.primary.enabledIf(on)
    Canvas(modifier.clearAndSetSemantics {}) {
        val labels = 16.dp.toPx()
        val height = size.height - labels
        val highest = texts.measure("${signedNumber(top)} dB", style)
        val lowest = texts.measure("${signedNumber(-top)} dB", style)
        // Beside the curve, which can be anywhere in its own area.
        val left = max(highest.size.width, lowest.size.width) + 6.dp.toPx()
        fun x(hz: Double) = left + (ln(hz / LOWEST) / ln(HIGHEST / LOWEST)).toFloat() * (size.width - left)
        fun y(db: Double) = ((top - db) / (2 * top)).toFloat() * height
        for (db in listOf(top, top / 2, 0.0, -top / 2, -top)) {
            drawLine(grid, Offset(left, y(db)), Offset(size.width, y(db)), if (db == 0.0) 1.5.dp.toPx() else 0.5.dp.toPx())
        }
        for ((hz, text) in listOf(100.0 to "100", 1000.0 to "1k", 10_000.0 to "10k")) {
            drawLine(grid, Offset(x(hz), 0f), Offset(x(hz), height), 0.5.dp.toPx())
            val label = texts.measure(text, style)
            drawText(label, topLeft = Offset(x(hz) - label.size.width / 2, height + 2.dp.toPx()))
        }
        drawText(highest, topLeft = Offset.Zero)
        drawText(lowest, topLeft = Offset(0f, height - lowest.size.height))
        val path = Path()
        points.forEachIndexed { i, (hz, db) -> if (i == 0) path.moveTo(x(hz), y(db)) else path.lineTo(x(hz), y(db)) }
        drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}

private const val LOWEST = 20.0
private const val HIGHEST = 20_000.0
private const val POINTS = 160

/**
 * One of the upright sliders of the Simple tab. It moves as far as the finger does and not to where it was touched, so
 * touching one while scrolling changes nothing. [onChange] is called while it moves, and [onDone] when it's let go.
 */
@Composable
internal fun BandSlider(label: String, db: Double, on: Boolean, height: Dp, modifier: Modifier = Modifier, onChange: (Double) -> Unit, onDone: () -> Unit) {
    var length by remember { mutableDoubleStateOf(1.0) }
    var finger by remember { mutableDoubleStateOf(0.0) }
    val drag = rememberDraggableState { delta ->
        finger = (finger - delta / length * 2 * SimpleEq.MAX_DB).coerceIn(-SimpleEq.MAX_DB, SimpleEq.MAX_DB)
        onChange(SimpleEq.snap(finger))
    }
    // Not see-through, or the lines behind the thumb would show.
    val color = MaterialTheme.colorScheme.primary.enabledIf(on).compositeOver(MaterialTheme.colorScheme.surface)
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val zero = MaterialTheme.colorScheme.outline
    Column(
        modifier
            .draggable(drag, Orientation.Vertical, onDragStarted = { finger = db }, onDragStopped = { onDone() })
            .clearAndSetSemantics {
                contentDescription = if (label.endsWith("k")) "${label.dropLast(1)} kilohertz" else "$label hertz"
                stateDescription = "${signedNumber(db)} dB"
                // Steps of 1 dB for TalkBack.
                progressBarRangeInfo = ProgressBarRangeInfo(db.toFloat(), -SimpleEq.MAX_DB.toFloat()..SimpleEq.MAX_DB.toFloat(), 23)
                setProgress { target ->
                    val new = SimpleEq.snap(target.toDouble())
                    if (new == db) false else { onChange(new); onDone(); true }
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(signedNumber(db), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
        Canvas(Modifier.fillMaxWidth().height(height).padding(vertical = Dimens.Inner)) {
            val thumb = 9.dp.toPx()
            val way = size.height - 2 * thumb
            length = way.toDouble().coerceAtLeast(1.0)
            fun y(value: Double) = thumb + ((SimpleEq.MAX_DB - value) / (2 * SimpleEq.MAX_DB)).toFloat() * way
            val x = size.width / 2
            drawLine(track, Offset(x, y(SimpleEq.MAX_DB)), Offset(x, y(-SimpleEq.MAX_DB)), 6.dp.toPx(), StrokeCap.Round)
            drawLine(zero, Offset(x - thumb, y(0.0)), Offset(x + thumb, y(0.0)), 1.dp.toPx())
            if (db != 0.0) drawLine(color, Offset(x, y(0.0)), Offset(x, y(db)), 6.dp.toPx())
            drawCircle(color, thumb, Offset(x, y(db)))
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
    }
}

/** A slider with its value beside the label. Tapping the value lets you type it. */
@Composable
internal fun NumberSlider(kind: EqNumber, value: Double, onChange: (Double) -> Unit, onDone: () -> Unit) {
    var typing by rememberSaveable { mutableStateOf(false) }
    Column {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(kind.label, style = MaterialTheme.typography.bodyMedium)
            Text(
                kind.text(value), Modifier.clickable(onClickLabel = "Type a value", role = Role.Button) { typing = true }.padding(vertical = Dimens.Gap, horizontal = Dimens.Inner),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            kind.place(value), { place -> kind.at(place).let { if (it != value) onChange(it) } },
            Modifier.semantics { contentDescription = kind.label; stateDescription = kind.text(value) }, onValueChangeFinished = onDone,
        )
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

@Composable
private fun NumberDialog(kind: EqNumber, value: Double, onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(selected(plainNumber(value))) }
    val number = typedNumber(field.text, kind.typed)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(kind.label) },
        text = {
            OutlinedTextField(
                field, { if (it.text.length <= 12) field = it }, Modifier.focusedFirst(), singleLine = true, isError = number == null,
                suffix = if (kind.unit.isEmpty()) null else ({ Text(kind.unit.trim()) }),
                supportingText = { Text("${plainNumber(kind.typed.start)} to ${plainNumber(kind.typed.endInclusive)}") },
                // Some keyboards for numbers have no minus.
                trailingIcon = if (!kind.signed) null else ({
                    TextButton({
                        val new = if (field.text.startsWith("-")) field.text.drop(1) else "-${field.text}"
                        field = TextFieldValue(new, TextRange(new.length))
                    }, Modifier.semantics { contentDescription = "Change the sign" }) { Text("+/\u2212") }
                }),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = { TextButton({ number?.let(onSave) }, enabled = number != null) { Text("Save") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
