package pl.ballistics.app.ui

import android.app.StatusBarManager
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.content.ComponentName
import android.graphics.drawable.Icon as GraphicsIcon
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.core.content.ContextCompat
import pl.ballistics.app.tile.StealthTileService
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.ballistics.app.R
import pl.ballistics.app.data.Stealth

/** Which of the phone's radios are on; read again each time the app comes back to the front. */
data class Radios(
    val airplane: Boolean,
    val wifi: Boolean,
    val bluetooth: Boolean,
    val location: Boolean,
    /**
     * "Wi-Fi scanning" / "Bluetooth scanning" in the location settings: the phone keeps scanning with
     * Wi-Fi or Bluetooth switched off, and a Wi-Fi scan sends probe requests. Airplane mode does not stop it.
     */
    val scanning: Boolean,
    /** Null on a phone without NFC. */
    val nfc: Boolean?,
    /** Whether the phone has UWB at all; its state needs a permission the app does not ask for. */
    val hasUwb: Boolean,
) {
    /**
     * Whether the phone still transmits. Cellular is covered by airplane mode; Wi-Fi and Bluetooth are
     * checked on their own, since airplane mode does not always turn them off (Android remembers if they
     * were turned back on in airplane mode). GPS only receives, so it is left out.
     */
    val transmitting: Boolean get() = !airplane || wifi || bluetooth || (scanning && location) || nfc == true

    companion object {
        /** Global settings, readable without any permission. */
        fun read(context: Context): Radios {
            val cr = context.contentResolver
            fun global(name: String) = runCatching { Settings.Global.getInt(cr, name, 0) != 0 }.getOrDefault(false)
            val lm = context.getSystemService(LocationManager::class.java)
            val location = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) lm.isLocationEnabled
                else lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
            }.getOrDefault(false)
            return Radios(
                airplane = global(Settings.Global.AIRPLANE_MODE_ON),
                wifi = global(Settings.Global.WIFI_ON),
                bluetooth = global(Settings.Global.BLUETOOTH_ON),
                scanning = global("wifi_scan_always_enabled") || global("ble_scan_always_enabled"),
                nfc = runCatching { NfcAdapter.getDefaultAdapter(context)?.isEnabled }.getOrNull(),
                hasUwb = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    context.packageManager.hasSystemFeature(PackageManager.FEATURE_UWB),
                location = location,
            )
        }
    }
}

@Composable
fun rememberRadios(): Radios {
    val context = LocalContext.current
    var radios by remember { mutableStateOf(Radios.read(context)) }
    LifecycleResumeEffect(Unit) {
        radios = Radios.read(context)
        onPauseOrDispose { }
    }
    return radios
}

private fun Context.openSettings(action: String) {
    val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        runCatching { startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

/** "NFC / UWB", or whichever of the two the phone has. */
private fun nearFieldLabel(r: Radios): Int = when {
    r.nfc != null && r.hasUwb -> R.string.stealth_radio_nfc_uwb
    r.nfc != null -> R.string.stealth_radio_nfc
    else -> R.string.stealth_radio_uwb
}

/** The NFC screen, where phones also keep the UWB switch (or one level up); UWB's own screen on a phone without NFC. */
private fun Context.openNearFieldSettings(r: Radios) {
    if (r.nfc != null) openNfcSettings() else openUwbSettings()
}

/**
 * The NFC switch. Some phones (ColorOS, for one) open "Payment & passes" for ACTION_NFC_SETTINGS, with no
 * switch on it, so on Android 10+ the system NFC panel, which is just the switch, comes first.
 */
private fun Context.openNfcSettings() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        try {
            startActivity(Intent(Settings.Panel.ACTION_NFC).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (e: ActivityNotFoundException) {
            // No panel on this phone: fall back to the NFC settings screen.
        }
    }
    openSettings(Settings.ACTION_NFC_SETTINGS)
}

/** UWB has no public settings screen; try the one most phones have, then the wireless settings. */
private fun Context.openUwbSettings() {
    val tries = listOf("android.settings.UWB_SETTINGS", Settings.ACTION_WIRELESS_SETTINGS)
    for (action in tries) {
        try {
            startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (e: ActivityNotFoundException) {
            continue
        }
    }
    openSettings(Settings.ACTION_SETTINGS)
}

/** The names of the radios still transmitting, for the bar; empty when all are quiet. */
@Composable
private fun loudRadios(r: Radios): String = buildList {
    if (!r.airplane) add(stringResource(R.string.stealth_radio_airplane) + " " + stringResource(R.string.stealth_state_off))
    if (r.wifi) add(stringResource(R.string.stealth_radio_wifi))
    if (r.bluetooth) add(stringResource(R.string.stealth_radio_bluetooth))
    if (r.scanning && r.location) add(stringResource(R.string.stealth_radio_scanning))
    if (r.nfc == true) add(stringResource(R.string.stealth_radio_nfc))
}.joinToString(", ")

/** A thin bar over every tab while stealth mode is on, warning when the phone's radios still transmit. */
@Composable
fun StealthBar(onClick: () -> Unit) {
    val radios = rememberRadios()
    val colors = MaterialTheme.colorScheme
    Surface(
        color = if (radios.transmitting) colors.errorContainer else colors.secondaryContainer,
        contentColor = if (radios.transmitting) colors.onErrorContainer else colors.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(ImageVector.vectorResource(R.drawable.ic_stealth), contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.stealth_short), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            if (radios.transmitting) {
                Spacer(Modifier.width(10.dp))
                Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    stringResource(R.string.stealth_radios_on, loudRadios(radios)),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Turns stealth mode on or off and shows which of the phone's radios still transmit, each with a
 * shortcut to its settings, since an app cannot switch them off. The explanations live in Help.
 */
@Composable
fun StealthDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val current by Stealth.state.collectAsStateWithLifecycle()
    val radios = rememberRadios()
    var notice by remember { mutableStateOf(false) }
    if (notice) {
        StealthNoticeDialog(onDismiss)
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(ImageVector.vectorResource(R.drawable.ic_stealth), contentDescription = null) },
        title = {
            Text(
                stringResource(R.string.stealth_title) + " · " +
                    stringResource(if (current.on) R.string.stealth_on else R.string.stealth_off),
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Each row is red while that radio still gives the phone away, and ON means "transmits" in every
                // row: the airplane row shows ON while airplane mode is off.
                RadioRow(ImageVector.vectorResource(R.drawable.ic_airplane), R.string.stealth_radio_airplane, !radios.airplane, loud = !radios.airplane) { context.openSettings(Settings.ACTION_AIRPLANE_MODE_SETTINGS) }
                RadioRow(ImageVector.vectorResource(R.drawable.ic_wifi), R.string.stealth_radio_wifi, radios.wifi, loud = radios.wifi) { context.openSettings(Settings.ACTION_WIFI_SETTINGS) }
                RadioRow(ImageVector.vectorResource(R.drawable.ic_bluetooth), R.string.stealth_radio_bluetooth, radios.bluetooth, loud = radios.bluetooth) { context.openSettings(Settings.ACTION_BLUETOOTH_SETTINGS) }
                RadioRow(Icons.Filled.LocationOn, R.string.stealth_radio_location, radios.location, loud = false) { context.openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS) }
                if (radios.location) RadioRow(ImageVector.vectorResource(R.drawable.ic_scan), R.string.stealth_radio_scanning_short, radios.scanning, loud = radios.scanning) {
                    context.openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                }
                // NFC and UWB sit on the same settings screen (connection preferences), so they share a row.
                if (radios.nfc != null || radios.hasUwb) RadioRow(
                    ImageVector.vectorResource(R.drawable.ic_nfc), nearFieldLabel(radios), radios.nfc, loud = radios.nfc == true,
                ) { context.openNearFieldSettings(radios) }
            }
        },
        confirmButton = {
            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = {
                val turningOn = !current.on
                Stealth.set(context, current.copy(on = turningOn))
                // Once turned on, say that the phone's networks are the user's to switch, unless they asked not to.
                if (turningOn && Stealth.showNotice(context)) notice = true else onDismiss()
            }) { Text(stringResource(if (current.on) R.string.stealth_turn_off else R.string.stealth_turn_on)) }
        },
        dismissButton = { FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

@Composable
private fun RadioRow(icon: ImageVector, name: Int, on: Boolean?, loud: Boolean, onOpen: () -> Unit) {
    // The state first, in capitals and red while that radio gives the phone away; then a button as wide as its text
    // that opens the radio's settings.
    val color = if (loud) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // An antenna sending waves while this radio gives the phone away, a bare mast when it is quiet.
        Box(Modifier.size(20.dp)) {
            if (on != null) Icon(
                ImageVector.vectorResource(if (loud) R.drawable.ic_antenna_on else R.drawable.ic_antenna_quiet),
                contentDescription = null, tint = color, modifier = Modifier.size(20.dp),
            )
        }
        Text(
            when (on) {
                null -> ""
                true -> stringResource(R.string.stealth_state_on).uppercase()
                false -> stringResource(R.string.stealth_state_off).uppercase()
            },
            Modifier.width(40.dp),
            color = color,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelLarge,
        )
        FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onOpen, contentPadding = PaddingValues(horizontal = 12.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize), tint = if (loud) color else LocalContentColor.current)
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(name), maxLines = 1)
        }
    }
}

/**
 * Shown when stealth mode is turned on: Android lets no app switch airplane mode, Wi-Fi or Bluetooth,
 * so the user has to. Offers the Stealth quick settings tile, which on Android 13+ the app can ask the
 * system to add; before that it says how to add it by hand. "Don't show again" hides it for good.
 */
@Composable
private fun StealthNoticeDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var hide by remember { mutableStateOf(false) }
    fun close() {
        if (hide) Stealth.hideNotice(context)
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = ::close,
        icon = { Icon(ImageVector.vectorResource(R.drawable.ic_stealth), contentDescription = null) },
        title = { Text(stringResource(R.string.stealth_notice_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.stealth_notice_manual), style = MaterialTheme.typography.bodyMedium)
                IconLabelButton(R.drawable.ic_airplane, R.string.stealth_radio_airplane, Modifier.fillMaxWidth()) {
                    context.openSettings(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconLabelButton(R.drawable.ic_wifi, R.string.stealth_radio_wifi, Modifier.weight(1f)) {
                        context.openSettings(Settings.ACTION_WIFI_SETTINGS)
                    }
                    IconLabelButton(R.drawable.ic_bluetooth, R.string.stealth_radio_bluetooth, Modifier.weight(1f)) {
                        context.openSettings(Settings.ACTION_BLUETOOTH_SETTINGS)
                    }
                }
                val radios = rememberRadios()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconLabelButton(R.drawable.ic_scan, R.string.stealth_radio_scanning_short, Modifier.weight(1f)) {
                        context.openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                    }
                    if (radios.nfc != null || radios.hasUwb) IconLabelButton(R.drawable.ic_nfc, nearFieldLabel(radios), Modifier.weight(1f)) {
                        context.openNearFieldSettings(radios)
                    }
                }
                // Set apart from the radio buttons above: the tile is a different kind of action.
                Spacer(Modifier.height(12.dp))
                StealthTile()
                Row(Modifier.fillMaxWidth().clickable { hide = !hide }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = hide, onCheckedChange = { hide = it })
                    Text(stringResource(R.string.action_dont_show_again))
                }
            }
        },
        confirmButton = { FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = ::close) { Text(stringResource(R.string.action_ok)) } },
    )
}

/** The Quick Settings tile: a button that asks the system to add it; once it is there, a note, or nothing if not [noteWhenAdded]. */
@Composable
fun StealthTile(noteWhenAdded: Boolean = true) {
    val context = LocalContext.current
    var tileAdded by remember { mutableStateOf(Stealth.tileAdded(context)) }
    if (tileAdded) {
        if (noteWhenAdded) Text(stringResource(R.string.stealth_tile_added), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { requestStealthTile(context) { tileAdded = it } }, modifier = Modifier.fillMaxWidth()) {
            Icon(ImageVector.vectorResource(R.drawable.ic_stealth), null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.stealth_add_tile))
        }
    } else {
        Text(stringResource(R.string.stealth_notice_tile_manual), style = MaterialTheme.typography.bodySmall)
    }
}

/** Asks the system to add the Stealth tile (Android 13+); [onResult] gets whether it is now there. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun requestStealthTile(context: Context, onResult: (Boolean) -> Unit) {
    val manager = context.getSystemService(StatusBarManager::class.java) ?: return
    runCatching {
        manager.requestAddTileService(
            ComponentName(context, StealthTileService::class.java),
            context.getString(R.string.stealth_short),
            GraphicsIcon.createWithResource(context, R.drawable.ic_stealth),
            ContextCompat.getMainExecutor(context),
        ) { result ->
            val added = result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
            if (added) Stealth.setTileAdded(context, true)
            onResult(added)
        }
    }
}

/** A tonal button with an icon and a short label, for the shortcuts to the system settings. */
@Composable
private fun IconLabelButton(icon: Int, label: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onClick, modifier = modifier, contentPadding = PaddingValues(horizontal = 12.dp)) {
        Icon(ImageVector.vectorResource(icon), null, Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(stringResource(label), maxLines = 1)
    }
}

/** Stealth mode's card in Settings: on/off through the dialog in its header, and what it still allows. */
@Composable
fun StealthSettings(garminWatch: Boolean, onOpenStealth: () -> Unit) {
    val context = LocalContext.current
    val s by Stealth.state.collectAsStateWithLifecycle()
    // The main switch sits in the header; both ways go through the dialog, which shows what is blocked and the
    // phone's radios. Its options open once it is on; the quick-settings tile, a way to turn it on, stays.
    Section(
        stringResource(R.string.stealth_title), ImageVector.vectorResource(R.drawable.ic_stealth),
        trailing = { AppSwitch(checked = s.on, onCheckedChange = { onOpenStealth() }) },
    ) {
        if (s.on) {
            SwitchRow(stringResource(R.string.stealth_allow_gps), s.allowGps) { v -> Stealth.set(context, s.copy(allowGps = v)) }
            if (garminWatch) SwitchRow(stringResource(R.string.stealth_allow_watch), s.allowWatch) { v -> Stealth.set(context, s.copy(allowWatch = v)) }
            SwitchRow(stringResource(R.string.stealth_show_bar), s.showBar) { v -> Stealth.set(context, s.copy(showBar = v)) }
        }
        StealthTile(noteWhenAdded = false)
    }
}
