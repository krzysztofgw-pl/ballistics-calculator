package pl.ballistics.app.ui

import pl.ballistics.core.TargetInputs
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import pl.ballistics.app.R
import pl.ballistics.app.data.label
import pl.ballistics.app.reticle.familyRes
import pl.ballistics.app.reticle.nameRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.dp
import pl.ballistics.app.data.AmmoProfile
import pl.ballistics.app.data.DEFAULT_DIOPTER_CLICK_RAD
import pl.ballistics.app.data.FocalPlane
import pl.ballistics.app.data.SightPosition
import pl.ballistics.app.data.SightType
import pl.ballistics.app.data.RailPlatform
import pl.ballistics.app.data.TurretUnit
import pl.ballistics.app.data.WeaponProfile
import pl.ballistics.app.data.caliberGroup
import pl.ballistics.app.data.diameterInOrMax
import pl.ballistics.app.data.fits
import pl.ballistics.core.Reticles
import pl.ballistics.app.toNumber
import pl.ballistics.core.ScopeMount
import java.util.Locale

@Composable
fun WeaponEditor(
    initial: WeaponProfile,
    ammo: List<AmmoProfile>,
    isNew: Boolean,
    onSave: (WeaponProfile) -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    var w by remember { mutableStateOf(initial) }
    var mountHelper by remember { mutableStateOf(false) }
    var showAllLoads by remember { mutableStateOf(false) }
    // Help opens over the editor, so what is typed here stays.
    var help by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
    EditorScaffold(
        title = if (isNew) stringResource(R.string.title_new_rifle) else w.name,
        canDelete = !isNew,
        onSave = { onSave(w) },
        onDelete = onDelete,
        onClose = onClose,
    ) {
        Section(stringResource(R.string.section_rifle), ImageVector.vectorResource(R.drawable.ic_tab_rifle)) {
            TextInput(stringResource(R.string.label_name), w.name) { w = w.copy(name = it) }
            CaliberField(stringResource(R.string.label_caliber), w.caliber, null) {
                w = w.copy(caliber = it)
            }
            FieldRow { m ->
                // The field keeps what was typed; the profile keeps cm. Tapping the unit converts the value.
                var barrel by remember(w.barrelInches) { mutableStateOf(w.barrelLengthCm.toNumber()?.let { fmtLength(it, w.barrelInches) } ?: w.barrelLengthCm) }
                NumberField(
                    stringResource(R.string.label_barrel_length), barrel, if (w.barrelInches) "in" else "cm", m, optional = true,
                    onUnitClick = { w = w.copy(barrelInches = !w.barrelInches) },
                ) { v ->
                    barrel = v
                    val cm = v.toNumber()?.let { if (w.barrelInches) it * INCH_CM else it }
                    w = w.copy(barrelLengthCm = cm?.let { String.format(Locale.US, "%.2f", it).trimEnd('0').trimEnd('.') } ?: v)
                }
                NumberField(stringResource(R.string.label_twist), w.twistIn, "in", m, optional = true) { w = w.copy(twistIn = it) }
            }
            SwitchRow(stringResource(R.string.label_right_twist), w.rightHandTwist) { w = w.copy(rightHandTwist = it) }
            SwitchRow(stringResource(R.string.label_suppressor), w.suppressor) { w = w.copy(suppressor = it) }
            NumberField(
                stringResource(R.string.label_group), w.groupMoa, "MOA", optional = true,
                placeholder = TargetInputs.DEFAULT_GROUP_MOA.toString(),
            ) { w = w.copy(groupMoa = it) }
        }

        Section(stringResource(R.string.section_scope_mount)) {
            // Scope, red dot, holographic sight or diopter: the fields below follow the kind of sight.
            ConnectedOptions(SightType.entries, w.sightType, { stringResource(it.label) }) { v -> w = withSight(w, v) }
            val sight = w.sightType
            TextInput(stringResource(if (sight == SightType.SCOPE) R.string.label_scope else R.string.label_sight_name), w.scopeName) { w = w.copy(scopeName = it) }
            if (sight == SightType.DIOPTER) {
                // Makers give a diopter's click as the impact's move at a distance: "1 mm at 50 m".
                FieldRow { m ->
                    NumberField(stringResource(R.string.label_click_value), w.clickValue, "mm", m) { w = w.copy(clickValue = it) }
                    ReplaceOnFocus(true) { NumberField(stringResource(R.string.label_click_at), w.clickAtM, "m", m) { w = w.copy(clickAtM = it) } }
                }
                NumberField(
                    stringResource(R.string.label_turret_correction), w.turretFactor, "", optional = true,
                    placeholder = "1", onHelp = { help = true },
                ) { w = w.copy(turretFactor = it) }
                val click = w.diopterClickRad ?: DEFAULT_DIOPTER_CLICK_RAD
                fun f(t: IssfTarget) = "%.1f".format(clicksPerRing(t, click))
                Text(
                    stringResource(R.string.diopter_clicks_per_ring, f(IssfTarget.AIR_10M), f(IssfTarget.RIFLE_50M), f(IssfTarget.RIFLE_300M)),
                    style = MaterialTheme.typography.bodyMedium,
                )
                NumberField(stringResource(R.string.label_sight_height_open), w.sightHeightCm, "cm") { w = w.copy(sightHeightCm = it) }
                // The front tunnel's thread, the ranges of the adjustable rear aperture and ring, and the rear aperture to
                // ring distance per position; the values in use are set beside the sight picture (Krzysiek).
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(stringResource(R.string.label_tunnel), Modifier.weight(1f))
                    ConnectedOptions(listOf(18, 22), w.tunnelThreadMm, { "M$it" }) { w = w.copy(tunnelThreadMm = it) }
                }
                FieldRow { m ->
                    NumberField(stringResource(R.string.label_peep_from), w.peepMinMm, "mm", m) { w = w.copy(peepMinMm = it) }
                    NumberField(stringResource(R.string.label_range_to), w.peepMaxMm, "mm", m) { w = w.copy(peepMaxMm = it) }
                }
                // The sizes the sight picture starts from; the sliders beside it only try others (Krzysiek).
                FieldRow { m ->
                    ReplaceOnFocus(true) { NumberField(stringResource(R.string.label_eye_to_peep), w.eyeToPeepMm, "mm", m) { w = w.copy(eyeToPeepMm = it) } }
                    NumberField(stringResource(R.string.label_peep_in_use), w.peepMm, "mm", m) { w = w.copy(peepMm = it) }
                }
                TwoOptions(stringResource(R.string.label_ring), stringResource(R.string.ring_fixed), stringResource(R.string.ring_iris), !w.ringIris) {
                    w = w.copy(ringIris = !it)
                }
                if (w.ringIris) {
                    FieldRow { m ->
                        NumberField(stringResource(R.string.label_ring_inner), w.ringInnerMinMm, "mm", m) { w = w.copy(ringInnerMinMm = it) }
                        NumberField(stringResource(R.string.label_range_to), w.ringInnerMaxMm, "mm", m) { w = w.copy(ringInnerMaxMm = it) }
                    }
                    FieldRow { m ->
                        NumberField(stringResource(R.string.label_ring_outer), w.ringOuterMinMm, "mm", m) { w = w.copy(ringOuterMinMm = it) }
                        NumberField(stringResource(R.string.label_range_to), w.ringOuterMaxMm, "mm", m) { w = w.copy(ringOuterMaxMm = it) }
                    }
                } else {
                    // A plain insert: its own sizes, set here once.
                    FieldRow { m ->
                        NumberField(stringResource(R.string.label_ring_inner), w.ringInnerMm, "mm", m) { w = w.copy(ringInnerMm = it) }
                        NumberField(stringResource(R.string.label_ring_outer), w.ringOuterMm, "mm", m) { w = w.copy(ringOuterMm = it) }
                    }
                }
                // Up to three named rear aperture to ring distances (e.g. prone, kneeling, standing); a row without a
                // distance is dropped, the first stays.
                Text(stringResource(R.string.label_peep_to_ring), style = MaterialTheme.typography.bodyMedium)
                val rows = (w.sightPositions + List(SightPosition.MAX) { SightPosition() }).take(SightPosition.MAX)
                fun setRow(i: Int, p: SightPosition) {
                    val all = rows.toMutableList().also { it[i] = p }
                    w = w.copy(sightPositions = all.filterIndexed { k, r -> k == 0 || r.name.isNotBlank() || r.peepToRingMm.isNotBlank() })
                }
                rows.forEachIndexed { i, r ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        TextInput(stringResource(R.string.label_position_name), r.name, Modifier.weight(1f)) {
                            setRow(i, r.copy(name = it.take(SightPosition.NAME_LENGTH)))
                        }
                        ReplaceOnFocus(true) {
                            NumberField(stringResource(R.string.label_distance_short), r.peepToRingMm, "mm", Modifier.weight(1f), optional = i > 0) {
                                setRow(i, r.copy(peepToRingMm = it))
                            }
                        }
                    }
                }
                return@Section
            }
            val unit = w.turretUnit
            // A red dot or holographic sight is only held: its turrets are for zeroing, so no click fields.
            if (!sight.collimator) Choice(stringResource(R.string.label_turret_units), unit, TurretUnit.entries, { it.label }) { v ->
                // MOA and SMOA share click sizes, so a click typed for one stays.
                val keepClicks = v.reticleUnit == unit.reticleUnit
                w = w.copy(turretUnit = v).let { if (keepClicks) it else it.copy(clickValue = v.defaultClick) }
            }
            // The click and the turret correction (measured ÷ dialled, blank is 1), explained in Help.
            if (!sight.collimator) FieldRow { m ->
                NumberField(stringResource(R.string.label_click_value), w.clickValue, unit.label, m) { w = w.copy(clickValue = it) }
                NumberField(
                    stringResource(R.string.label_turret_correction), w.turretFactor, "", m, optional = true,
                    placeholder = "1", onHelp = { help = true },
                ) { w = w.copy(turretFactor = it) }
            }
            ReticleChoice(stringResource(R.string.label_reticle), Reticles.byId(w.reticleId), unit.reticleUnit, { stringResource(it.familyRes) }, sight) {
                w = w.copy(
                    reticleId = it.id,
                    reticleGraduation = "",
                    focalPlane = it.focalPlane ?: w.focalPlane,
                    calibratedMagnification = it.calibratedMagnification?.let { m -> if (m % 1.0 == 0.0) m.toInt().toString() else m.toString() }
                        ?: w.calibratedMagnification,
                )
            }
            if (sight.collimator) {
                NumberField(stringResource(R.string.label_sight_height_open), w.sightHeightCm, "cm") { w = w.copy(sightHeightCm = it) }
                FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { mountHelper = true }) { Text(stringResource(R.string.action_sight_height_helper)) }
                return@Section
            }
            Reticles.byId(w.reticleId).takeIf { Reticles.canRegraduate(it) }?.let { r ->
                NumberField(
                    stringResource(R.string.label_reticle_graduation), w.reticleGraduation, r.unit.label, optional = true,
                    placeholder = r.graduation?.let { g -> if (g % 1.0 == 0.0) g.toInt().toString() else g.toString() },
                ) { w = w.copy(reticleGraduation = it) }
            }
            Choice(stringResource(R.string.label_focal_plane), w.focalPlane, FocalPlane.entries, { stringResource(it.label) }) { w = w.copy(focalPlane = it) }
            FieldRow { m ->
                if (w.focalPlane == FocalPlane.SFP) {
                    ReplaceOnFocus(true) {
                        NumberField(stringResource(R.string.label_calibrated_mag), w.calibratedMagnification, "×", m) {
                            w = w.copy(calibratedMagnification = it)
                        }
                    }
                }
            }
            FieldRow { m ->
                ReplaceOnFocus(true) { NumberField(stringResource(R.string.label_min_mag), w.minMagnification, "×", m) { w = w.copy(minMagnification = it) } }
                ReplaceOnFocus(true) { NumberField(stringResource(R.string.label_max_mag), w.maxMagnification, "×", m) { w = w.copy(maxMagnification = it) } }
            }
            NumberField(stringResource(R.string.label_sight_height), w.sightHeightCm, "cm") { w = w.copy(sightHeightCm = it) }
            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { mountHelper = true }) { Text(stringResource(R.string.action_sight_height_helper)) }
        }

        Section(stringResource(R.string.section_zero)) {
            val fitting = ammo.filter { it.fits(w) }
            val selected = ammo.find { it.id == w.ammoId }
            val shown = (if (showAllLoads) ammo else fitting + listOfNotNull(selected?.takeIf { it !in fitting }))
                .sortedWith(compareBy({ it.diameterInOrMax() }, { it.caliberGroup() }, { it.name }))
            Choice(
                stringResource(R.string.label_load),
                selected,
                listOf<AmmoProfile?>(null) + shown,
                { it?.name ?: stringResource(R.string.choose) },
                icon = ImageVector.vectorResource(R.drawable.ic_ammo),
            ) { w = w.copy(ammoId = it?.id) }
            if (fitting.isEmpty() && w.caliber.isNotBlank()) {
                Text(stringResource(R.string.no_fitting_loads, w.caliber), style = MaterialTheme.typography.bodySmall)
            }
            if (fitting.size < ammo.size) {
                SwitchRow(stringResource(R.string.show_other_calibers, ammo.size - fitting.size), showAllLoads) { showAllLoads = it }
            }
            ammo.find { it.id == w.ammoId }?.let { load ->
                NumberField(stringResource(R.string.label_rifle_velocity), w.muzzleVelocities[load.id].orEmpty(), "m/s", optional = true) {
                    w = w.withMeasuredVelocity(load, it)
                }
                Text(
                    velocitySource(w, load),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            ReplaceOnFocus(true) { NumberField(stringResource(R.string.label_zero_range), w.zeroRangeM, "m") { w = w.copy(zeroRangeM = it) } }
            FieldRow { m ->
                ReplaceOnFocus(true) { NumberField(stringResource(R.string.label_temperature), w.zeroTemperatureC, "°C", m) { w = w.copy(zeroTemperatureC = it) } }
                NumberField(
                    stringResource(if (w.zeroPressureIsQnh) R.string.label_pressure_qnh else R.string.label_pressure_station),
                    w.zeroPressureHpa, "hPa", m,
                ) { w = w.copy(zeroPressureHpa = it) }
            }
            TwoOptions(
                stringResource(R.string.label_pressure),
                stringResource(R.string.option_qnh), stringResource(R.string.option_station),
                w.zeroPressureIsQnh,
            ) { w = w.copy(zeroPressureIsQnh = it) }
            if (w.zeroPressureIsQnh) {
                ReplaceOnFocus(true) { NumberField(stringResource(R.string.label_altitude), w.zeroAltitudeM, "m") { w = w.copy(zeroAltitudeM = it) } }
            }
            // The suppressor switch sits with the rifle; how the zero relates to it shows here once it is on.
            if (w.suppressor) {
                TwoOptions(
                    stringResource(R.string.label_zeroed),
                    stringResource(R.string.option_suppressed), stringResource(R.string.option_bare),
                    w.zeroSuppressed,
                ) { w = w.withZeroSuppressed(it) }
                // Where the impact goes in the other state than the zero; switching the zero flips the signs.
                val other = stringResource(if (w.zeroSuppressed) R.string.option_bare else R.string.option_suppressed)
                FieldRow { m ->
                    NumberField(stringResource(R.string.label_poi_up_in, other), w.suppressorShiftUp, w.turretScale.label, m, optional = true) {
                        w = w.copy(suppressorShiftUp = it)
                    }
                    NumberField(stringResource(R.string.label_poi_right_in, other), w.suppressorShiftRight, w.turretScale.label, m, optional = true) {
                        w = w.copy(suppressorShiftRight = it)
                    }
                }
            }
        }
    }

    if (help) {
        BackHandler { help = false }
        HelpScreen(onClose = { help = false }, openTopic = R.string.help_turret_title)
    }
    }

    if (mountHelper) {
        MountHelperDialog(
            onDismiss = { mountHelper = false },
            onUse = { cm -> w = w.copy(sightHeightCm = cm); mountHelper = false },
        )
    }
}

/** Where the load's reference velocity comes from, and how the test barrel compares with this rifle's barrel. */
@Composable
fun velocitySource(w: WeaponProfile, load: AmmoProfile): String {
    val test = load.testBarrelCm.toNumber()?.takeIf { it > 0 }
    val own = w.barrelLengthCm.toNumber()?.takeIf { it > 0 }
    val reference = if (test != null) {
        stringResource(R.string.reference_velocity_barrel, load.muzzleVelocity, fmtLength(test, w.barrelInches, unit = true))
    } else {
        stringResource(R.string.reference_velocity, load.muzzleVelocity)
    }
    val comparison = when {
        test == null -> stringResource(R.string.test_barrel_unknown)
        own == null -> stringResource(R.string.barrel_unknown)
        own == test -> stringResource(R.string.barrel_same)
        own < test -> stringResource(R.string.barrel_shorter, fmtLength(own, w.barrelInches, true), fmtLength(test - own, w.barrelInches, true))
        else -> stringResource(R.string.barrel_longer, fmtLength(own, w.barrelInches, true), fmtLength(own - test, w.barrelInches, true))
    }
    val used = if (w.measuredVelocity(load) != null) R.string.velocity_used_rifle else R.string.velocity_used_reference
    return "$reference $comparison ${stringResource(used)}"
}

private const val INCH_CM = 2.54

/** A length kept in cm, shown in inches or cm to a tenth. */
private fun fmtLength(cm: Double, inches: Boolean, unit: Boolean = false): String {
    val v = String.format(Locale.US, "%.1f", if (inches) cm / INCH_CM else cm).removeSuffix(".0")
    return if (unit) "$v ${if (inches) "in" else "cm"}" else v
}

@Composable
fun TextInput(label: String, value: String, modifier: Modifier = Modifier.fillMaxWidth(), onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = NextFieldOptions,
        keyboardActions = nextFieldActions(),
        modifier = modifier,
    )
}

private fun cm(m: Double) = String.format(Locale.US, "%.2f", m * 100)

@Composable
private fun MountHelperDialog(onDismiss: () -> Unit, onUse: (String) -> Unit) {
    var measure by remember { mutableStateOf(true) }
    // Caliper method
    var gap by remember { mutableStateOf("") }
    var bolt by remember { mutableStateOf("18") }
    var tube by remember { mutableStateOf("30") }
    // Estimate from mount
    var platform by remember { mutableStateOf(RailPlatform.BOLT_PICATINNY) }
    var railAboveBore by remember { mutableStateOf(platform.railAboveBoreMm.toString()) }
    var objective by remember { mutableStateOf("50") }
    var ringAxis by remember { mutableStateOf("") }

    val resultM: Double? = if (measure) {
        val g = gap.toNumber(); val b = bolt.toNumber(); val t = tube.toNumber()
        if (g != null && b != null && t != null) ScopeMount.measuredSightHeightM(g / 1000, b / 1000, t / 1000) else null
    } else {
        val rail = railAboveBore.toNumber()
        val minAxis = objective.toNumber()?.let { ScopeMount.minRingAxisHeightM(it) }
        val axis = ringAxis.toNumber()?.div(1000) ?: minAxis
        if (rail != null && axis != null) ScopeMount.estimatedSightHeightM(rail / 1000, axis) else null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.title_sight_height)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice(stringResource(R.string.label_method), measure, listOf(true, false), { stringResource(if (it) R.string.method_measure else R.string.method_estimate) }) { measure = it }
                if (measure) {
                    Text(
                        stringResource(R.string.hint_caliper),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    NumberField(stringResource(R.string.label_bolt_tube_gap), gap, "mm") { gap = it }
                    NumberField(stringResource(R.string.label_bolt_diameter), bolt, "mm") { bolt = it }
                    NumberField(stringResource(R.string.label_tube_diameter), tube, "mm") { tube = it }
                } else {
                    Choice(stringResource(R.string.label_platform), platform, RailPlatform.entries, { stringResource(it.label) }) {
                        platform = it
                        it.railAboveBoreMm?.let { v -> railAboveBore = v.toString() }
                    }
                    NumberField(stringResource(R.string.label_rail_above_bore), railAboveBore, "mm") { railAboveBore = it }
                    NumberField(stringResource(R.string.label_objective), objective, "mm") { objective = it }
                    val minAxis = objective.toNumber()?.let { ScopeMount.minRingAxisHeightM(it) * 1000 }
                    if (minAxis != null) {
                        Text(
                            stringResource(R.string.hint_min_ring_axis, minAxis),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    NumberField(stringResource(R.string.label_ring_axis), ringAxis, "mm", optional = true) { ringAxis = it }
                    Text(
                        stringResource(R.string.hint_ring_axis),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    resultM?.let { stringResource(R.string.sight_height_result, cm(it)) } ?: stringResource(R.string.fill_in_fields),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        },
        confirmButton = {
            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { resultM?.let { onUse(cm(it)) } }, enabled = resultM != null) { Text(stringResource(R.string.action_use)) }
        },
        dismissButton = { FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/**
 * [w] with its sight changed to [sight]: a red dot or holographic sight starts at 1× with its first mark and the
 * usual ½ MOA click; a diopter with 1 mm at 50 m; back to a scope, the default reticle and click when they no longer fit.
 */
private fun withSight(w: WeaponProfile, sight: SightType): WeaponProfile {
    if (sight == w.sightType) return w
    val reticle = Reticles.byId(w.reticleId)
    val keepReticle = reticle.sight == sight
    return when (sight) {
        SightType.DIOPTER -> w.copy(sightType = sight, clickValue = "1", clickAtM = "50")
        SightType.SCOPE -> w.copy(
            sightType = sight,
            reticleId = if (keepReticle) w.reticleId else Reticles.defaultFor(sight).id,
            clickValue = if (w.sightType == SightType.DIOPTER || w.sightType.collimator) w.turretUnit.defaultClick else w.clickValue,
            minMagnification = if (w.sightType == SightType.SCOPE) w.minMagnification else "1",
            maxMagnification = if (w.sightType == SightType.SCOPE) w.maxMagnification else "25",
        )
        else -> w.copy(
            sightType = sight,
            reticleId = if (keepReticle) w.reticleId else Reticles.defaultFor(sight).id,
            turretUnit = TurretUnit.MOA,
            clickValue = "0.5",
            focalPlane = FocalPlane.FFP,
            minMagnification = "1",
            maxMagnification = "1",
        )
    }
}
