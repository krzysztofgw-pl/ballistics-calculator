package pl.ballistics.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.RangeSliderState
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.ballistics.app.R
import pl.ballistics.app.toNumber
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The slider's usual top, m/s. A stronger wind stretches it (see [topFor]). */
private const val WIND_SLIDER_TOP = 15f
/** The slider snaps to half metres per second: finer steps are too fiddly for a finger. */
private const val WIND_SLIDER_STEP = 0.5f
/** Half the Material3 slider thumb (4 dp): a value v sits at THUMB_HALF + (width - 2 * THUMB_HALF) * v / top. */
private val THUMB_HALF: Dp = 2.dp

/** Scale top for these winds: 15 m/s, or the next multiple of 5 that leaves room above the strongest. */
private fun topFor(v: Double): Float = max(WIND_SLIDER_TOP, (ceil((v + 1) / 5.0) * 5).toFloat())

/**
 * The wind bracket as one slider with two thumbs: blue for the lightest wind, red for the strongest, in the colours
 * of the holds below. Each figure sits centred over its thumb; the unit is under the top of the scale. Empty values
 * sit at [nowMps]. Releasing the red thumb at the top stretches the scale by 10 m/s for a gale, and a typed-in or
 * forecast wind above 15 m/s stretches it too. Tapping the figures opens the two fields for exact values.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WindRangeSlider(minMps: String, maxMps: String, nowMps: Double, onChange: (min: String, max: String) -> Unit) {
    val lo = minMps.toNumber() ?: nowMps
    val hi = maxMps.toNumber() ?: nowMps
    var typing by remember { mutableStateOf(false) }
    // Grows when the red thumb is let go at the top; never below what the values need.
    var stretched by remember { mutableFloatStateOf(WIND_SLIDER_TOP) }
    val top = max(stretched, topFor(max(lo, hi)))
    fun clamp(v: Double) = v.toFloat().coerceIn(0f, top)
    val start = min(clamp(lo), clamp(hi))
    val end = max(clamp(lo), clamp(hi))
    val startSource = remember { MutableInteractionSource() }
    val endSource = remember { MutableInteractionSource() }
    // No Material steps: with steps the slider insets inner values by the track's rounded ends, so thumbs would not
    // sit over the scale drawn below. Values snap to WIND_SLIDER_STEP here instead, and the mapping stays linear.
    val state = remember(top) { RangeSliderState(start, end, 0, 0f..top) }
    state.startValue = start
    state.endValue = end
    val axis = MaterialTheme.colorScheme.onSurfaceVariant

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth
        // Where a value lies across the slider, from the left edge.
        fun at(v: Float): Dp = THUMB_HALF + (width - THUMB_HALF * 2) * (v / top)

        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier.fillMaxWidth().height(26.dp)
                    .clickable(onClickLabel = stringResource(R.string.action_type_values)) { typing = true },
            ) {
                // Two figures that would overlap are pushed apart around their midpoint.
                val gap = 44.dp
                var a = at(start)
                var b = at(end)
                if (b - a < gap) {
                    val mid = (a + b) / 2
                    a = mid - gap / 2
                    b = mid + gap / 2
                }
                CentredAt(a, width) { WindFigure(lo.coerceAtMost(hi), BracketLight) }
                CentredAt(b, width) { WindFigure(hi.coerceAtLeast(lo), BracketStrong) }
            }
            RangeSlider(
                state = state,
                onValueChange = { r: ClosedFloatingPointRange<Float> -> onChange(fmt(snap(r.start)), fmt(snap(r.endInclusive))) },
                onValueChangeFinished = { if (state.endValue >= top) stretched = top + 10f },
                colors = SliderDefaults.colors(activeTrackColor = MaterialTheme.colorScheme.primary),
                startThumbInteractionSource = startSource,
                endThumbInteractionSource = endSource,
                startThumb = { _: RangeSliderState ->
                    SliderDefaults.Thumb(startSource, colors = SliderDefaults.colors(thumbColor = BracketLight))
                },
                endThumb = { _: RangeSliderState ->
                    SliderDefaults.Thumb(endSource, colors = SliderDefaults.colors(thumbColor = BracketStrong))
                },
            )
            // Ticks every metre per second (every 5 on a stretched scale), longer ones at the labelled fives.
            val minor = if (top > 30f) 5 else 1
            Canvas(Modifier.fillMaxWidth().height(10.dp)) {
                val w = size.width
                val inset = THUMB_HALF.toPx()
                for (v in 0..top.toInt() step minor) {
                    val x = inset + (w - 2 * inset) * v / top
                    val long = v % 5 == 0
                    drawLine(axis, Offset(x, 0f), Offset(x, (if (long) 8.dp else 4.dp).toPx()), 1.dp.toPx())
                }
            }
            Box(Modifier.fillMaxWidth().height(26.dp)) {
                val label = if (top > 30f) 10 else 5
                for (v in 0..top.toInt() step label) {
                    CentredAt(at(v.toFloat()), width) {
                        Text("$v", style = MaterialTheme.typography.labelMedium, color = axis)
                    }
                }
                CentredAt(at(top), width, down = 12.dp) {
                    Text("m/s", style = MaterialTheme.typography.labelSmall, color = axis)
                }
            }
        }
    }

    if (typing) {
        AlertDialog(
            onDismissRequest = { typing = false },
            confirmButton = { TextButton(onClick = { typing = false }) { Text(stringResource(R.string.action_ok)) } },
            title = { Text(stringResource(R.string.section_wind_bracket)) },
            text = {
                FieldRow { m ->
                    NumberField(stringResource(R.string.label_wind_min), minMps, "m/s", m, optional = true) { v -> onChange(v, maxMps) }
                    NumberField(stringResource(R.string.label_wind_max), maxMps, "m/s", m, optional = true) { v -> onChange(minMps, v) }
                }
            },
        )
    }
}

/** Places [content] with its centre at [x] from the left, kept inside [width]. */
@Composable
private fun CentredAt(x: Dp, width: Dp, down: Dp = 0.dp, content: @Composable () -> Unit) {
    Box(
        Modifier.layout { measurable, constraints ->
            val p = measurable.measure(constraints.copy(minWidth = 0))
            val left = (x.roundToPx() - p.width / 2).coerceIn(0, max(0, width.roundToPx() - p.width))
            layout(p.width, p.height) { p.place(IntOffset(left, down.roundToPx())) }
        },
    ) { content() }
}

@Composable
private fun WindFigure(mps: Double, color: Color) {
    Text(
        String.format(Locale.getDefault(), "%.1f", mps),
        color = color,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
    )
}

/** Rounds to the slider step. */
private fun snap(v: Float) = (v / WIND_SLIDER_STEP).roundToInt() * WIND_SLIDER_STEP

/** Stored values use a dot, like the typed-in fields. */
private fun fmt(v: Float) = String.format(Locale.US, "%.1f", v)
