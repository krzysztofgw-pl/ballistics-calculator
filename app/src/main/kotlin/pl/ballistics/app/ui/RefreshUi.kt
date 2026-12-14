package pl.ballistics.app.ui

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import pl.ballistics.app.R
import pl.ballistics.app.RefreshState
import pl.ballistics.app.data.ConditionsRefresh.Item
import pl.ballistics.app.data.Conditions
import pl.ballistics.app.toNumber
import java.text.DateFormat

/** Runs [action] once location permission has been asked for (granted or not). */
@Composable
fun rememberWithLocationPermission(): (() -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        pending?.invoke()
        pending = null
    }
    return { action ->
        if (DeviceSensors.hasLocationPermission(context)) {
            action()
        } else {
            pending = action
            launcher.launch(DeviceSensors.locationPermissions)
        }
    }
}

/** The time of a refresh: the time alone today, with the date before. */
private fun refreshTime(ms: Long, now: Long): String =
    DateUtils.formatSameDayTime(ms, now, DateFormat.SHORT, DateFormat.SHORT).toString()

/** The clock, ticking each minute, so a chip turns stale while the screen is open. */
@Composable
private fun minuteClock(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000 - now % 60_000)
            now = System.currentTimeMillis()
        }
    }
    return now
}

/** On top of Conditions: one button for every source, and when it last ran (tap for what it filled, and Undo). */
@Composable
fun RefreshConditionsButton(
    state: RefreshState,
    conditions: Conditions,
    onRefresh: () -> Unit,
    onUndo: () -> Unit,
) {
    val withPermission = rememberWithLocationPermission()
    val now = minuteClock()
    var details by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        FilledTonalButton(shapes = ButtonDefaults.shapes(), enabled = !state.running, onClick = { withPermission(onRefresh) }, modifier = Modifier.fillMaxWidth()) {
            if (state.running) CircularProgressIndicator(Modifier.size(ButtonDefaults.IconSize), strokeWidth = 2.dp)
            else Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.action_refresh_conditions), maxLines = 1)
        }
        if (state.lastMs > 0) {
            Box {
                Text(
                    stringResource(R.string.refresh_updated_at, refreshTime(state.lastMs, now)),
                    Modifier.clickable(enabled = state.outcome != null) { details = true }.padding(4.dp),
                    style = MaterialTheme.typography.labelSmall,
                )
                RefreshDetails(details, state, conditions, { details = false }, { withPermission(onRefresh) }, onUndo)
            }
        }
    }
}

/**
 * On the Target tab, beside the target speed: when the conditions were last refreshed, amber once older
 * than Settings allow, spinning while a refresh runs. A tap shows what it filled, with Undo and Refresh;
 * never refreshed, a tap refreshes.
 */
@Composable
fun RefreshChip(
    state: RefreshState,
    conditions: Conditions,
    maxAgeHours: Int,
    onRefresh: () -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val withPermission = rememberWithLocationPermission()
    val now = minuteClock()
    var details by remember { mutableStateOf(false) }
    val stale = state.lastMs > 0 && now - state.lastMs > maxAgeHours * 3_600_000L
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val colors = if (stale) {
        ButtonDefaults.filledTonalButtonColors(
            containerColor = if (dark) Color(0xFF5C3B00) else Color(0xFFFFDDB3),
            contentColor = if (dark) Color(0xFFFFDDB3) else Color(0xFF2A1800),
        )
    } else {
        ButtonDefaults.filledTonalButtonColors()
    }
    val time = state.lastMs.takeIf { it > 0 }?.let { refreshTime(it, now) }
    Box(modifier) {
        FilledTonalButton(
            shapes = ButtonDefaults.shapes(),
            onClick = { if (state.lastMs == 0L || state.outcome == null && !state.running) withPermission(onRefresh) else details = true },
            colors = colors,
            contentPadding = PaddingValues(horizontal = 12.dp),
        ) {
            if (state.running) CircularProgressIndicator(Modifier.size(ButtonDefaults.IconSize), strokeWidth = 2.dp)
            else Icon(
                Icons.Filled.Refresh,
                contentDescription = time?.let { stringResource(R.string.refresh_chip_description, it) } ?: stringResource(R.string.refresh_never),
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
            if (time != null) {
                Spacer(Modifier.width(6.dp))
                Text(time, maxLines = 1)
            }
        }
        RefreshDetails(details, state, conditions, { details = false }, { withPermission(onRefresh) }, onUndo)
    }
}

/** What the last refresh filled (and what it could not read), with Undo and Refresh. */
@Composable
private fun RefreshDetails(
    open: Boolean,
    state: RefreshState,
    c: Conditions,
    onClose: () -> Unit,
    onRefresh: () -> Unit,
    onUndo: () -> Unit,
) {
    val outcome = state.outcome
    DropdownMenu(expanded = open, onDismissRequest = onClose, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.widthIn(min = 220.dp).padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (outcome != null) {
                for (item in Item.entries) {
                    val filled = item in outcome.filled
                    if (!filled && item !in outcome.failed) continue
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(stringResource(itemLabel(item)), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (filled) Text(itemValue(item, c))
                        else Text(stringResource(R.string.refresh_not_read), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                if (outcome != null) FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { onUndo(); onClose() }) { Text(stringResource(R.string.action_undo)) }
                FilledTonalButton(shapes = ButtonDefaults.shapes(), enabled = !state.running, onClick = { onRefresh(); onClose() }) { Text(stringResource(R.string.action_refresh)) }
            }
        }
    }
}

private fun itemLabel(item: Item): Int = when (item) {
    Item.WIND -> R.string.section_wind
    Item.TEMPERATURE -> R.string.label_temperature
    Item.HUMIDITY -> R.string.label_humidity
    Item.PRESSURE -> R.string.label_pressure
    Item.ALTITUDE -> R.string.label_altitude
    Item.LATITUDE -> R.string.label_latitude
}

private fun itemValue(item: Item, c: Conditions): String = when (item) {
    Item.WIND -> "${c.windSpeed} m/s · " + (c.windFromDeg.toNumber()?.let { clockText(it, halfHours = true) } ?: "–")
    Item.TEMPERATURE -> "${c.temperatureC} °C"
    Item.HUMIDITY -> "${c.humidityPct} %"
    Item.PRESSURE -> "${c.pressureHpa} hPa"
    Item.ALTITUDE -> "${c.altitudeM} m"
    Item.LATITUDE -> "${c.latitudeDeg}°"
}

/** A light ring around what a refresh changed, fading with [alpha] (B3 in Settings → Display). */
fun Modifier.refreshGlow(alpha: Float, color: Color, corner: Dp = 10.dp): Modifier =
    if (alpha <= 0f) this else drawWithContent {
        drawContent()
        val r = CornerRadius(corner.toPx())
        val spread = 4.dp.toPx()
        drawRoundRect(
            color.copy(alpha = alpha * 0.3f),
            topLeft = Offset(-spread, -spread),
            size = Size(size.width + 2 * spread, size.height + 2 * spread),
            cornerRadius = CornerRadius(r.x + spread),
            style = Stroke(spread * 2),
        )
        drawRoundRect(color.copy(alpha = alpha), cornerRadius = r, style = Stroke(2.5.dp.toPx()))
    }
