package pl.ballistics.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import pl.ballistics.app.R
import java.util.Locale
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Where the back camera points: [elevationDeg] above the horizon, and the phone's roll about that axis. */
private data class CameraAxis(val elevationDeg: Double, val rollDeg: Double)

private const val PREFS = "camera_angle"
private const val KEY_TILT_UPRIGHT = "tilt_upright_deg"
private const val KEY_TILT_SIDEWAYS = "tilt_sideways_deg"
private const val KEY_HIDE_HELP = "hide_calibration_help"
/** Starting zoom: on a phone with a telephoto lens the camera switches to it on its own. */
private const val START_ZOOM = 10f

/** Opens the camera to measure the shot angle; asks for the camera permission first. */
@Composable
fun ShotAngleButton(onAngle: (Double) -> Unit) {
    val context = LocalContext.current
    // Saveable, so the preview stays open when the screen turns between portrait and landscape.
    var open by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) open = true }
    IconButton(onClick = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            open = true
        } else {
            launcher.launch(Manifest.permission.CAMERA)
        }
    }) {
        Icon(ImageVector.vectorResource(R.drawable.ic_camera), stringResource(R.string.action_measure_angle))
    }
    if (open) ShotAngleCamera(onDismiss = { open = false }, onAngle = { onAngle(it); open = false })
}

/**
 * Full-screen camera preview with a crosshair. The angle is that of the camera's axis to the horizon,
 * from the gravity sensor, so it reads the same however the phone is turned. A two-aim calibration at
 * the same point (portrait upright then upside down, or landscape one way then the other) removes the
 * camera's tilt in the phone body for that orientation; it is kept on this phone only.
 */
@Composable
private fun ShotAngleCamera(onDismiss: () -> Unit, onAngle: (Double) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    // The camera's tilt in the body, seen holding the phone upright and turned sideways.
    var tiltUpright by remember { mutableDoubleStateOf(prefs.getFloat(KEY_TILT_UPRIGHT, 0f).toDouble()) }
    var tiltSideways by remember { mutableDoubleStateOf(prefs.getFloat(KEY_TILT_SIDEWAYS, 0f).toDouble()) }
    fun tiltAt(rollDeg: Double) = tiltUpright * cos(Math.toRadians(rollDeg)) + tiltSideways * sin(Math.toRadians(rollDeg))
    val axis by rememberCameraAxis()
    var camera by remember { mutableStateOf<Camera?>(null) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var firstAim by remember { mutableStateOf<CameraAxis?>(null) }
    var showHelp by remember { mutableStateOf(false) }
    val angle = axis?.let { it.elevationDeg + tiltAt(it.rollDeg) }

    DisposableEffect(Unit) {
        onDispose {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({ future.get().unbindAll() }, ContextCompat.getMainExecutor(context))
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black)) {
          Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        // A TextureView, which draws reliably inside a dialog window.
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        val future = ProcessCameraProvider.getInstance(ctx)
                        future.addListener({
                            val provider = future.get()
                            val preview = Preview.Builder().build().also { it.setSurfaceProvider(surfaceProvider) }
                            provider.unbindAll()
                            val cam = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview)
                            val start = minOf(START_ZOOM, cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f)
                            cam.cameraControl.setZoomRatio(start)
                            zoom = start
                            camera = cam
                        }, ContextCompat.getMainExecutor(ctx))
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            Canvas(Modifier.fillMaxSize()) {
                val c = center
                val red = Color(0xFFE53935)
                val gap = 6.dp.toPx()
                val arm = 40.dp.toPx()
                val w = 1.5.dp.toPx()
                drawLine(red, Offset(c.x - arm, c.y), Offset(c.x - gap, c.y), w)
                drawLine(red, Offset(c.x + gap, c.y), Offset(c.x + arm, c.y), w)
                drawLine(red, Offset(c.x, c.y - arm), Offset(c.x, c.y - gap), w)
                drawLine(red, Offset(c.x, c.y + gap), Offset(c.x, c.y + arm), w)
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).size(64.dp)
                    .background(Color(0x66000000), CircleShape),
            ) {
                Icon(Icons.Filled.Close, stringResource(R.string.action_cancel), tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(40.dp))
            }
          }

            Column(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    angle?.let { String.format(Locale.US, "%+.1f°", it) } ?: "—",
                    color = Color.White,
                    style = MaterialTheme.typography.displaySmall,
                )
                camera?.cameraInfo?.zoomState?.value?.let { z ->
                    if (z.maxZoomRatio > z.minZoomRatio) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Slider(
                                value = zoom,
                                onValueChange = { v -> zoom = v; camera?.cameraControl?.setZoomRatio(v) },
                                valueRange = z.minZoomRatio..z.maxZoomRatio,
                                modifier = Modifier.weight(1f),
                            )
                            Text(stringResource(R.string.camera_zoom, String.format(Locale.US, "%.1f", zoom)), color = Color.White)
                        }
                    }
                }
                // Calibrate on the left, the shutter in the middle under the thumb, help on the right.
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Column(Modifier.align(Alignment.CenterStart), horizontalAlignment = Alignment.CenterHorizontally) {
                        FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = {
                            val now = axis ?: return@FilledTonalButton
                            val first = firstAim
                            if (first == null) {
                                // The first aim is kept at once; the first time, how to go on is explained.
                                firstAim = now
                                if (!prefs.getBoolean(KEY_HIDE_HELP, false)) showHelp = true
                            } else {
                                // Same point, so the true angles are equal: e1 + tilt(r1) = e2 + tilt(r2). A portrait
                                // pair (upright, upside down) gives the upright tilt, a landscape pair the sideways one.
                                val c = cos(Math.toRadians(first.rollDeg)) - cos(Math.toRadians(now.rollDeg))
                                val sn = sin(Math.toRadians(first.rollDeg)) - sin(Math.toRadians(now.rollDeg))
                                val result = when {
                                    abs(c) >= 1.5 -> {
                                        tiltUpright = (now.elevationDeg - first.elevationDeg - tiltSideways * sn) / c
                                        prefs.edit().putFloat(KEY_TILT_UPRIGHT, tiltUpright.toFloat()).apply()
                                        context.getString(R.string.camera_calibrated_portrait, String.format(Locale.US, "%+.2f", tiltUpright))
                                    }
                                    abs(sn) >= 1.5 -> {
                                        tiltSideways = (now.elevationDeg - first.elevationDeg - tiltUpright * c) / sn
                                        prefs.edit().putFloat(KEY_TILT_SIDEWAYS, tiltSideways.toFloat()).apply()
                                        context.getString(R.string.camera_calibrated_landscape, String.format(Locale.US, "%+.2f", tiltSideways))
                                    }
                                    else -> context.getString(R.string.camera_calibrate_failed)
                                }
                                Toast.makeText(context, result, Toast.LENGTH_LONG).show()
                                firstAim = null
                            }
                        }) {
                            Text(stringResource(if (firstAim == null) R.string.action_calibrate else R.string.camera_calibrate_flip), color = Color.White)
                        }
                        if (firstAim != null) {
                            // Marks that the first of the two aims is kept.
                            Text(stringResource(R.string.camera_calibrate_first_kept), color = Color(0xFF81C784), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    ShutterButton(
                        enabled = angle != null,
                        description = stringResource(R.string.action_use_angle, angle?.let { String.format(Locale.US, "%.1f", it) } ?: "—"),
                        onClick = { angle?.let(onAngle) },
                        modifier = Modifier.align(Alignment.Center),
                    )
                    IconButton(onClick = { showHelp = true }, modifier = Modifier.align(Alignment.CenterEnd)) {
                        Icon(Icons.Filled.Info, stringResource(R.string.camera_calibration_title), tint = Color.White)
                    }
                }
            }
        }
        if (showHelp) CalibrationHelp(
            stringResource(
                R.string.camera_angle_calibration,
                String.format(Locale.US, "%+.2f", tiltUpright), String.format(Locale.US, "%+.2f", tiltSideways),
            ),
            prefs.getBoolean(KEY_HIDE_HELP, false),
        ) { hide ->
            prefs.edit().putBoolean(KEY_HIDE_HELP, hide).apply()
            showHelp = false
        }
    }
}

/** A round camera-style shutter: a white ring around a white disc. */
@Composable
private fun ShutterButton(enabled: Boolean, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val alpha = if (enabled) 1f else 0.4f
    Box(
        modifier.size(72.dp).clip(CircleShape)
            .border(4.dp, Color.White.copy(alpha = alpha), CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(56.dp).background(Color.White.copy(alpha = alpha), CircleShape))
    }
}

/**
 * How the two-aim calibration works and how accurate the angle is, with the current calibration and a
 * choice not to show it before calibrating again.
 */
@Composable
private fun CalibrationHelp(calibration: String, hidden: Boolean, onClose: (hide: Boolean) -> Unit) {
    var hide by remember { mutableStateOf(hidden) }
    AlertDialog(
        onDismissRequest = { onClose(hide) },
        title = { Text(stringResource(R.string.camera_calibration_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.camera_calibration_help))
                Text(stringResource(R.string.camera_angle_note))
                Text(calibration, style = MaterialTheme.typography.labelLarge)
                Row(Modifier.clickable { hide = !hide }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(hide, onCheckedChange = { hide = it })
                    Text(stringResource(R.string.action_dont_show_again))
                }
            }
        },
        confirmButton = { FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { onClose(hide) }) { Text(stringResource(R.string.action_close)) } },
    )
}

/** The back camera's axis from the gravity sensor (the accelerometer where there is none), smoothed over about half a second. */
@Composable
private fun rememberCameraAxis(): State<CameraAxis?> {
    val context = LocalContext.current
    val state = remember { mutableStateOf<CameraAxis?>(null) }
    DisposableEffect(Unit) {
        val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val g = DoubleArray(3)
        var first = true
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                for (k in 0..2) g[k] = if (first) event.values[k].toDouble() else g[k] + 0.1 * (event.values[k] - g[k])
                first = false
                val n = sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2])
                if (n < 1e-3) return
                // The reading points up; the back camera looks along the phone's −z axis.
                state.value = CameraAxis(
                    elevationDeg = Math.toDegrees(asin((-g[2] / n).coerceIn(-1.0, 1.0))),
                    rollDeg = Math.toDegrees(atan2(g[0], g[1])),
                )
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sensor?.let { sensors.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
        onDispose { sensors.unregisterListener(listener) }
    }
    return state
}
