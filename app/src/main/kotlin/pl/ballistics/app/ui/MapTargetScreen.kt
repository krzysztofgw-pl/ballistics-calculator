package pl.ballistics.app.ui

import pl.ballistics.app.data.label
import android.graphics.PointF
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import pl.ballistics.app.R
import pl.ballistics.app.data.Conditions
import pl.ballistics.app.data.GeoPoint
import pl.ballistics.app.data.LocalState
import pl.ballistics.app.data.MapGeometry
import pl.ballistics.app.data.MapLayer
import pl.ballistics.app.data.MapStyles
import pl.ballistics.app.data.OfflineMaps
import pl.ballistics.app.data.Stealth
import pl.ballistics.app.data.TerrainHeight
import pl.ballistics.app.data.UiSettings
import java.util.Locale
import kotlin.math.roundToInt

/** Which point a tap on the map puts down. */
private enum class Placing { SHOOTER, TARGET }

/** Where the shooter's point came from, shown beside the picker. */
private enum class ShooterFrom { GPS, HAND }

/**
 * Picks the target on a map, as a full screen of its own (a dialog window made panning stutter): the shooter's point (GPS, or put down by hand: long press anywhere, or
 * choose Shooter and tap), then the target with a tap. Below: azimuth from true north, distance along
 * the line of sight and, when both ground heights are known, the shot angle. Use fills them in;
 * New target also adds them to the range card as a new target. In stealth mode only tiles already cached are shown.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MapTargetScreen(
    ui: UiSettings,
    onUi: ((UiSettings) -> UiSettings) -> Unit,
    update: ((Conditions) -> Conditions) -> Unit,
    onSaveTarget: (String) -> Unit,
    /** Opens Offline maps; with a region id, on adding that region. */
    onOpenOffline: (String?) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val local = remember { LocalState(context) }
    remember {
        MapLibre.getInstance(context)
        // Stealth: cached tiles only. Otherwise MapLibre follows the network itself.
        MapLibre.setConnected(if (Stealth.blocksNetwork) false else null)
    }

    var shooter by remember { mutableStateOf(local.mapShooter) }
    var target by remember { mutableStateOf(local.mapTarget) }
    var shooterFrom by remember { mutableStateOf(ShooterFrom.HAND) }
    var gpsAccuracy by remember { mutableStateOf<Float?>(null) }
    var placing by remember { mutableStateOf(if (shooter == null) Placing.SHOOTER else Placing.TARGET) }
    var rise by remember { mutableStateOf<Double?>(null) }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    // Bumped as the camera moves; read only while drawing the markers, so panning recomposes nothing.
    val cameraTick = remember { mutableIntStateOf(0) }
    // Downloaded regions: drawn under the online tiles, or instead of them without a network.
    val offline by OfflineMaps.state.collectAsState()
    val online = remember { !Stealth.blocksNetwork && networkUp(context) }
    var viewCovered by remember { mutableStateOf(false) }
    var viewRegion by remember { mutableStateOf<String?>(null) }
    var attributions by remember { mutableStateOf<List<MapCredit>?>(null) }
    LaunchedEffect(Unit) { OfflineMaps.refresh() }

    fun putShooter(p: GeoPoint, from: ShooterFrom) {
        shooter = p
        shooterFrom = from
        local.mapShooter = p
        if (target == null) placing = Placing.TARGET
    }

    fun putTarget(p: GeoPoint) {
        target = p
        local.mapTarget = p
    }

    fun locate(move: Boolean) = scope.launch {
        val l = DeviceSensors.location(context)
        if (l == null) {
            Toast.makeText(context, context.getString(R.string.map_no_gps), Toast.LENGTH_SHORT).show()
            return@launch
        }
        gpsAccuracy = if (l.hasAccuracy()) l.accuracy else null
        val p = GeoPoint(l.latitude, l.longitude)
        putShooter(p, ShooterFrom.GPS)
        if (move) map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(p.latitude, p.longitude), 16.0))
    }

    // No point kept from before: start from GPS.
    LaunchedEffect(Unit) { if (shooter == null) locate(move = true) }

    // Ground heights of both points for the shot angle: online, or from a downloaded terrain pack.
    LaunchedEffect(shooter, target) {
        rise = null
        val s = shooter ?: return@LaunchedEffect
        val t = target ?: return@LaunchedEffect
        rise = runCatching {
            coroutineScope {
                val hs = async { TerrainHeight.lookup(s.latitude, s.longitude) }
                val ht = async { TerrainHeight.lookup(t.latitude, t.longitude) }
                ht.await().heightM - hs.await().heightM
            }
        }.getOrNull()
    }

    run {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    MapLibreView(
                        layer = ui.mapLayer,
                        start = target ?: shooter,
                        online = online,
                        offline = offline,
                        onMap = { m ->
                            map = m
                            m.addOnCameraMoveListener { cameraTick.intValue++ }
                            m.addOnCameraIdleListener {
                                cameraTick.intValue++
                                val c = m.cameraPosition.target ?: return@addOnCameraIdleListener
                                viewCovered = OfflineMaps.covered(c.latitude, c.longitude)
                                viewRegion = OfflineMaps.regionAt(c.latitude, c.longitude)?.id
                                if (viewCovered) OfflineMaps.markUsed(c.latitude, c.longitude)
                            }
                            m.addOnMapClickListener { ll ->
                                val p = GeoPoint(ll.latitude, ll.longitude)
                                if (placing == Placing.SHOOTER) putShooter(p, ShooterFrom.HAND) else putTarget(p)
                                true
                            }
                            m.addOnMapLongClickListener { ll ->
                                putShooter(GeoPoint(ll.latitude, ll.longitude), ShooterFrom.HAND)
                                true
                            }
                        },
                    )
                    MarkersOverlay(map, cameraTick, shooter, target)

                    Row(
                        Modifier.statusBarsPadding().padding(8.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalIconButton(onClick = onClose) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                        }
                        SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                            MapLayer.entries.forEachIndexed { i, layer ->
                                SegmentedButton(
                                    selected = ui.mapLayer == layer,
                                    onClick = { onUi { it.copy(mapLayer = layer) } },
                                    shape = SegmentedButtonDefaults.itemShape(i, MapLayer.entries.size),
                                    icon = {},
                                    colors = SegmentedButtonDefaults.colors(inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                ) { Text(stringResource(layer.label), maxLines = 1) }
                            }
                        }
                        // Offline maps; filled when a downloaded region covers the middle of the view.
                        FilledTonalIconButton(onClick = { onOpenOffline(if (viewCovered) null else viewRegion) }) {
                            Icon(
                                ImageVector.vectorResource(if (viewCovered) R.drawable.ic_offline_filled else R.drawable.ic_offline),
                                contentDescription = stringResource(R.string.offline_maps),
                            )
                        }
                    }
                    MapAttributionButton(
                        onClick = { attributions = mapAttributions(map) },
                        modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
                    )
                    // The credit sits left of the GPS button, so the button never moves between layers.
                    Row(
                        Modifier.align(Alignment.BottomEnd).padding(12.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // EOX asks for a credit in the lower right corner linking back to EOX::Maps; the full
                        // attribution with its links is behind the (i).
                        if (ui.mapLayer != MapLayer.MAP) {
                            val uri = LocalUriHandler.current
                            Text(
                                stringResource(R.string.map_attribution_eox),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier
                                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                                    .clickable { uri.openUri(EOX_MAPS_URL) }
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                        FilledTonalIconButton(onClick = { locate(move = true) }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.LocationOn, contentDescription = stringResource(R.string.map_shooter_gps))
                        }
                    }
                }

                attributions?.let { MapAttributionDialog(it, onDismiss = { attributions = null }) }

                // What a tap puts down, the figures, and the two actions.
                Column(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).navigationBarsPadding().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                            Placing.entries.forEachIndexed { i, p ->
                                SegmentedButton(
                                    selected = placing == p,
                                    onClick = { placing = p },
                                    shape = SegmentedButtonDefaults.itemShape(i, Placing.entries.size),
                                    icon = {
                                        if (p == Placing.TARGET) {
                                            Icon(ImageVector.vectorResource(R.drawable.ic_tab_target), contentDescription = null, modifier = Modifier.size(18.dp))
                                        } else {
                                            ShooterDot(Modifier.size(14.dp))
                                        }
                                    },
                                ) { Text(stringResource(if (p == Placing.SHOOTER) R.string.map_shooter else R.string.map_target), maxLines = 1) }
                            }
                        }
                        // The GPS fix's accuracy when the shooter came from GPS; nothing when put by hand.
                        if (shooter != null && shooterFrom == ShooterFrom.GPS) {
                            Spacer(Modifier.width(10.dp))
                            Text(
                                gpsAccuracy?.let { "GPS ±${it.roundToInt()} m" } ?: "GPS",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    val s = shooter
                    val t = target
                    val ground = if (s != null && t != null) MapGeometry.distanceM(s, t) else null
                    val bearing = if (s != null && t != null) MapGeometry.bearingDeg(s, t) else null
                    val angle = ground?.let { g -> rise?.let { MapGeometry.shotAngleDeg(g, it) } }
                    val range = ground?.let { g -> rise?.let { MapGeometry.slantM(g, it) } ?: g }
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ValuePill(stringResource(R.string.label_azimuth_short), bearing?.let { "${it.roundToInt().mod(360)}°" } ?: "–")
                        ValuePill(stringResource(R.string.map_distance), range?.let { "${it.roundToInt()} m" } ?: "–")
                        ValuePill(stringResource(R.string.map_shot_angle), angle?.let { String.format(Locale.US, "%+.1f°", it) } ?: "–")
                    }

                    fun apply() = update { c ->
                        var next = c.copy(azimuthDeg = bearing!!.roundToInt().mod(360).toString(), targetRangeM = range!!.roundToInt().toString())
                        if (angle != null) next = next.copy(lookAngleDeg = String.format(Locale.US, "%.1f", angle))
                        next
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val ready = bearing != null && range != null
                        FilledTonalButton(
                            shapes = ButtonDefaults.shapes(),
                            enabled = ready,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                apply()
                                onSaveTarget(context.getString(R.string.map_target_name, range!!.roundToInt(), bearing!!.roundToInt().mod(360)))
                                onClose()
                            },
                        ) { Text(stringResource(R.string.map_save_target), maxLines = 1) }
                        FilledTonalButton(
                            shapes = ButtonDefaults.shapes(),
                            enabled = ready,
                            modifier = Modifier.weight(1f),
                            onClick = { apply(); onClose() },
                        ) {
                            Text(stringResource(R.string.map_use), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** The MapLibre map, kept alive with the screen's lifecycle; its style follows [layer]. */
@Composable
private fun MapLibreView(layer: MapLayer, start: GeoPoint?, online: Boolean, offline: OfflineMaps.State, onMap: (MapLibreMap) -> Unit) {
    val context = LocalContext.current
    // TextureView, not the default SurfaceView: inside a dialog window the SurfaceView showed stale
    // frames while panning (the map jumped back and forth), and the markers drawn over it lagged.
    val mapView = remember {
        MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply { onCreate(null) }
    }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        mapView.getMapAsync { m ->
            m.uiSettings.isRotateGesturesEnabled = false
            m.uiSettings.isTiltGesturesEnabled = false
            // Our own (i) and dialog in the app's colours instead (MapAttribution.kt); MapLibre's
            // logo is not required by its licence, its name stays in the dialog.
            m.uiSettings.isAttributionEnabled = false
            m.uiSettings.isLogoEnabled = false
            m.cameraPosition = CameraPosition.Builder()
                .target(start?.let { LatLng(it.latitude, it.longitude) } ?: LatLng(52.0, 19.4))
                .zoom(if (start != null) 15.0 else 5.5)
                .build()
            map = m
            onMap(m)
        }
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }
    // Restyled only when the set of installed packs changes, not on download progress.
    val photo = OfflineMaps.installed(OfflineMaps.Layer.PHOTO)
    val vector = OfflineMaps.installed(OfflineMaps.Layer.MAP)
    LaunchedEffect(map, layer, photo, vector) {
        val m = map ?: return@LaunchedEffect
        val style = when (layer) {
            MapLayer.PHOTO -> Style.Builder().fromJson(MapStyles.imagery(hybrid = false, online = online, photoPacks = photo))
            MapLayer.HYBRID -> Style.Builder().fromJson(MapStyles.imagery(hybrid = true, online = online, photoPacks = photo, mapPacks = vector))
            MapLayer.MAP ->
                if (!online && vector.isNotEmpty()) Style.Builder().fromJson(MapStyles.offlineMap(vector))
                else Style.Builder().fromUri(MapStyles.MAP_STYLE_URL)
        }
        m.setStyle(style)
    }
    AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
}

/** The shooter (white ring), the target (red cross) and the dashed line between them, over the map. */
@Composable
private fun MarkersOverlay(map: MapLibreMap?, cameraTick: State<Int>, shooter: GeoPoint?, target: GeoPoint?) {
    val density = LocalDensity.current
    val label = MaterialTheme.colorScheme.onSurface
    val labelBack = MaterialTheme.colorScheme.surfaceContainerHigh
    Canvas(Modifier.fillMaxSize()) {
        cameraTick.value // read here so a camera move only redraws
        val m = map ?: return@Canvas
        fun at(p: GeoPoint): Offset = m.projection.toScreenLocation(LatLng(p.latitude, p.longitude)).let { pt: PointF -> Offset(pt.x, pt.y) }
        val s = shooter?.let(::at)
        val t = target?.let(::at)
        val line = Color(0xFFFFB74D)
        if (s != null && t != null) {
            drawLine(Color.Black.copy(alpha = 0.5f), s, t, strokeWidth = 5.dp.toPx())
            drawLine(line, s, t, strokeWidth = 3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())))
            // Ground distance at the middle of the line.
            val metres = MapGeometry.distanceM(shooter, target).roundToInt()
            val mid = Offset((s.x + t.x) / 2, (s.y + t.y) / 2)
            val paint = android.graphics.Paint().apply {
                isAntiAlias = true
                textSize = with(density) { 13.dp.toPx() }
                color = label.toArgb()
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                textAlign = android.graphics.Paint.Align.CENTER
            }
            val text = "$metres m"
            val w = paint.measureText(text) / 2 + 8.dp.toPx()
            val h = 12.dp.toPx()
            drawRoundRect(labelBack, Offset(mid.x + 14.dp.toPx() - w, mid.y - h), androidx.compose.ui.geometry.Size(2 * w, 2 * h), androidx.compose.ui.geometry.CornerRadius(h))
            drawContext.canvas.nativeCanvas.drawText(text, mid.x + 14.dp.toPx(), mid.y + paint.textSize / 3, paint)
        }
        if (s != null) {
            drawCircle(Color.Black.copy(alpha = 0.5f), 13.dp.toPx(), s, style = Stroke(5.dp.toPx()))
            drawCircle(Color.White, 12.dp.toPx(), s, style = Stroke(3.dp.toPx()))
            drawCircle(Color.White, 3.dp.toPx(), s)
        }
        if (t != null) {
            val r = 11.dp.toPx()
            for (k in listOf(Color.Black.copy(alpha = 0.5f) to 6.dp.toPx(), Color(0xFFFF5252) to 4.dp.toPx())) {
                drawLine(k.first, Offset(t.x - r, t.y - r), Offset(t.x + r, t.y + r), strokeWidth = k.second)
                drawLine(k.first, Offset(t.x - r, t.y + r), Offset(t.x + r, t.y - r), strokeWidth = k.second)
            }
        }
    }
}

/** The shooter's mark as on the map, for the picker. */
@Composable
private fun ShooterDot(modifier: Modifier) {
    val color = MaterialTheme.colorScheme.onSurface
    Canvas(modifier) {
        drawCircle(color, size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
        drawCircle(color, 2.dp.toPx())
    }
}

/** A network that reaches the internet; without one the map uses the downloaded regions. */
private fun networkUp(context: android.content.Context): Boolean {
    val cm = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return true
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

/** Where the EOX credit on the map links to, as EOX asks. */
private const val EOX_MAPS_URL = "https://maps.eox.at"
