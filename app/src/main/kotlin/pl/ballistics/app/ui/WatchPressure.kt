package pl.ballistics.app.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import pl.ballistics.app.R
import pl.ballistics.app.data.Conditions
import pl.ballistics.app.data.GarminPressure
import java.util.Locale

/** What the failure dialog offers to fix the missing piece; only shown when that piece is missing. */
private enum class WatchFix { InstallGarminConnect, InstallWatchApp }

private data class WatchError(val text: String, val fix: WatchFix? = null)

private const val RATING_PREFS = "watch_rating"
private const val KEY_READINGS = "readings"
private const val KEY_NEXT_ASK = "next_ask"
private const val KEY_DONE = "done"
private const val FIRST_ASK = 3
private const val ASK_AGAIN_AFTER = 5

/**
 * Counts a successful reading and tells whether to suggest rating Station Pressure: at the third
 * reading, then [ASK_AGAIN_AFTER] readings after each "Later"; never again after "Rate" or "No thanks".
 */
private fun countReadingAndCheckRating(context: Context): Boolean {
    val prefs = context.getSharedPreferences(RATING_PREFS, Context.MODE_PRIVATE)
    if (prefs.getBoolean(KEY_DONE, false)) return false
    val readings = prefs.getInt(KEY_READINGS, 0) + 1
    prefs.edit().putInt(KEY_READINGS, readings).apply()
    return readings >= prefs.getInt(KEY_NEXT_ASK, FIRST_ASK)
}

private fun answerRating(context: Context, later: Boolean) {
    val prefs = context.getSharedPreferences(RATING_PREFS, Context.MODE_PRIVATE)
    if (later) {
        prefs.edit().putInt(KEY_NEXT_ASK, prefs.getInt(KEY_READINGS, 0) + ASK_AGAIN_AFTER).apply()
    } else {
        prefs.edit().putBoolean(KEY_DONE, true).apply()
    }
}

/**
 * Fills in the station pressure from a Garmin watch's barometer, through Garmin Connect. Shown when
 * the watch is switched on in Settings; without Garmin Connect it reports that as its failure.
 */
@Composable
fun WatchPressureButton(
    update: ((Conditions) -> Conditions) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    /** A round icon-only button (Settings' Test beside the source); [label] becomes its description. */
    round: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<WatchError?>(null) }
    var showError by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var askRating by remember { mutableStateOf(false) }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    // As wide as the pressure field above it. Progress and the reading show as toasts; a failure leaves a
    // warning icon whose dialog keeps Garmin Connect's status, the only diagnostic in the field. When the
    // failure is a missing piece (Garmin Connect, or Station Pressure on the watch), the dialog offers it.
    val warning = @Composable {
        if (error != null) {
            IconButton(onClick = { showError = true }) {
                Icon(Icons.Filled.Warning, stringResource(R.string.watch_pressure_problem), tint = MaterialTheme.colorScheme.error)
            }
        }
    }
    val read = {
        job = scope.launch {
            error = null
            toast(context.getString(R.string.watch_pressure_connecting))
            val result = GarminPressure.read(context) { toast(context.getString(R.string.watch_pressure_confirm)) }
            error = when (result) {
                is GarminPressure.Result.Pressure -> {
                    val hPa = String.format(Locale.US, "%.1f", result.hPa)
                    update { it.copy(pressureHpa = hPa, pressureIsQnh = false) }
                    toast(context.getString(R.string.watch_pressure_result, hPa))
                    askRating = countReadingAndCheckRating(context)
                    null
                }
                GarminPressure.Result.NoGarminConnect -> WatchError(
                    context.getString(R.string.watch_pressure_no_connect),
                    WatchFix.InstallGarminConnect.takeUnless { GarminPressure.garminConnectInstalled(context) },
                )
                GarminPressure.Result.NoWatch -> WatchError(context.getString(R.string.watch_pressure_no_watch))
                GarminPressure.Result.Blocked -> WatchError(context.getString(R.string.stealth_watch_blocked))
                GarminPressure.Result.AppNotInstalled ->
                    WatchError(context.getString(R.string.watch_pressure_not_installed), WatchFix.InstallWatchApp)
                is GarminPressure.Result.NoAnswer -> WatchError(context.getString(R.string.watch_pressure_no_answer, result.details))
                GarminPressure.Result.NoHeading -> WatchError(context.getString(R.string.watch_compass_old_app), WatchFix.InstallWatchApp)
            }
            job = null
        }
    }
    val text = label ?: stringResource(R.string.action_watch_pressure_short)
    // The round button keeps its warning on its left, so whatever stands right of it does not move.
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (round) {
            warning()
            FilledTonalIconButton(enabled = job == null, onClick = read) {
                if (job != null) CircularProgressIndicator(Modifier.size(ButtonDefaults.IconSize), strokeWidth = 2.dp)
                else Icon(ImageVector.vectorResource(R.drawable.ic_watch), contentDescription = text, modifier = Modifier.size(ButtonDefaults.IconSize))
            }
        } else {
            FilledTonalButton(shapes = ButtonDefaults.shapes(), enabled = job == null, modifier = Modifier.weight(1f), onClick = read) {
                if (job != null) {
                    CircularProgressIndicator(Modifier.size(ButtonDefaults.IconSize), strokeWidth = 2.dp)
                } else {
                    Icon(ImageVector.vectorResource(R.drawable.ic_watch), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                }
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(text, maxLines = 1)
            }
            warning()
        }
    }
    if (showError) {
        error?.let { shown ->
            val close = @Composable { FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { showError = false }) { Text(stringResource(R.string.action_close)) } }
            AlertDialog(
                onDismissRequest = { showError = false },
                icon = { Icon(Icons.Filled.Warning, contentDescription = null) },
                title = { Text(stringResource(R.string.watch_pressure_problem)) },
                text = { Text(shown.text) },
                confirmButton = {
                    when (shown.fix) {
                        null -> close()
                        WatchFix.InstallGarminConnect -> FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = {
                            showError = false
                            GarminPressure.openGarminConnectInPlayStore(context)
                        }) { Text(stringResource(R.string.action_install_garmin_connect)) }
                        WatchFix.InstallWatchApp -> FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = {
                            showError = false
                            scope.launch {
                                if (!GarminPressure.openWatchAppInStore(context)) {
                                    toast(context.getString(R.string.watch_pressure_store_failed))
                                }
                            }
                        }) { Text(stringResource(R.string.action_get_watch_app)) }
                    }
                },
                dismissButton = if (shown.fix != null) close else null,
            )
        }
    }
    if (askRating) {
        AlertDialog(
            // Dismissing without an answer counts as "Later".
            onDismissRequest = {
                askRating = false
                answerRating(context, later = true)
            },
            title = { Text(stringResource(R.string.watch_rating_title)) },
            text = { Text(stringResource(R.string.watch_rating_text)) },
            confirmButton = {
                FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = {
                    askRating = false
                    answerRating(context, later = false)
                    scope.launch {
                        if (!GarminPressure.openWatchAppInStore(context)) {
                            toast(context.getString(R.string.watch_pressure_store_failed))
                        }
                    }
                }) { Text(stringResource(R.string.action_rate_app)) }
            },
            dismissButton = {
                Row {
                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = {
                        askRating = false
                        answerRating(context, later = false)
                    }) { Text(stringResource(R.string.action_no_thanks)) }
                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = {
                        askRating = false
                        answerRating(context, later = true)
                    }) { Text(stringResource(R.string.action_later)) }
                }
            },
        )
    }
}

/** Fills in the station pressure from the phone's own barometer; [label] replaces the button's text (Test in Settings). */
@Composable
fun PhonePressureButton(
    update: ((Conditions) -> Conditions) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    /** A round icon-only button (Settings' Test beside the source); [label] becomes its description. */
    round: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    val read = {
        job = scope.launch {
            val hPa = DeviceSensors.barometerHpa(context)?.let { String.format(Locale.US, "%.1f", it) }
            if (hPa != null) update { it.copy(pressureHpa = hPa, pressureIsQnh = false) }
            val text = if (hPa != null) context.getString(R.string.phone_pressure_result, hPa) else context.getString(R.string.phone_pressure_none)
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            job = null
        }
    }
    if (round) {
        FilledTonalIconButton(enabled = job == null, modifier = modifier, onClick = read) {
            if (job != null) CircularProgressIndicator(Modifier.size(ButtonDefaults.IconSize), strokeWidth = 2.dp)
            else Icon(
                ImageVector.vectorResource(R.drawable.ic_phone),
                contentDescription = label ?: stringResource(R.string.action_phone_pressure_short),
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
        }
        return
    }
    FilledTonalButton(shapes = ButtonDefaults.shapes(), enabled = job == null, modifier = modifier, onClick = read) {
        if (job != null) {
            CircularProgressIndicator(Modifier.size(ButtonDefaults.IconSize), strokeWidth = 2.dp)
        } else {
            Icon(ImageVector.vectorResource(R.drawable.ic_phone), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        }
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(label ?: stringResource(R.string.action_phone_pressure_short), maxLines = 1)
    }
}
