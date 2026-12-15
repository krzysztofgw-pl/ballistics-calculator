package pl.ballistics.app.ui

import pl.ballistics.app.data.CardShade
import pl.ballistics.app.data.ColorSource
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt
import androidx.compose.material3.CircularProgressIndicator
import pl.ballistics.app.BuildConfig
import pl.ballistics.app.R
import pl.ballistics.app.data.CompassSource
import pl.ballistics.app.data.AltitudeSource
import pl.ballistics.app.data.Conditions
import pl.ballistics.app.data.PressureSource
import pl.ballistics.app.data.Correction
import pl.ballistics.app.data.SyncState
import pl.ballistics.app.data.ThemeMode
import pl.ballistics.app.data.ChartKind
import pl.ballistics.app.data.UiSettings
import pl.ballistics.app.reticle.Reticle
import pl.ballistics.app.reticle.Reticles
import java.time.LocalDate

/** Look and layout of the app, sync and backup. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    ui: UiSettings,
    onUi: ((UiSettings) -> UiSettings) -> Unit,
    pressureIsQnh: Boolean,
    onPressureIsQnh: (Boolean) -> Unit,
    conditions: Conditions,
    onConditions: ((Conditions) -> Conditions) -> Unit,
    /** Design keys (Reticles.designKey) of the reticles on the user's rifles. */
    usedReticles: Set<String>,
    sync: SyncState,
    onSignIn: suspend (Context) -> String?,
    onSignOut: () -> Unit,
    onDeleteAccount: suspend (Context) -> String?,
    onExport: () -> String,
    onImport: (String) -> Boolean,
    onCheckUpdate: () -> Unit,
    stealthOn: Boolean,
    onOpenStealth: () -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenOfflineMaps: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hasBarometer = remember { DeviceSensors.hasBarometer(context) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val ok = runCatching {
            context.contentResolver.openOutputStream(uri)?.use { it.write(onExport().toByteArray()) } != null
        }.getOrDefault(false)
        Toast.makeText(context, context.getString(if (ok) R.string.toast_exported else R.string.toast_export_failed), Toast.LENGTH_SHORT).show()
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
        }.getOrNull()
        val ok = text != null && onImport(text)
        Toast.makeText(context, context.getString(if (ok) R.string.toast_imported else R.string.toast_import_failed), Toast.LENGTH_SHORT).show()
    }

    Scaffold(
        // Keep content clear of system bars, display cutouts and the keyboard (edge-to-edge).
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                title = { Text(stringResource(R.string.title_settings)) },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onOpenProfiles, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.action_profiles))
            }
            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onOpenOfflineMaps, modifier = Modifier.fillMaxWidth()) {
                Icon(ImageVector.vectorResource(R.drawable.ic_offline), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.offline_maps))
            }

            Section(stringResource(R.string.section_ballistic_model)) {
                SwitchRow(stringResource(R.string.label_spin_drift), conditions.spinDrift) { v -> onConditions { it.copy(spinDrift = v) } }
                SwitchRow(stringResource(R.string.label_aero_jump), conditions.aerodynamicJump) { v -> onConditions { it.copy(aerodynamicJump = v) } }
                SwitchRow(stringResource(R.string.label_coriolis), conditions.coriolis) { v -> onConditions { it.copy(coriolis = v) } }
            }

            Section(stringResource(R.string.section_measurements)) {
                TwoOptions(
                    stringResource(R.string.label_pressure),
                    stringResource(R.string.option_qnh), stringResource(R.string.option_station),
                    pressureIsQnh, onPressureIsQnh,
                )
                // Pressure source and compass: the chosen source gets a round Test button left of its button, which
                // reads it without touching the conditions. The buttons share one width, so nothing moves when it shows.
                val sources = PressureSource.entries.filter { it != PressureSource.PHONE || hasBarometer || ui.pressureSource == it }
                Choice(
                    stringResource(R.string.label_pressure_source), ui.pressureSource, sources,
                    name = { stringResource(it.label) },
                    minButtonWidth = SOURCE_BUTTON_WIDTH,
                    leading = {
                        when (ui.pressureSource) {
                            PressureSource.GARMIN -> WatchPressureButton({ }, label = stringResource(R.string.action_test_pressure), round = true)
                            PressureSource.PHONE -> PhonePressureButton({ }, label = stringResource(R.string.action_test_pressure), round = true)
                            PressureSource.NONE -> Unit
                        }
                    },
                ) { source -> onUi { it.copy(pressureSource = source) } }
                // The compass Test shows the watch heading beside the declination here, so flipping the watch
                // between true and magnetic north shows which one it sends.
                var compassTest by remember { mutableStateOf<String?>(null) }
                Choice(
                    stringResource(R.string.label_compass_source), ui.compassSource, CompassSource.entries,
                    name = { stringResource(it.label) },
                    minButtonWidth = SOURCE_BUTTON_WIDTH,
                    leading = { if (ui.compassSource == CompassSource.GARMIN) WatchCompassTest { compassTest = it } },
                ) { source -> compassTest = null; onUi { it.copy(compassSource = source) } }
                if (ui.compassSource == CompassSource.GARMIN) compassTest?.let { TestResult(it) }
                Choice(
                    stringResource(R.string.label_altitude_source), ui.altitudeSource, AltitudeSource.entries,
                    name = { stringResource(it.label) },
                ) { source -> onUi { it.copy(altitudeSource = source) } }
                // Same order as on Conditions: pressure, altitude, then the latitude below them.
                Row(
                    Modifier.fillMaxWidth().clickable { onUi { it.copy(locationSetsLatitude = !it.locationSetsLatitude) } },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.label_latitude_from_location), Modifier.weight(1f))
                    Checkbox(checked = ui.locationSetsLatitude, onCheckedChange = { v -> onUi { it.copy(locationSetsLatitude = v) } })
                }
                TwoOptions(
                    stringResource(R.string.label_forecast_direction),
                    stringResource(R.string.option_clock), stringResource(R.string.option_true),
                    !ui.forecastTrueBearing,
                ) { clock -> onUi { it.copy(forecastTrueBearing = !clock) } }
                // Refresh conditions: what the forecast fills, and whether the app refreshes by itself on start.
                SwitchRow(stringResource(R.string.label_forecast_fill_atmosphere), ui.forecastFillAtmosphere) { v ->
                    onUi { it.copy(forecastFillAtmosphere = v) }
                }
                SwitchRow(stringResource(R.string.label_refresh_on_start), ui.refreshOnStart) { v -> onUi { it.copy(refreshOnStart = v) } }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.label_refresh_older_than), Modifier.weight(1f).padding(end = 8.dp))
                    ConnectedOptions(listOf(1, 3, 6), ui.refreshMaxAgeHours, { stringResource(R.string.hours_short, it) }) { h ->
                        onUi { it.copy(refreshMaxAgeHours = h) }
                    }
                }
            }

            StealthSettings(ui.pressureSource == PressureSource.GARMIN, onOpenStealth)

            Section(stringResource(R.string.section_display)) {
                // Light and Dark each carry the card shade of that theme; the previews show each in its own theme's colours.
                val context = LocalContext.current
                ThemeMode.entries.forEach { mode ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        // Only the radio and its label pick the theme; the shade button beside them leaves it as it is.
                        Row(
                            Modifier.weight(1f).clickable { onUi { it.copy(theme = mode) } },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = ui.theme == mode, onClick = { onUi { it.copy(theme = mode) } })
                            Text(stringResource(mode.label))
                        }
                        if (mode != ThemeMode.SYSTEM) {
                            val dark = mode == ThemeMode.DARK
                            val scheme = remember(dark, ui.colors) { colorScheme(context, dark, ui.colors) }
                            ChoiceButton(
                                if (dark) ui.cardShadeDark else ui.cardShadeLight,
                                CardShade.entries,
                                name = { stringResource(it.label) },
                                swatch = { scheme.surface to it.color(scheme) },
                            ) { shade -> onUi { if (dark) it.copy(cardShadeDark = shade) else it.copy(cardShadeLight = shade) } }
                        }
                    }
                }
                // Each option previews its primary colour on its page, in the theme now shown.
                val darkNow = isDarkTheme(ui.theme)
                Choice(
                    stringResource(R.string.label_colors),
                    ui.colors,
                    ColorSource.entries,
                    name = { stringResource(it.label) },
                    swatch = { src -> colorScheme(context, darkNow, src).let { it.surface to it.primary } },
                ) { src -> onUi { it.copy(colors = src) } }
                SwitchRow(stringResource(R.string.label_keep_screen_on), ui.keepScreenOn) { v -> onUi { it.copy(keepScreenOn = v) } }
                SwitchRow(stringResource(R.string.label_wind_bracket_on_lens), ui.windBracketOnLens) { v -> onUi { it.copy(windBracketOnLens = v) } }
                SwitchRow(stringResource(R.string.label_wind_flag_on_lens), ui.windFlagOnLens) { v -> onUi { it.copy(windFlagOnLens = v) } }
                SwitchRow(stringResource(R.string.label_highlight_refreshed), ui.highlightRefreshed) { v -> onUi { it.copy(highlightRefreshed = v) } }
                Placement(stringResource(R.string.label_tabs), ui.tabsAtTop) { v -> onUi { it.copy(tabsAtTop = v) } }
                Placement(stringResource(R.string.label_sub_tabs), ui.subTabsAtTop) { v -> onUi { it.copy(subTabsAtTop = v) } }
                // The switch turns all charts on or off; the arrow opens the list of single charts.
                var chartsOpen by rememberSaveable { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).clickable(enabled = ui.showCharts) { chartsOpen = !chartsOpen },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.label_show_charts), Modifier.weight(1f))
                        if (ui.showCharts) {
                            Text(
                                "${ChartKind.entries.count { it !in ui.hiddenCharts }}/${ChartKind.entries.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Icon(
                                if (chartsOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                stringResource(if (chartsOpen) R.string.action_collapse else R.string.action_expand),
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    AppSwitch(checked = ui.showCharts, onCheckedChange = { v -> onUi { it.copy(showCharts = v) } })
                }
                if (ui.showCharts && chartsOpen) {
                    Column(Modifier.padding(start = 16.dp)) {
                        ChartKind.entries.forEach { kind ->
                            SwitchRow(stringResource(kind.label), kind !in ui.hiddenCharts) { on ->
                                onUi { it.copy(hiddenCharts = if (on) it.hiddenCharts - kind else it.hiddenCharts + kind) }
                            }
                        }
                    }
                }
            }

            Collapsible(stringResource(R.string.section_corrections)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Spacer(Modifier.weight(1f))
                    Text(stringResource(R.string.label_elevation), Modifier.width(CHIP_WIDTH), style = MaterialTheme.typography.labelMedium)
                    Text(stringResource(R.string.label_windage), Modifier.width(CHIP_WIDTH), style = MaterialTheme.typography.labelMedium)
                }
                // The reticles of the user's rifles first; the rest of the library folds away under Other reticles.
                @Composable
                fun ReticleRow(r: Reticle) {
                    val key = Reticles.designKey(r)
                    val c = ui.correction(key)
                    fun set(next: Correction) = onUi { it.copy(corrections = it.corrections + (key to next)) }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(r.family), Modifier.weight(1f))
                        DialOrHold(c.dialElevation) { set(c.copy(dialElevation = it)) }
                        DialOrHold(c.dialWindage) { set(c.copy(dialWindage = it)) }
                    }
                }
                val (mine, others) = Reticles.designs.partition { Reticles.designKey(it) in usedReticles }
                mine.forEach { ReticleRow(it) }
                if (mine.isEmpty()) {
                    others.forEach { ReticleRow(it) }
                } else {
                    var othersOpen by rememberSaveable { mutableStateOf(false) }
                    Row(
                        Modifier.fillMaxWidth().clickable { othersOpen = !othersOpen }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.label_other_reticles), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Icon(
                            if (othersOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                            stringResource(if (othersOpen) R.string.action_collapse else R.string.action_expand),
                        )
                    }
                    if (othersOpen) others.forEach { ReticleRow(it) }
                }
            }

            Section(stringResource(R.string.section_sync)) {
                if (stealthOn && sync !is SyncState.Unavailable) {
                    Text(stringResource(R.string.sync_paused_stealth), style = MaterialTheme.typography.bodyMedium)
                } else when (sync) {
                    SyncState.Unavailable -> Unit
                    SyncState.SignedOut -> GoogleButton(stringResource(R.string.action_sign_in_google)) {
                        scope.launch {
                            onSignIn(context)?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
                        }
                    }
                    is SyncState.SignedIn -> SignedInRow(sync, onSignOut) {
                        scope.launch {
                            val error = onDeleteAccount(context)
                            Toast.makeText(context, error ?: context.getString(R.string.toast_account_deleted), Toast.LENGTH_LONG).show()
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { exportLauncher.launch("ballistics-${LocalDate.now()}.json") }) {
                        Icon(ImageVector.vectorResource(R.drawable.ic_export), null, Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.action_export))
                    }
                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
                        Icon(ImageVector.vectorResource(R.drawable.ic_import), null, Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.action_import))
                    }
                }
            }

            Section(stringResource(R.string.section_about)) {
                val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.app_version, version), Modifier.weight(1f))
                    // Store builds are updated by the store.
                    if (BuildConfig.SELF_UPDATE) {
                        FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onCheckUpdate) { Text(stringResource(R.string.action_check_update)) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { context.findActivity()?.rateApp() }) {
                        Icon(Icons.Filled.Star, null, Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.action_rate_app))
                    }
                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { context.shareApp() }) {
                        Icon(Icons.Filled.Share, null, Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.action_share_app))
                    }
                }
                FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { context.openUrl(PRIVACY_POLICY_URL) }) { Text(stringResource(R.string.action_privacy_policy)) }
                if (BuildConfig.SELF_UPDATE) {
                    SwitchRow(stringResource(R.string.label_check_update_on_start), ui.checkUpdateOnStart) { v ->
                        onUi { it.copy(checkUpdateOnStart = v) }
                    }
                }
            }
        }
    }
}

private val CHIP_WIDTH = 80.dp

/** Pressure measurement and Compass buttons: wide enough for any source, so a Test button beside them moves nothing. */
private val SOURCE_BUTTON_WIDTH = 112.dp

private const val PRIVACY_POLICY_URL = "https://krzysztofgw-pl.github.io/ballistics-calculator/privacy.html"

/** Round button that reads the watch compass without touching the conditions; [onResult] gets the heading with the declination here. */
@Composable
private fun WatchCompassTest(onResult: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    FilledTonalIconButton(enabled = !running, onClick = {
        running = true
        scope.launch {
            onResult(
                when (val r = WatchCompass.read(context)) {
                    is WatchCompass.Reading.Heading -> {
                        val declination = DeviceSensors.lastKnown(context)?.let { DeviceSensors.declinationDeg(it) }
                        context.getString(
                            R.string.watch_compass_test,
                            r.degrees.roundToInt().toString(),
                            declination?.let { String.format(Locale.US, "%+.1f", it) } ?: "?",
                        )
                    }
                    is WatchCompass.Reading.Failed -> r.message
                },
            )
            running = false
        }
    }) {
        if (running) CircularProgressIndicator(Modifier.size(ButtonDefaults.IconSize), strokeWidth = 2.dp)
        else Icon(
            ImageVector.vectorResource(R.drawable.ic_watch),
            contentDescription = stringResource(R.string.action_test_compass),
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
    }
}

/** A Test result: a tinted box with the watch icon, so the fresh reading stands apart from the settings around it. */
@Composable
private fun TestResult(text: String) {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                ImageVector.vectorResource(R.drawable.ic_watch),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
            Spacer(Modifier.width(8.dp))
            Text(text, color = MaterialTheme.colorScheme.onTertiaryContainer, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private fun Context.openUrl(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

/** The icon-only Google button: a white circle with the Google "G" in its own colours. */
@Composable
private fun GoogleButton(description: String, onClick: () -> Unit) {
    OutlinedIconButton(
        onClick = onClick,
        modifier = Modifier.size(48.dp),
        colors = IconButtonDefaults.outlinedIconButtonColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Color(0xFF747775)),
    ) {
        Image(
            painterResource(R.drawable.ic_google),
            contentDescription = description,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Signed in: whether the cloud copy is in sync, and the Google button, which asks before
 * signing out of the account and offers deleting it there too. Deleting the account removes
 * the cloud copy and the sign-in; the profiles on this phone stay.
 */
@Composable
private fun SignedInRow(sync: SyncState.SignedIn, onSignOut: () -> Unit, onDelete: () -> Unit) {
    val failed = sync.error != null
    var confirm by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val account = sync.email ?: stringResource(R.string.sync_signed_in)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            ImageVector.vectorResource(R.drawable.ic_cloud_done),
            contentDescription = stringResource(R.string.sync_signed_in),
            modifier = Modifier.size(32.dp),
            tint = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) {
            sync.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
        GoogleButton(stringResource(R.string.action_sign_out)) { confirm = true }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            text = { Text(stringResource(R.string.sign_out_prompt, account)) },
            // The dialog lays these out as Delete account · Cancel · Sign out, wrapping on narrow screens.
            dismissButton = {
                FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { confirm = false; confirmDelete = true }) {
                    Text(stringResource(R.string.action_delete_account), color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Row {
                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { confirm = false }) { Text(stringResource(R.string.action_cancel)) }
                    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { confirm = false; onSignOut() }) { Text(stringResource(R.string.action_sign_out)) }
                }
            },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.action_delete_account)) },
            text = { Text(stringResource(R.string.delete_account_prompt, account)) },
            confirmButton = {
                FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { confirmDelete = false; onDelete() }) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** A chip that reads Dial when selected and Hold otherwise; a tap switches it. */
@Composable
private fun DialOrHold(dial: Boolean, onChange: (Boolean) -> Unit) {
    FilterChip(
        selected = dial,
        onClick = { onChange(!dial) },
        label = { Text(stringResource(if (dial) R.string.correction_dial else R.string.correction_hold)) },
        modifier = Modifier.width(CHIP_WIDTH),
    )
}

@Composable
private fun Placement(label: String, atTop: Boolean, onChange: (Boolean) -> Unit) =
    TwoOptions(label, stringResource(R.string.placement_top), stringResource(R.string.placement_bottom), atTop, onChange)
