package pl.ballistics.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.ballistics.app.R
import pl.ballistics.app.toNumber
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Top of the wind bracket slider, m/s; a stronger wind can still be typed in. */
private const val WIND_SLIDER_MAX = 15f
/** The slider snaps to half metres per second: finer steps are too fiddly for a finger. */
private const val WIND_SLIDER_STEP = 0.5f

/**
 * The wind bracket as one slider with two thumbs: blue for the lightest wind, red for the strongest, in the colours
 * of the holds below. Empty values sit at [nowMps]. Tapping the figures above opens the two fields for exact values.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WindRangeSlider(minMps: String, maxMps: String, nowMps: Double, onChange: (min: String, max: String) -> Unit) {
    val lo = (minMps.toNumber() ?: nowMps)
    val hi = (maxMps.toNumber() ?: nowMps)
    var typing by remember { mutableStateOf(false) }
    fun clamp(v: Double) = v.toFloat().coerceIn(0f, WIND_SLIDER_MAX)
    val start = min(clamp(lo), clamp(hi))
    val end = max(clamp(lo), clamp(hi))
    val startSource = remember { MutableInteractionSource() }
    val endSource = remember { MutableInteractionSource() }

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.action_type_values)) { typing = true }
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            WindFigure(lo, BracketLight)
            WindFigure(hi, BracketStrong)
        }
        val steps = (WIND_SLIDER_MAX / WIND_SLIDER_STEP).roundToInt() - 1
        val state = remember { RangeSliderState(start, end, steps, 0f..WIND_SLIDER_MAX) }
        state.startValue = start
        state.endValue = end
        RangeSlider(
            state = state,
            onValueChange = { r: ClosedFloatingPointRange<Float> -> onChange(fmt(r.start), fmt(r.endInclusive)) },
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
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(0, 5, 10, 15).forEach {
                Text("$it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

@Composable
private fun WindFigure(mps: Double, color: Color) {
    Box(contentAlignment = Alignment.Center) {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 18.sp)) { append(String.format(Locale.getDefault(), "%.1f", mps)) }
                withStyle(SpanStyle(fontSize = 13.sp)) { append(" m/s") }
            },
            color = color,
        )
    }
}

/** Stored values use a dot, like the typed-in fields. */
private fun fmt(v: Float) = String.format(Locale.US, "%.1f", v)
