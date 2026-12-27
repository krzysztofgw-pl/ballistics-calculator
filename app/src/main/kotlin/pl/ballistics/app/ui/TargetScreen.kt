package pl.ballistics.app.ui

import pl.ballistics.core.TargetAnalysis
import pl.ballistics.core.TargetInputs
import pl.ballistics.core.AzimuthRow
import pl.ballistics.core.Lead
import pl.ballistics.core.lead
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import pl.ballistics.app.R
import pl.ballistics.app.reticle.familyRes
import pl.ballistics.app.reticle.nameRes
import pl.ballistics.app.RefreshState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import pl.ballistics.app.CalcResult
import pl.ballistics.app.data.AmmoProfile
import pl.ballistics.app.data.AngularUnit
import pl.ballistics.app.data.ChartKind
import pl.ballistics.app.data.TargetShape
import pl.ballistics.app.data.Conditions
import pl.ballistics.app.data.Correction
import pl.ballistics.app.data.DEFAULT_DIOPTER_CLICK_RAD
import pl.ballistics.app.data.FocalPlane
import pl.ballistics.app.data.SightType
import pl.ballistics.app.data.UiSettings
import pl.ballistics.app.data.DiopterGeometry
import pl.ballistics.app.data.WeaponProfile
import pl.ballistics.app.toNumber
import pl.ballistics.core.Mark
import pl.ballistics.core.Reticle
import pl.ballistics.core.Reticles
import pl.ballistics.core.Weight
import pl.ballistics.core.TrajectoryPoint
import pl.ballistics.core.Units
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The shot at [distance]; [point] is null when the bullet does not get there. */
/** [charts] are the charts [analysis] has the sweeps for. */
private data class Solved(
    val distance: Double,
    val point: TrajectoryPoint?,
    val lead: Lead?,
    val analysis: TargetAnalysis?,
    val charts: Set<ChartKind> = emptySet(),
)

/** Where the bullet lands, in reticle units: hold this point on the target. */
private data class Hold(val point: TrajectoryPoint, val x: Double, val y: Double)

@Composable
fun TargetScreen(
    result: CalcResult?,
    conditions: Conditions,
    ui: UiSettings,
    update: ((Conditions) -> Conditions) -> Unit,
    onSaveAmmo: (AmmoProfile) -> Unit,
    onAddAmmoCopy: (from: AmmoProfile, copy: AmmoProfile) -> Unit,
    refresh: RefreshState,
    onRefresh: () -> Unit,
    onUndoRefresh: () -> Unit,
    /** The last refresh already lit up; a newer one lights the changed values once (Settings → Display). */
    highlighted: Int,
    onHighlighted: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Diopter sizes being tried beside the sight picture for this rifle (not saved into it), or null for its own. */
    sightTrial: DiopterGeometry? = null,
    onTrySight: (DiopterGeometry) -> Unit = {},
) {
    if (result !is CalcResult.Ok) {
        TableScreen(result, modifier = modifier)
        return
    }
    val weapon = result.weapon
    // What the diopter looks like: the rifle's own sizes, or those tried with the sliders (its tunnel always the rifle's).
    val sightGeometry = sightTrial?.copy(tunnelThreadMm = weapon.diopterGeometry.tunnelThreadMm) ?: weapon.diopterGeometry
    // A diopter has no reticle: the screen shows the ISSF target face instead. Red dots and holographic sights
    // show their mark at 1×, with no magnification to set.
    val sight = weapon.sightType
    val diopter = sight == SightType.DIOPTER
    // A holographic sight looks through a rectangular window (Krzysiek), about 4:3 like EOTech's.
    val holoWindow = sight == SightType.HOLOGRAPHIC
    val scope = sight == SightType.SCOPE
    val own = if (diopter) Reticles.none else Reticles.byId(weapon.reticleId)
    var previewId by remember(weapon.id) { mutableStateOf(own.id) }
    // The rifle's own reticle is drawn with its scope's scale step; a previewed one as designed.
    val graduation = weapon.reticleGraduation.toNumber()?.takeIf { previewId == own.id }
    val reticle = remember(previewId, graduation, diopter) { if (diopter) Reticles.none else Reticles.byId(previewId, graduation) }
    val sfp = scope && weapon.focalPlane == FocalPlane.SFP
    // A red dot or holographic sight is 1×; the slider goes to 3× as with a flip-over magnifier, which magnifies the
    // mark too, so it behaves like a first focal plane scope.
    val maxMag = if (!scope) 3.0 else weapon.maxMagnification.toNumber()?.takeIf { it > 1 } ?: 25.0
    val minMag = if (!scope) 1.0 else weapon.minMagnification.toNumber()?.takeIf { it > 0 && it < maxMag } ?: 1.0
    val calMag = weapon.calibratedMagnification.toNumber()?.takeIf { it > 0 } ?: maxMag
    // Start where the reticle reads true and looks as designed: SFP at its calibrated power, FFP at full power.
    val startMag = if (sfp) calMag.coerceIn(minMag, maxMag) else if (!scope) 1.0 else maxMag
    var magnification by remember(weapon.id, sfp, startMag, minMag) { mutableFloatStateOf(startMag.toFloat()) }
    var unlocked by remember(weapon.id) { mutableStateOf(false) }
    // Turrets turned by hand stay where they are, at any distance, until reset to the computed corrections.
    var manualUp by remember(weapon.id) { mutableStateOf<Double?>(null) }
    var manualRight by remember(weapon.id) { mutableStateOf<Double?>(null) }
    // Unlocked, the zoom goes past the scope's range: down to 1× and up to twice its top power.
    val range = if (unlocked) minOf(1.0, minMag).toFloat()..(maxMag * 2).toFloat() else minMag.toFloat()..maxMag.toFloat()
    val currentRange by rememberUpdatedState(range)

    val solution = result.solution
    val points = solution.points.filter { it.rangeM > 0 }
    val maxDistance = points.lastOrNull()?.rangeM ?: 1000.0
    // While the slider is dragged the distance lives here and is saved when the finger lifts.
    var dragged by remember { mutableStateOf<Float?>(null) }
    val distance = dragged?.roundToInt()?.toDouble()
        ?: conditions.targetRangeM.toNumber()?.takeIf { it > 0 }
        ?: points.getOrNull(points.size / 2)?.rangeM ?: 0.0
    fun setDistance(m: Double) = update { it.copy(targetRangeM = m.coerceIn(1.0, maxDistance).roundToInt().toString()) }
    // A diopter has no moving target yet: its row holds the distance instead.
    val targetSpeed = conditions.targetSpeedMps.toNumber()?.takeIf { it > 0 && conditions.targetMoving && !diopter }
    val targetDirection = conditions.targetDirectionDeg.toNumber() ?: 90.0

    // Only the charts of open cards are worked out; opening a card brings its charts in.
    val cardOf = mapOf(
        ChartKind.BRACKET_DIRECTION to stringResource(R.string.section_wind_bracket),
        ChartKind.RANGE_ERROR to stringResource(R.string.section_range_error),
        ChartKind.HIT_RANGE to stringResource(R.string.section_hit_probability),
    )
    val chartsCard = stringResource(R.string.section_charts)
    val computedCharts = ui.charts.filter { OpenCards.isOpen(cardOf[it] ?: chartsCard) }.toSet()
    val inputs = TargetInputs(
        windMinMps = conditions.windMinMps.toNumber()?.takeIf { it >= 0 },
        windMaxMps = conditions.windMaxMps.toNumber()?.takeIf { it >= 0 },
        widthM = (conditions.targetWidthCm.toNumber()?.takeIf { it > 0 } ?: 50.0) / 100,
        heightM = (
            (if (conditions.targetShape == TargetShape.CIRCLE) conditions.targetWidthCm else conditions.targetHeightCm)
                .toNumber()?.takeIf { it > 0 } ?: 50.0
            ) / 100,
        shape = conditions.targetShape,
        velocitySdMps = result.ammo.velocitySd.toNumber()?.takeIf { it >= 0 } ?: TargetInputs.DEFAULT_VELOCITY_SD,
        windSdMps = conditions.windUncertaintyMps.toNumber()?.takeIf { it >= 0 } ?: 1.0,
        rangeSdM = conditions.rangeUncertaintyM.toNumber()?.takeIf { it >= 0 } ?: 5.0,
        groupRad = (weapon.groupMoa.toNumber()?.takeIf { it > 0 } ?: TargetInputs.DEFAULT_GROUP_MOA) * Units.MOA,
        charts = computedCharts,
        chartsToM = maxDistance,
        openingM = conditions.openingDistanceM.toNumber()?.takeIf { it > 0 },
    )
    // The distance is solved on its own first; the sweeps for the charts and tools follow once it settles,
    // and until then the previous ones stay on screen.
    val solved by produceState<Solved?>(null, result, distance, targetSpeed, targetDirection, inputs) {
        val (point, lead) = withContext(Dispatchers.Default) {
            runCatching {
                val p = result.setup.pointAt(distance, solution.zeroElevationRad)
                p to targetSpeed?.let { result.setup.lead(distance, solution.zeroElevationRad, it, targetDirection) }
            }.getOrDefault(null to null)
        }
        // The previous sweeps stay until the new ones are ready, so the cards below keep their height.
        val before = value
        value = Solved(distance, point, lead, before?.analysis, before?.charts.orEmpty())
        if (point != null) {
            // The pause lets a dragged distance settle; a card opened at the same distance gets its charts at once.
            if (before?.analysis == null || before.distance != distance) delay(300)
            value = Solved(distance, point, lead, withContext(Dispatchers.Default) {
                runCatching { TargetAnalysis.of(result.setup, solution.zeroElevationRad, distance, inputs) }.getOrNull()
            }, inputs.charts)
        }
    }
    // The last solved distance stays on screen until the next one is ready (dragging, arrows or typing), so the
    // turrets, hold lines and cards never vanish for a moment and the screen never jumps.
    val current = solved
    val analysis = current?.analysis
    val outOfReach = current != null && current.point == null
    // Charts of a card just opened, still being worked out: they hold their place so the card opens in one go.
    val pendingCharts = computedCharts - current?.charts.orEmpty()
    val selected = points.find { abs(it.rangeM - distance) < 1e-6 } ?: current?.point

    // In an SFP scope the reticle's angular size scales with calibrated / current magnification.
    // In an FFP scope reticle and target scale together, so only the field of view changes.
    val scale = if (sfp) magnification / calMag else 1.0
    // A red dot's or holographic sight's mark is drawn for 1×; the magnifier enlarges it with the target.
    val field = if (sfp) reticle.extent else if (!scope) reticle.extent / magnification else reticle.extent * maxMag / magnification
    // Turret corrections for the chosen distance, in whole clicks of the turret unit, after the turret correction.
    val turret = result.turretUnit
    val elevationTurret = result.elevationTurret
    val windageTurret = result.windageTurret
    val upDial = elevationTurret.dial(-(selected?.dropRad ?: 0.0))
    val rightDial = windageTurret.dial(-(selected?.windageRad ?: 0.0))
    // What is dialed moves every hold point by the same amount: the angle the turret really moves.
    // A red dot or holographic sight is held, never dialed: its turrets are for zeroing only (Krzysiek).
    val correction = when {
        diopter -> Correction.defaultFor(Correction.DIOPTER_KEY)
        sight.collimator -> Correction()
        else -> ui.correction(Reticles.designKey(reticle))
    }
    // The ISSF target the diopter view shows: the one for the distance unless picked by hand.
    var pickedFace by remember(weapon.id) { mutableStateOf<IssfTarget?>(null) }
    val face = pickedFace ?: IssfTarget.nearest(distance)
    // A diopter hold shown as the black off centre in the ring, or the ring on the black off centre in the rear aperture.
    var holdInPeep by rememberSaveable { mutableStateOf(false) }
    // What the turrets are set to: the computed figure on a dialed axis, zero on a held one, unless turned by hand.
    val setUp = manualUp ?: if (correction.dialElevation) upDial else 0.0
    val setRight = manualRight ?: if (correction.dialWindage) rightDial else 0.0
    val dialX = -windageTurret.angle(setRight) / reticle.unit.radians * scale
    val dialY = -elevationTurret.angle(setUp) / reticle.unit.radians * scale
    val holds = (points + listOfNotNull(selected?.takeIf { it !in points })).map { p ->
        Hold(p, p.windageRad / reticle.unit.radians * scale - dialX, p.dropRad / reticle.unit.radians * scale - dialY)
    }
    // A moving target sits on the mark that is the lead away from the impact, against its motion.
    val leadHold = current?.lead?.let { l ->
        Hold(
            l.point,
            (l.point.windageRad - l.leadRad) / reticle.unit.radians * scale - dialX,
            l.point.dropRad / reticle.unit.radians * scale - dialY,
        )
    }

    // The lightest and strongest forecast wind are marks to hold beside the aim point, dialed or held, after the turret
    // (Settings > Display can hide them).
    val gusts = analysis?.bracket?.takeIf { ui.windBracketOnLens && selected != null }?.let { b ->
        listOf(b.minMps to b.minRad, b.maxMps to b.maxRad)
            .filter { !it.second.isNaN() }
            .distinctBy { it.first }
            .map { (mps, rad) -> Gust(-rad / reticle.unit.radians * scale - dialX, mps.fmt(if (mps % 1.0 == 0.0) 0 else 1)) }
    }.orEmpty()

    // The wind as a flag in the field of view: speed and side from Conditions, the forecast's range under it.
    // Off in Settings > Display "Wind flag".
    val flag = if (!ui.windFlagOnLens) null else result.setup.conditions.winds.firstOrNull().let { w ->
        fun one(v: Double) = if (v % 1.0 == 0.0) v.fmt(0) else v.fmt(1)
        val lo = conditions.windMinMps.toNumber()?.takeIf { it >= 0 }
        val hi = conditions.windMaxMps.toNumber()?.takeIf { it >= 0 }
        val speed = w?.speedMps ?: 0.0
        WindFlag(
            speedMps = speed,
            fromRad = w?.fromRad ?: 0.0,
            label = "${one(speed)} m/s",
            range = if (lo != null || hi != null) "${one(lo ?: speed)}–${one(hi ?: speed)} m/s" else null,
        )
    }

    // After a refresh the values it changed light up for a moment: the wind flag, the turrets and the holds.
    val glow = remember { Animatable(0f) }
    LaunchedEffect(refresh.count) {
        if (refresh.count > highlighted) {
            onHighlighted(refresh.count)
            if (ui.highlightRefreshed) {
                glow.snapTo(1f)
                delay(400)
                glow.animateTo(0f, tween(900))
            }
        }
    }
    val glowColor = MaterialTheme.colorScheme.primary

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        @Composable fun distanceField() = NumberField(
            stringResource(R.string.label_target_distance),
            distance.roundToInt().toString(),
            "m",
            Modifier.width(FIELD_WIDTH),
        ) { v ->
            if ((v.toNumber() ?: 0.0) > 0) update { it.copy(targetRangeM = v) }
        }
        // A diopter shoots set ISSF distances: the target is picked at the very top and brings its distance along
        // (Krzysiek); the typed distance takes the moving target's row below.
        if (diopter) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.label_issf_target), Modifier.weight(1f))
            ConnectedOptions(IssfTarget.entries, face, { stringResource(it.label) }) { t ->
                pickedFace = t
                setDistance(t.distanceM)
            }
        } else
        // The typed distance and the slider share one row; the arrows step a metre either way.
        Row(verticalAlignment = Alignment.CenterVertically) {
            distanceField()
            IconButton(onClick = { setDistance(distance - 1) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.action_closer))
            }
            Slider(
                value = distance.toFloat().coerceIn(1f, maxDistance.toFloat()),
                onValueChange = { dragged = it },
                onValueChangeFinished = { dragged?.let { setDistance(it.toDouble()) }; dragged = null },
                valueRange = 1f..maxDistance.toFloat(),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { setDistance(distance + 1) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.action_farther))
            }
            // A moving target is switched on by the bullseye with speed lines; its speed, course and hold appear when on.
            FilledTonalIconToggleButton(
                checked = conditions.targetMoving,
                onCheckedChange = { v -> update { it.copy(targetMoving = v) } },
            ) {
                Icon(painterResource(R.drawable.ic_moving_target), stringResource(R.string.label_moving_target))
            }
        }

        if (selected == null) {
            if (outOfReach) {
                Text(stringResource(R.string.target_out_of_reach, distance.roundToInt()), color = MaterialTheme.colorScheme.error)
            } else {
                CircularProgressIndicator(Modifier.size(24.dp))
            }
        }

        // The advice sits in the corners the round lens leaves free, so the reticle stays in view.
        val advice = selected?.let { p ->
            val h = holds.first { it.point == p }
            val up = stringResource(if (upDial >= 0) R.string.up else R.string.down)
            val right = stringResource(if (rightDial >= 0) R.string.right else R.string.left)
            val vertical = stringResource(if (h.y <= 0) R.string.below_center else R.string.above_center)
            val horizontal = stringResource(if (h.x >= 0) R.string.right else R.string.left)
            // Each axis: dial whole clicks or hold on the reticle; what the clicks leave over is under half a click.
            val elevation = if (correction.dialElevation && manualUp == null) {
                stringResource(R.string.advice_dial, up, upDial.dialFmt(elevationTurret.click), turret.label)
            } else {
                stringResource(R.string.advice_hold, h.y.holdFmt(), reticle.unit.label, vertical)
            }
            val windage = if (correction.dialWindage && manualRight == null) {
                stringResource(R.string.advice_dial, right, rightDial.dialFmt(windageTurret.click), turret.label)
            } else {
                stringResource(R.string.advice_hold, h.x.holdFmt(), reticle.unit.label, horizontal)
            }
            // On a moving target the dialed elevation stands; only the lead is held, sideways.
            val moving = leadHold?.let { m ->
                val l = current?.lead ?: return@let null
                val parts = listOfNotNull(
                    if (correction.dialElevation && manualUp == null) null else stringResource(
                        R.string.hold_part, m.y.holdFmt(), reticle.unit.label,
                        stringResource(if (m.y <= 0) R.string.below_center else R.string.above_center),
                    ),
                    stringResource(
                        R.string.hold_part, m.x.holdFmt(), reticle.unit.label,
                        stringResource(if (m.x >= 0) R.string.right else R.string.left),
                    ),
                )
                stringResource(
                    R.string.moving_hold, parts.joinToString(", "),
                    stringResource(if (l.leadM >= 0) R.string.right else R.string.left), abs(l.leadM).fmt(2),
                )
            }
            // Holding with a scope: what to dial instead. A diopter turned by hand gets no such line, its turret reset
            // button goes back to the calculated clicks (Krzysiek).
            val orDial = if (!diopter && !sight.collimator && !correction.dialElevation && !correction.dialWindage &&
                manualUp == null && manualRight == null) {
                stringResource(R.string.or_dial, up, upDial.dialFmt(elevationTurret.click), right, rightDial.dialFmt(windageTurret.click), turret.label)
            } else null
            Advice(elevation, windage, moving, orDial, abs(h.x) > reticle.extent || abs(h.y) > reticle.extent * (if (holoWindow) HOLO_WINDOW_ASPECT else 1.0))
        }

        val leadText = advice?.moving?.takeIf { conditions.targetMoving && !diopter }
            ?.let { stringResource(R.string.label_block_advice, stringResource(R.string.label_moving), it) }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
        val outerWidth = maxWidth
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // The row stays in place with the moving target off (speed greyed out), so the lens never jumps.
        // A tap on the greyed field turns the moving target on and puts the cursor in it.
        val speedFocus = remember { FocusRequester() }
        var focusSpeed by remember { mutableStateOf(false) }
        LaunchedEffect(conditions.targetMoving, focusSpeed) {
            if (conditions.targetMoving && focusSpeed) {
                speedFocus.requestFocus()
                focusSpeed = false
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
        if (diopter) distanceField() else Box {
            NumberField(
                // Off, it reads 0 m/s; the typed speed is kept for when the moving target is turned back on.
                stringResource(R.string.label_target_speed),
                if (conditions.targetMoving) conditions.targetSpeedMps else "0",
                "m/s",
                Modifier.width(FIELD_WIDTH).focusRequester(speedFocus),
                optional = true,
                enabled = conditions.targetMoving,
            ) { v ->
                if (v.toNumber() != null) update { it.copy(targetSpeedMps = v) }
            }
            if (!conditions.targetMoving) {
                Box(
                    Modifier.matchParentSize().clickable(onClickLabel = stringResource(R.string.label_target_speed)) {
                        update { it.copy(targetMoving = true) }
                        focusSpeed = true
                    },
                )
            }
        }
        // When the conditions were last refreshed, in the free space beside the speed; with a moving target
        // its course dial takes the right, so the chip stays next to the field.
        Spacer(if (conditions.targetMoving && !diopter) Modifier.width(8.dp) else Modifier.weight(1f))
        RefreshChip(refresh, conditions, ui.refreshMaxAgeHours, onRefresh, onUndoRefresh)
        }

        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(if (holoWindow) (1 / HOLO_WINDOW_ASPECT).toFloat() else 1f)) {
            if (diopter) {
                // With the black centred in the front ring the shot lands where the trajectory and the clicks put it
                // (MRAD × m = mm); the picture shows the black held that far off centre instead, which brings it home.
                val aim = holds.firstOrNull { it.point == selected }
                // What a slider in the geometry bubble shows while a finger is on it, before it is saved.
                var geometryPreview by remember { mutableStateOf<DiopterGeometry?>(null) }
                SightPictureView(
                    target = face,
                    geometry = geometryPreview ?: sightGeometry,
                    distanceM = distance,
                    shot = aim?.let { FaceShot(it.x * distance, it.y * distance) },
                    flag = flag,
                    glow = glow.value,
                    glowColor = glowColor,
                    inPeep = holdInPeep,
                    modifier = Modifier.fillMaxSize().padding(top = TURRET_BAND, end = TURRET_BAND),
                )
                // The sight's geometry, in a panel under the picture so its effect shows as it moves; its button sits in the
                // free bottom right corner under the windage drum (Krzysiek's pick), the reset button above it.
                var geometryOpen by remember { mutableStateOf(false) }
                FilledTonalIconButton(
                    onClick = { geometryOpen = true },
                    modifier = Modifier.align(Alignment.BottomEnd).size(TURRET_DEPTH),
                ) { Icon(Icons.Filled.Edit, stringResource(R.string.action_sight_geometry)) }
                if (geometryOpen) DiopterGeometryBubble(weapon, sightGeometry, onTrySight, { geometryPreview = it }) { geometryOpen = false; geometryPreview = null }
            } else ReticleView(
                reticle, holds, selected, leadHold, leadText, gusts, flag, field, glow.value, glowColor, holoWindow,
                // The lens keeps clear of the turrets: they stand above it and to its right, as on the scope. A red dot or
                // holo has none, so its window takes the whole width (Krzysiek).
                Modifier.fillMaxSize().then(if (sight.collimator) Modifier else Modifier.padding(top = TURRET_BAND, end = TURRET_BAND)).pointerInput(weapon.id) {
                    // Two-finger pinch only, so a one-finger drag still scrolls the screen.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.count { it.pressed } >= 2) {
                                val zoom = event.calculateZoom()
                                if (zoom != 1f) {
                                    magnification = (magnification * zoom).coerceIn(currentRange)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
            )
            advice?.takeIf { !sight.collimator }?.let { a ->
                // Both turrets, set as the settings say (computed figure dialed, or zero to hold); dragging a drum turns it.
                // Both are the same thickness and the same gap from the lens, centred on it.
                TurretView(
                    vertical = false,
                    value = setUp,
                    step = elevationTurret.click ?: (1.0 / 10),
                    figure = (if (setUp < 0) "↓" else "") + setUp.dialFmt(elevationTurret.click),
                    positiveLetter = "← " + stringResource(R.string.up_short),
                    negativeLetter = stringResource(R.string.down_short) + " →",
                    description = stringResource(R.string.turret_elevation, a.elevation),
                    onChange = { manualUp = it },
                    // On a diopter the turrets stand on its square body, without the gap.
                    modifier = Modifier.align(Alignment.TopCenter).offset(x = -TURRET_BAND / 2, y = if (diopter) TURRET_BAND - TURRET_DEPTH else 0.dp).size(TURRET_LENGTH, TURRET_DEPTH)
                        .refreshGlow(glow.value, glowColor),
                )
                val side = stringResource(if (setRight >= 0) R.string.right_short else R.string.left_short)
                TurretView(
                    vertical = true,
                    value = setRight,
                    step = windageTurret.click ?: (1.0 / 10),
                    figure = if (abs(setRight) < 1e-9) "0" else side + setRight.dialFmt(windageTurret.click),
                    positiveLetter = stringResource(R.string.right_short) + " ↑",
                    negativeLetter = stringResource(R.string.left_short) + " ↓",
                    description = stringResource(R.string.turret_windage, a.windage),
                    onChange = { manualRight = it },
                    modifier = Modifier.align(Alignment.CenterEnd).offset(x = if (diopter) TURRET_DEPTH - TURRET_BAND else 0.dp, y = TURRET_BAND / 2).size(TURRET_DEPTH, TURRET_LENGTH)
                        .refreshGlow(glow.value, glowColor),
                )
                // Turned by hand: a round button in the free bottom right corner puts both back to the computed corrections
                // (the top right corner holds the moving target's course).
                if (manualUp != null || manualRight != null) {
                    FilledTonalIconButton(
                        onClick = { manualUp = null; manualRight = null },
                        modifier = Modifier.align(Alignment.BottomEnd).offset(y = if (diopter) -(TURRET_DEPTH + 6.dp) else 0.dp).size(TURRET_DEPTH),
                    ) {
                        Icon(Icons.Default.Refresh, stringResource(R.string.action_reset_turrets))
                    }
                }
            }
        }
        }
        // The course is set on a small dial above the lens, right of the elevation turret: up is away from the shooter,
        // right is to the right. It spans the speed row and the turret band, clear of the lens.
        if (conditions.targetMoving && !diopter) {
            val free = (outerWidth + TURRET_BAND) / 2 - TURRET_LENGTH / 2 - 8.dp
            val course = minOf(free, 128.dp)
            // Light with a dark blue arrow; in the dark theme the dark face of the Conditions wind dial with toned-down
            // ticks, so it sits with the lens and does not glow, and the lead dot's blue for the arrow.
            val scope = scopeColors()
            val app = MaterialTheme.colorScheme
            MaterialTheme(
                colorScheme = scope.compass ?: app.copy(
                    surfaceVariant = app.surfaceContainer,
                    outline = app.outlineVariant,
                    onSurfaceVariant = app.outline,
                    onSurface = app.onSurfaceVariant,
                    primary = scope.courseArrow,
                ),
            ) {
                CompassDial(
                    markers = listOf(DialMarker(targetDirection, DialArrow.OUTWARD, scope.courseArrow, true)),
                    onChange = { v -> update { it.copy(targetDirectionDeg = v.roundToInt().mod(360).toString()) } },
                    centerText = "${targetDirection.roundToInt().mod(360)}°",
                    outerLabel = null,
                    stepDeg = 15.0,
                    maxSize = course,
                    hub = 0.26f,
                    arrowScale = 1.4f,
                    modifier = Modifier.align(Alignment.TopEnd).size(course),
                )
            }
        }
        }
        // What is held on the reticle for an axis not fully dialed, one line each under the lens.
        advice?.let { a ->
            // A diopter is never held off: the face shows where the turned clicks put the shot.
            if (!diopter && !(correction.dialElevation && manualUp == null)) {
                AdviceText(stringResource(R.string.label_axis_advice, stringResource(R.string.label_elevation), a.elevation), modifier = Modifier.refreshGlow(glow.value, glowColor))
            }
            if (!diopter && !(correction.dialWindage && manualRight == null)) {
                AdviceText(stringResource(R.string.label_axis_advice, stringResource(R.string.label_windage), a.windage), modifier = Modifier.refreshGlow(glow.value, glowColor))
            }
            a.orDial?.let { AdviceText(it) }
            if (a.outside && !diopter) Text(
                stringResource(if (sight.collimator) R.string.hold_outside_window else R.string.hold_outside_reticle),
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (diopter) {
            // Which ISSF face to show, and what one click and one ring are on it.
            TwoOptions(
                stringResource(R.string.label_diopter_hold),
                stringResource(R.string.diopter_hold_black), stringResource(R.string.diopter_hold_peep), !holdInPeep,
            ) { holdInPeep = !it }
            DiopterClickText(face, weapon.diopterClickRad ?: DEFAULT_DIOPTER_CLICK_RAD)
            val aim = holds.firstOrNull { it.point == selected }
            aim?.let { h -> DiopterShotText(face, FaceShot(h.x * distance, h.y * distance), result.ammo.diameterMm.toNumber()?.takeIf { it > 0 } ?: 5.6) }
        }
        // Reticle, magnification and the lock past the scope's range share one row: they change least often.
        if (!diopter) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ReticleChip(reticle) { previewId = it.id }
            Text(
                stringResource(R.string.magnification_value, magnification.toDouble().magFmt()),
                Modifier.padding(horizontal = 8.dp),
                style = MaterialTheme.typography.titleSmall,
            )
            Slider(
                value = magnification.coerceIn(range),
                onValueChange = { magnification = it },
                valueRange = range,
                modifier = Modifier.weight(1f),
            )
            IconToggleButton(
                checked = unlocked,
                onCheckedChange = {
                    unlocked = it
                    if (!unlocked) magnification = magnification.coerceIn(minMag.toFloat(), maxMag.toFloat())
                },
            ) {
                Icon(
                    painterResource(if (unlocked) R.drawable.ic_lock_open else R.drawable.ic_lock),
                    stringResource(R.string.action_unlock_magnification),
                )
            }
        }
        if (!diopter && (magnification < minMag - 1e-3 || magnification > maxMag + 1e-3)) {
            Text(
                stringResource(R.string.magnification_outside_range, minMag.magFmt(), maxMag.magFmt()),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (!diopter && previewId != own.id) {
            Text(
                stringResource(R.string.reticle_preview_note, weapon.scopeName.ifBlank { weapon.name }, stringResource(own.nameRes)),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (sfp) Text(stringResource(R.string.sfp_note, calMag.magFmt()), style = MaterialTheme.typography.bodySmall)

        TargetTools(result, conditions, update, analysis, inputs, reticle, scale, windageTurret.angle(setRight), ui.charts, { setDistance(it) }, onSaveAmmo, onAddAmmoCopy,
            pendingCharts = pendingCharts,
            diopterFace = if (diopter) face to sightGeometry else null,
            // The lens over the opening, at the magnification set above and with the target's hold on the hold point.
            openingScope = if (diopter) null else holds.firstOrNull { it.point == selected }?.let { h ->
                OpeningScope(reticle, reticle.unit.radians / scale, field, h.x, h.y)
            })
        if (analysis != null && ui.charts.any { it in ChartKind.card }) {
            Collapsible(stringResource(R.string.section_charts)) { TargetCharts(result, analysis, distance, ui.charts, pendingCharts) { setDistance(it) } }
        }
    }
}

/** Hold advice on a faint plate, so it reads as advice and stands apart from the controls. */
@Composable
private fun AdviceText(text: String, color: Color = Color.Unspecified, align: TextAlign = TextAlign.Start, modifier: Modifier = Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), color = color, style = MaterialTheme.typography.bodyMedium, textAlign = align)
    }
}

/** The reticle as a small chip that drops down every design, with its unit where it comes in both. */
@Composable
private fun ReticleChip(selected: Reticle, onSelect: (Reticle) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { open = true }, contentPadding = PaddingValues(horizontal = 10.dp)) {
            Text(stringResource(selected.familyRes) + " ▾", style = MaterialTheme.typography.labelLarge)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = MaterialTheme.shapes.medium) {
            Reticles.families(selected.unit, selected.sight).flatMap { Reticles.variants(it) }.distinctBy { it.id }.forEach { r ->
                val both = Reticles.variants(r).size > 1
                DropdownMenuItem(
                    text = { Text(stringResource(r.familyRes) + if (both) " (${r.unit.label})" else "") },
                    onClick = { onSelect(r); open = false },
                )
            }
        }
    }
}

/**
 * Picks a reticle design, then its MRAD or MOA version when it comes in both.
 * A newly picked design starts in [preferredUnit] when it has that version.
 */
@Composable
internal fun ReticleChoice(
    label: String,
    selected: Reticle,
    preferredUnit: AngularUnit,
    name: @Composable (Reticle) -> String,
    sight: SightType = SightType.SCOPE,
    onSelect: (Reticle) -> Unit,
) {
    Choice(label, selected, Reticles.families(preferredUnit, sight), name) { onSelect(Reticles.variant(it, preferredUnit)) }
    val variants = Reticles.variants(selected)
    if (variants.size > 1) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.label_reticle_units), Modifier.weight(1f))
            variants.forEach { v ->
                FilterChip(selected = v.id == selected.id, onClick = { onSelect(v) }, label = { Text(v.unit.label) })
            }
        }
    }
}

private fun Double.fmt(decimals: Int) = "%.${decimals}f".format(this)
private fun Double.magFmt() = if (abs(this - roundToInt()) < 0.05) roundToInt().toString() else fmt(1)
/** A hold, to the nearest 0.05 of the reticle unit. */
private fun Double.holdFmt() = ((abs(this) / 0.05).roundToInt() * 0.05).fmt(2)

/** A turret correction, with as many decimals as the click value needs. */
private fun Double.dialFmt(click: Double?): String {
    val decimals = click?.let { c -> (0..3).firstOrNull { d -> abs(c * Math.pow(10.0, d.toDouble()) - (c * Math.pow(10.0, d.toDouble())).roundToInt()) < 1e-6 } } ?: 1
    return abs(this).fmt(decimals)
}

private val TURRET_LENGTH = 136.dp
private val TURRET_DEPTH = 46.dp
/** The strip above and right of the lens: a turret and the same gap to the lens on both sides. */
private val TURRET_BAND = TURRET_DEPTH + 6.dp
/** Distance and target speed fields share one width. */
private val FIELD_WIDTH = 132.dp

/** The wind for the flag; [fromRad] as in core Wind: 0 from the target, π/2 from the right. */
internal class WindFlag(val speedMps: Double, val fromRad: Double, val label: String, val range: String?)

/** How far a flag stands out from the pole, degrees from hanging, by Beaufort force (0–6). */
private fun flagAngle(mps: Double): Double = when {
    mps < 0.3 -> 0.0
    mps < 1.6 -> 10.0
    mps < 3.4 -> 30.0
    mps < 5.5 -> 45.0
    mps < 8.0 -> 60.0
    mps < 10.8 -> 80.0
    else -> 90.0
}

/**
 * A green flag on a pole whose top is at [top]: the hoist stays on the pole and the fly stands out by the
 * Beaufort angle, downwind. Seen from behind the rifle, a head or tail wind shortens it; past force 6 it flutters.
 */
internal fun DrawScope.windFlag(f: WindFlag, top: Offset, measurer: TextMeasurer, colors: ScopeColors) {
    val green = colors.flag
    val pole = 46.dp.toPx()
    val h = 22.dp.toPx() * 0.7f
    val len = 38.dp.toPx() * 0.7f
    val a = Math.toRadians(maxOf(flagAngle(f.speedMps), 8.0))
    val side = -sign(sin(f.fromRad)).let { if (it == 0.0) -1.0 else it }  // from the right blows to the left
    val cross = maxOf(abs(sin(f.fromRad)), 0.25)
    val d = Offset((side * sin(a) * cross).toFloat(), cos(a).toFloat()) * len
    val wave = if (flagAngle(f.speedMps) >= 30) 2.dp.toPx() else 0f
    drawLine(colors.pole, top, top + Offset(0f, pole), 2.dp.toPx())
    val cloth = Path().apply {
        moveTo(top.x, top.y)
        lineTo(top.x + d.x / 2, top.y + d.y / 2 - wave)
        lineTo(top.x + d.x, top.y + d.y)
        lineTo(top.x + d.x, top.y + h + d.y)
        lineTo(top.x + d.x / 2, top.y + h + d.y / 2 - wave)
        lineTo(top.x, top.y + h)
        close()
    }
    drawPath(cloth, green)
    if (flagAngle(f.speedMps) >= 90) {
        val e = top + Offset(d.x + (side * 5.dp.toPx()).toFloat(), h / 2)
        drawLine(green, e + Offset(0f, -4.dp.toPx()), e + Offset(0f, 4.dp.toPx()), 1.5.dp.toPx())
        val e2 = e + Offset((side * 4.dp.toPx()).toFloat(), 0f)
        drawLine(green, e2 + Offset(0f, -6.dp.toPx()), e2 + Offset(0f, 6.dp.toPx()), 1.5.dp.toPx())
    }
    // Speeds and dial always right of the pole, where the lens has room (Krzysiek); past the cloth if it flies right.
    val left = top.x + 5.dp.toPx() + maxOf(d.x, 0f)
    val big = measurer.measure(f.label, TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = green))
    val x = left
    drawText(big, topLeft = Offset(x, top.y + h))
    var below = top.y + h + big.size.height
    f.range?.let { r ->
        val small = measurer.measure(r, TextStyle(fontSize = 10.sp, color = green))
        val x2 = left
        drawText(small, topLeft = Offset(x2, below))
        below += small.size.height
    }
    // Seen from above: a small dial with the shooter at the bottom (up is downrange) and an arrow where the wind blows,
    // so a quartering, head or tail wind reads at a glance.
    if (f.speedMps >= 0.3) {
        val r = 11.dp.toPx()
        val cx = left + r
        val c = Offset(cx, below + 4.dp.toPx() + r)
        drawCircle(green, r, c, style = Stroke(1.2.dp.toPx()))
        val shooter = Path().apply {
            moveTo(c.x - 3.dp.toPx(), c.y + r); lineTo(c.x + 3.dp.toPx(), c.y + r); lineTo(c.x, c.y + r - 5.dp.toPx()); close()
        }
        drawPath(shooter, colors.pole)
        val to = f.fromRad + Math.PI
        val b = Offset(sin(to).toFloat(), -cos(to).toFloat()) * (r * 0.8f)
        val start = c - b
        val end = c + b
        drawLine(green, start, end, 2.dp.toPx())
        val ang = atan2(end.y - start.y, end.x - start.x)
        for (da in listOf(2.6, -2.6)) {
            drawLine(green, end, end + Offset(cos(ang + da).toFloat(), sin(ang + da).toFloat()) * 5.dp.toPx(), 2.dp.toPx())
        }
    }
}

/** How far [windFlag] reaches right of its pole, in px: the cloth if it flies right, then the figures or the dial. */
internal fun DrawScope.windFlagReach(f: WindFlag, measurer: TextMeasurer): Float {
    val a = Math.toRadians(maxOf(flagAngle(f.speedMps), 8.0))
    val side = -sign(sin(f.fromRad)).let { if (it == 0.0) -1.0 else it }
    val cross = maxOf(abs(sin(f.fromRad)), 0.25)
    val dx = (side * sin(a) * cross).toFloat() * 38.dp.toPx() * 0.7f
    val big = measurer.measure(f.label, TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold)).size.width
    val small = f.range?.let { measurer.measure(it, TextStyle(fontSize = 10.sp)).size.width } ?: 0
    val dial = if (f.speedMps >= 0.3) 22.dp.toPx() else 0f
    return 5.dp.toPx() + maxOf(dx, 0f) + maxOf(big.toFloat(), small.toFloat(), dial)
}

/** A wind speed's hold beside the aim point, [x] in reticle units like [Hold.x]. */
private class Gust(val x: Double, val label: String)

/** A holo window's height to width. */
private const val HOLO_WINDOW_ASPECT = 0.75

private class Advice(val elevation: String, val windage: String, val moving: String?, val orDial: String?, val outside: Boolean)

@Composable
private fun ReticleView(
    reticle: Reticle,
    holds: List<Hold>,
    selected: TrajectoryPoint?,
    lead: Hold?,
    leadText: String?,
    gusts: List<Gust>,
    flag: WindFlag?,
    field: Double,
    glow: Float,
    glowColor: Color,
    rectWindow: Boolean,
    modifier: Modifier,
) {
    val text = rememberTextMeasurer()
    val colors = scopeColors()
    // A red dot's or holographic sight's mark is lit; its trajectory dots are then drawn in the reticle ink,
    // so they never pass for the mark itself.
    val ink = if (reticle.illuminated) colors.lit else colors.ink
    val hold = if (reticle.illuminated) colors.ink else colors.hold
    val moving = colors.moving
    Canvas(modifier) {
        // A round lens, or a holo's rectangular window as wide as the view: the field is then its half width.
        val radius = if (rectWindow) size.width / 2 else size.minDimension / 2
        val c = Offset(size.width / 2, size.height / 2)
        val px = radius / field
        fun at(x: Double, y: Double) = Offset(c.x + (x * px).toFloat(), c.y - (y * px).toFloat())
        // Crosshair arms drawn to the reticle's outer part run on to the edge of the field of view, as in the scope.
        val edge = maxOf(field, reticle.extent) * 1.5
        // (A lit mark has no arms: its short marks stay as drawn.)
        fun reach(v: Double) = if (!reticle.illuminated && abs(v) >= reticle.extent * 0.8) sign(v) * maxOf(abs(v), edge) else v
        fun arm(m: Mark.Line): Mark.Line = when {
            m.x1 == 0.0 && m.x2 == 0.0 -> m.copy(y1 = reach(m.y1), y2 = reach(m.y2))
            m.y1 == 0.0 && m.y2 == 0.0 -> m.copy(x1 = reach(m.x1), x2 = reach(m.x2))
            else -> m
        }

        val inset = 2.dp.toPx()
        val window = androidx.compose.ui.geometry.RoundRect(
            androidx.compose.ui.geometry.Rect(inset, inset, size.width - inset, size.height - inset),
            androidx.compose.ui.geometry.CornerRadius(28.dp.toPx()),
        )
        val lens = Path().apply { if (rectWindow) addRoundRect(window) else addOval(androidx.compose.ui.geometry.Rect(c, radius)) }
        clipPath(lens) {
            drawRect(Brush.radialGradient(listOf(colors.lensCenter, colors.lensEdge), center = c, radius = radius))
            // Lit collimator marks keep their true size down to a finer floor, so a 1 MOA dot and a 1 MOA ring look alike.
            val minDot = if (reticle.sight.collimator) 1.dp.toPx() else 1.5.dp.toPx()
            fun marks() = reticle.marks.forEach { m ->
                when (m) {
                    is Mark.Line -> arm(m).let { l -> drawLine(
                        ink, at(l.x1, l.y1), at(l.x2, l.y2),
                        strokeWidth = m.width?.let { maxOf((it * px).toFloat(), 2 * minDot) } ?: when (m.weight) {
                            Weight.FINE -> 1.2.dp.toPx()
                            Weight.MEDIUM -> 2.dp.toPx()
                            Weight.HEAVY -> 5.dp.toPx()
                        },
                        cap = if (m.width != null) StrokeCap.Round else StrokeCap.Butt,
                    ) }
                    is Mark.Dot -> drawCircle(ink, maxOf((m.r * px).toFloat(), minDot), at(m.x, m.y))
                    is Mark.Label -> label(text, m.text, at(m.x, m.y), ink)
                    is Mark.Ring -> drawCircle(
                        ink, (m.r * px).toFloat(), at(m.x, m.y),
                        style = Stroke(maxOf((m.width * px).toFloat(), 2 * minDot)),
                    )
                }
            }
            // A lit mark shows over the target, so it is drawn over the trajectory dots; printed reticles under them.
            if (!reticle.illuminated) marks()
            holds.forEach { h ->
                val isSelected = h.point == selected
                val p = at(h.x, h.y)
                drawCircle(hold, if (isSelected) 5.dp.toPx() else 3.dp.toPx(), p)
                if (isSelected) drawCircle(hold, 9.dp.toPx(), p, style = Stroke(1.5.dp.toPx()))
                // The chosen distance is in the field above, so its dot needs no figure; the others sit on the
                // side away from the vertical line, so they never cover the reticle's marks.
                if (!isSelected && h.point.rangeM.roundToInt() % 100 == 0) {
                    val layout = text.measure("${h.point.rangeM.roundToInt()}", TextStyle(fontSize = 10.sp, color = hold))
                    val gap = 6.dp.toPx()
                    val x = if (h.x < 0) p.x - gap - layout.size.width else p.x + gap
                    drawText(layout, topLeft = Offset(x, p.y - layout.size.height / 2f))
                }
            }
            if (reticle.illuminated) marks()
            // Lightest and strongest wind: orange bars across the aim point's row, speed under each.
            holds.firstOrNull { it.point == selected }?.let { aim ->
                val orange = colors.gust
                val bar = 10.dp.toPx()
                // The left mark's speed ends at its bar and the right one's starts at it, so close marks never merge.
                val sorted = gusts.sortedBy { it.x }
                sorted.forEachIndexed { i, g ->
                    val p = at(g.x, aim.y)
                    drawLine(orange, p - Offset(0f, bar), p + Offset(0f, bar), 3.dp.toPx())
                    val layout = text.measure(g.label, TextStyle(fontSize = 10.sp, color = orange))
                    val x = when {
                        sorted.size < 2 -> p.x - layout.size.width / 2f
                        i == 0 -> p.x - 2.dp.toPx() - layout.size.width
                        else -> p.x + 2.dp.toPx()
                    }
                    drawText(layout, topLeft = Offset(x, p.y + bar + 2.dp.toPx()))
                }
            }
            lead?.let { h ->
                val p = at(h.x, h.y)
                drawCircle(moving, 5.dp.toPx(), p)
                drawCircle(moving, 9.dp.toPx(), p, style = Stroke(1.5.dp.toPx()))
                // Its hold sits on a faint plate right above or below the blue dot (Krzysiek: close to the dot),
                // slid sideways only as far as it takes to stay inside the lens and clear of trajectory dots,
                // their figures, the reticle's figures and the wind flag; of those spots the one nearest the dot.
                leadText?.let { t ->
                    val layout = text.measure(t, TextStyle(fontSize = 11.sp, color = colors.movingText))
                    val pad = 4.dp.toPx()
                    val w = layout.size.width + 2 * pad
                    val hgt = layout.size.height + 2 * pad
                    val margin = 6.dp.toPx()
                    // What the plate should not cover: each trajectory dot and, where drawn, its distance figure
                    // (on the side away from the vertical line, as above).
                    val dotR = 5.dp.toPx()
                    val obstacles = holds.flatMap { hh ->
                        val d = at(hh.x, hh.y)
                        val dot = androidx.compose.ui.geometry.Rect(d, dotR)
                        if (hh.point == selected || hh.point.rangeM.roundToInt() % 100 != 0) listOf(dot) else {
                            val fig = text.measure("${hh.point.rangeM.roundToInt()}", TextStyle(fontSize = 10.sp)).size
                            val gap = 6.dp.toPx()
                            val fx = if (hh.x < 0) d.x - gap - fig.width else d.x + gap
                            listOf(dot, androidx.compose.ui.geometry.Rect(fx, d.y - fig.height / 2f, fx + fig.width, d.y + fig.height / 2f))
                        }
                    } + androidx.compose.ui.geometry.Rect(p, 11.dp.toPx()) +
                        // The reticle's figures and the wind flag in the upper left (pole, speeds and dial).
                        reticle.marks.filterIsInstance<Mark.Label>().map { m ->
                            val sz = text.measure(m.text, TextStyle(fontSize = 10.sp)).size
                            androidx.compose.ui.geometry.Rect(at(m.x, m.y) - Offset(sz.width / 2f, sz.height / 2f), Size(sz.width.toFloat(), sz.height.toFloat()))
                        } +
                        listOfNotNull(flag?.let { androidx.compose.ui.geometry.Rect(c.x - radius * 0.82f, c.y - radius * 0.60f, c.x - radius * 0.15f, c.y - radius * 0.12f) }) +
                        // The crosshair, with a few px of air on each side (Krzysiek).
                        androidx.compose.ui.geometry.Rect(c.x - 4.dp.toPx(), c.y - radius, c.x + 4.dp.toPx(), c.y + radius) +
                        androidx.compose.ui.geometry.Rect(c.x - radius, c.y - 4.dp.toPx(), c.x + radius, c.y + 4.dp.toPx())
                    val rim = radius - margin
                    val gap = 14.dp.toPx()
                    val step = 2.dp.toPx()
                    val candidates = listOf(p.y + gap, p.y - gap - hgt).flatMap { y ->
                        generateSequence(p.x - w) { it + step }.takeWhile { it <= p.x }.map { x -> Offset(x, y) }
                    }.filter { o ->
                        listOf(o, o + Offset(w, 0f), o + Offset(0f, hgt), o + Offset(w, hgt))
                            .all { (it - c).getDistance() <= rim }
                    }
                    val best = candidates.map { o ->
                        val plate = androidx.compose.ui.geometry.Rect(o, Size(w, hgt)).inflate(2.dp.toPx())
                        val covered = obstacles.count { it.overlaps(plate) }
                        o to covered * 10_000f + (o + Offset(w / 2, hgt / 2) - p).getDistance()
                    }.minByOrNull { it.second }
                        ?: (Offset((p.x - w / 2).coerceIn(c.x - rim, c.x + rim - w), p.y + gap) to 0f)
                    val x = best.first.x
                    val y = best.first.y
                    drawRoundRect(colors.plate, Offset(x, y), Size(w, hgt), CornerRadius(4.dp.toPx()))
                    drawText(layout, topLeft = Offset(x + pad, y + pad))
                }
            }
        }
        // Upper left of the lens: clear of the corner texts, the moving-target hold (kept clear of it) and most reticle marks.
        flag?.let { clipPath(lens) { windFlag(it, c + Offset(-radius * 0.70f, -radius * 0.56f), text, colors) } }
        // The flag's corner after a refresh (Settings → Display "Highlight refreshed values").
        if (flag != null && glow > 0f) {
            drawRoundRect(
                glowColor.copy(alpha = glow),
                topLeft = Offset(c.x - radius * 0.84f, c.y - radius * 0.64f),
                size = androidx.compose.ui.geometry.Size(radius * 0.40f, radius * 0.50f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()),
                style = Stroke(2.5.dp.toPx()),
            )
        }
        if (rectWindow) drawPath(Path().apply { addRoundRect(window) }, colors.rim, style = Stroke(4.dp.toPx()))
        else drawCircle(colors.rim, radius, c, style = Stroke(4.dp.toPx()))
    }
}

private fun DrawScope.label(measurer: TextMeasurer, s: String, center: Offset, color: Color) {
    val layout = measurer.measure(s, TextStyle(fontSize = 10.sp, color = color))
    drawText(layout, topLeft = center - Offset(layout.size.width / 2f, layout.size.height / 2f))
}

private fun clock(deg: Double): String = clockText(deg)

/** Spin drift by distance and the windage correction by wind speed and by wind direction at the chosen distance. */
@Composable
private fun TargetCharts(
    result: CalcResult.Ok,
    a: TargetAnalysis,
    distance: Double,
    charts: Set<ChartKind>,
    pending: Set<ChartKind>,
    onUseDistance: (Double) -> Unit,
) {
    val unit = result.turretUnit
    val digits = unit.decimals
    fun correction(v: Double): String = when {
        abs(v) < 0.5 * 10.0.pow(-digits) -> "0"
        v > 0 -> "R" + abs(v).fmt(digits)
        else -> "L" + abs(v).fmt(digits)
    }
    val windSpeed = result.setup.conditions.winds.firstOrNull()?.speedMps ?: 0.0
    val clockLabel = stringResource(R.string.wind_from_clock)
    val windFrom = result.setup.conditions.winds.firstOrNull()?.fromRad?.let { Math.toDegrees(it).mod(360.0) }

    if (ChartKind.WIND_SPEED in pending) ChartPlaceholder(stringResource(R.string.chart_wind_speed, unit.label), legend = true)
    else LineChart(
        title = stringResource(R.string.chart_wind_speed, unit.label),
        series = TargetAnalysis.DIRECTIONS.mapIndexed { i, d ->
            ChartSeries(
                stringResource(R.string.wind_from_clock, clock(d)),
                chartColors[i % chartColors.size],
                a.bySpeed[d].orEmpty().map { (s, c) -> s to c / unit.radians },
            )
        },
        xTicks = TargetAnalysis.SPEEDS.filter { it.roundToInt() % 2 == 0 },
        xLabel = { it.roundToInt().toString() },
        yLabel = ::correction,
        markerX = windSpeed.takeIf { it > 0 },
        markAllSeries = true,
        xValue = { "${it.fmt(1)} m/s" },
    )
    if (ChartKind.WIND_DIRECTION in pending) ChartPlaceholder(stringResource(R.string.chart_wind_direction, unit.label), legend = true)
    else LineChart(
        title = stringResource(R.string.chart_wind_direction, unit.label),
        series = TargetAnalysis.DIRECTION_SPEEDS.mapIndexed { i, s ->
            ChartSeries(
                stringResource(R.string.wind_speed_series, s.roundToInt()),
                chartColors[i % chartColors.size],
                a.byDirection[s].orEmpty().map { (d, c) -> d to c / unit.radians },
            )
        },
        xTicks = (0..12).map { it * 30.0 },
        xLabel = { clock(it) },
        yLabel = ::correction,
        markerX = windFrom,
        markAllSeries = true,
        xValue = { clockLabel.format(clock(it)) },
    )

    val drift = result.solution.points.filter { it.rangeM > 0 }
    if (ChartKind.SPIN_DRIFT !in charts) {
        // Turned off in Settings.
    } else if (drift.any { it.spinDriftM != 0.0 }) {
        // Spin drift pushes the bullet one way and grows with distance; the correction is the other way.
        // The chart shows how much, rising, with the direction in the axis labels.
        fun corr(p: TrajectoryPoint) = -atan2(p.spinDriftM, p.rangeM) / unit.radians
        val side = if (drift.sumOf { corr(it) } >= 0) "R" else "L"
        fun held(v: Double) = if (abs(v) < 0.5 * 10.0.pow(-digits)) "0" else side + abs(v).fmt(digits)
        val p = a.point
        val pointText = stringResource(R.string.spin_drift_point)
        val driftCm = drift.map { it.rangeM to abs(it.spinDriftM) * 100 }
        // Under 1 cm in mm (Krzysiek), above it in cm to a tenth.
        val series = drift.map { it.rangeM to abs(corr(it)) }
        LineChart(
            title = stringResource(R.string.chart_spin_drift, unit.label),
            series = listOf(ChartSeries("", chartColors[0], series)),
            xTicks = niceTicks(0.0, drift.last().rangeM).filter { it <= drift.last().rangeM },
            xLabel = { it.roundToInt().toString() },
            yLabel = ::held,
            markerX = distance,
            xValue = { "${it.roundToInt()} m" },
            points = listOf(
                ChartPoint(
                    p.rangeM, abs(corr(p)), chartColors[0],
                    AnnotatedString("${held(corr(p))} ${unit.label}"),
                    stringResource(R.string.spin_drift_point, lengthText(abs(p.spinDriftM)), p.rangeM.roundToInt()),
                ),
            ),
            readout = { x ->
                listOfNotNull(series.valueAt(x)?.let { v ->
                    ChartPoint(
                        x, v, chartColors[0], AnnotatedString("${held(v * sign(corr(p)))} ${unit.label}"),
                        pointText.format(lengthText((driftCm.valueAt(x) ?: 0.0) / 100), x.roundToInt()),
                    )
                })
            },
            onLongPress = onUseDistance,
        )
    } else {
        Text(
            stringResource(if (result.setup.options.spinDrift) R.string.spin_drift_needs_data else R.string.spin_drift_off),
            style = MaterialTheme.typography.bodySmall,
        )
    }

    // Coriolis and Eötvös by direction of fire, without wind, at the chosen distance.
    val azimuthCharts = ChartKind.AZIMUTH_WINDAGE in charts || ChartKind.AZIMUTH_ELEVATION in charts
    if (!azimuthCharts) {
        // Turned off in Settings.
    } else if ((ChartKind.AZIMUTH_WINDAGE in pending || ChartKind.AZIMUTH_ELEVATION in pending) && result.setup.conditions.latitudeRad != null) {
        val range = distance.roundToInt()
        if (ChartKind.AZIMUTH_WINDAGE in charts) ChartPlaceholder(stringResource(R.string.chart_azimuth_windage, unit.label, range))
        if (ChartKind.AZIMUTH_ELEVATION in charts) ChartPlaceholder(stringResource(R.string.chart_azimuth_elevation, unit.label, range))
    } else if (a.byAzimuth.size > 1) {
        val az = Math.toDegrees(result.setup.conditions.azimuthRad).mod(360.0)
        fun at(f: (AzimuthRow) -> Double): Double {
            val rows = a.byAzimuth
            val i = rows.indexOfFirst { it.azimuthDeg >= az }.takeIf { it > 0 } ?: return f(rows.first())
            val (p, q) = rows[i - 1] to rows[i]
            val k = (az - p.azimuthDeg) / (q.azimuthDeg - p.azimuthDeg)
            return f(p) + k * (f(q) - f(p))
        }
        val range = a.point.rangeM.roundToInt()
        val where = "${az.roundToInt()}° · $range m"
        fun compass(deg: Double) = when (deg.roundToInt()) { 0, 360 -> "N"; 90 -> "E"; 180 -> "S"; 270 -> "W"; else -> "" }
        fun upDown(v: Double) = if (abs(v) < 0.5 * 10.0.pow(-(digits + 1))) "0" else (if (v > 0) "↑" else "↓") + abs(v).fmt(digits + 1)
        val windage = at { it.windageRad } / unit.radians
        if (ChartKind.AZIMUTH_WINDAGE in charts) LineChart(
            title = stringResource(R.string.chart_azimuth_windage, unit.label, range),
            series = listOf(ChartSeries("", chartColors[0], a.byAzimuth.map { it.azimuthDeg to it.windageRad / unit.radians })),
            xTicks = (0..4).map { it * 90.0 },
            xLabel = ::compass,
            yLabel = ::correction,
            markerX = az,
            xValue = { "${it.roundToInt().mod(360)}° ${compassPoint(it)}" },
            points = listOf(ChartPoint(az, windage, chartColors[0], AnnotatedString("${correction(windage)} ${unit.label}"), where)),
            readout = { x ->
                val rows = a.byAzimuth.map { it.azimuthDeg to it.windageRad / unit.radians }
                listOfNotNull(rows.valueAt(x)?.let { v -> ChartPoint(x, v, chartColors[0], AnnotatedString("${correction(v)} ${unit.label}"), "${x.roundToInt()}° · $range m") })
            },
        )
        val change = at { it.elevationChangeRad } / unit.radians
        if (ChartKind.AZIMUTH_ELEVATION in charts) LineChart(
            title = stringResource(R.string.chart_azimuth_elevation, unit.label, range),
            series = listOf(ChartSeries("", chartColors[1], a.byAzimuth.map { it.azimuthDeg to it.elevationChangeRad / unit.radians })),
            xTicks = (0..4).map { it * 90.0 },
            xLabel = ::compass,
            yLabel = ::upDown,
            markerX = az,
            xValue = { "${it.roundToInt().mod(360)}° ${compassPoint(it)}" },
            points = listOf(ChartPoint(az, change, chartColors[1], AnnotatedString("${upDown(change)} ${unit.label}"), where)),
            readout = { x ->
                val rows = a.byAzimuth.map { it.azimuthDeg to it.elevationChangeRad / unit.radians }
                listOfNotNull(rows.valueAt(x)?.let { v -> ChartPoint(x, v, chartColors[1], AnnotatedString("${upDown(v)} ${unit.label}"), "${x.roundToInt()}° · $range m") })
            },
        )
    } else {
        Text(stringResource(R.string.azimuth_charts_need_coriolis), style = MaterialTheme.typography.bodySmall)
    }
}
