package pl.ballistics.web

import kotlinx.serialization.Serializable
import pl.ballistics.core.DiopterGeometry
import pl.ballistics.core.FocalPlane
import pl.ballistics.core.SightType
import pl.ballistics.core.Turret
import pl.ballistics.core.Units
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/*
 * The same data as the Android app (app/.../data/Models.kt), field for field, so a file
 * exported on Android imports here. There is no export from the web: it lacks Android-only fields, which a file from here would reset.
 * Sight types, ISSF targets, diopter geometry and reticles come from the shared core. Labels live in Strings.kt.
 * Numeric fields are kept as text, as typed; Calculator parses them.
 */

/** The unit marked on the turrets; SMOA is shooter's MOA (1 in at 100 yd). */
enum class TurretUnit(val label: String, val radians: Double, val defaultClick: String) {
    MRAD("MRAD", Units.MRAD, "0.1"),
    MOA("MOA", Units.MOA, "0.25"),
    SMOA("SMOA", Units.SMOA, "0.25"),
}

/** Where the Android app reads the station pressure from; kept here so the setting survives an export and import. */
enum class PressureSource { NONE, GARMIN, PHONE }

/** A turret correction as typed; blank, unreadable or not positive is 1. */
private fun factor(text: String): Double = text.toNumber()?.takeIf { it > 0 } ?: 1.0

/**
 * How corrections are counted and shown: in the turret's marked unit, or for a diopter in clicks.
 * [radians] is one [label] unit; [decimals] is how finely a figure in it is shown.
 */
data class Scale(val label: String, val radians: Double, val decimals: Int)

/** The unit label of a diopter's corrections, which are counted in clicks. */
const val CLICKS = "clicks"

/** A typical match diopter click, 1 mm at 50 m (Anschütz 7002/20, Feinwerkbau), used until one is typed. */
const val DEFAULT_DIOPTER_CLICK_RAD = 0.001 / 50

/** A named rear aperture to front ring distance, e.g. for one position; at most [MAX] per rifle, names up to [NAME_LENGTH]. */
@Serializable
data class SightPosition(val name: String = "", val peepToRingMm: String = "") {
    companion object {
        const val MAX = 3
        const val NAME_LENGTH = 20
    }
}

/** G1…RA4 map to the standard drag functions; CUSTOM uses a pasted Cd(Mach) curve. */
enum class DragType { G1, G7, G2, G5, G6, G8, GI, GS, RA4, CUSTOM }

@OptIn(ExperimentalUuidApi::class)
fun newId(): String = Uuid.random().toString()

/** Typical change of muzzle velocity with powder temperature, used when a load gives none: 0.5 m/s per °C (Prof. Ejsmond). */
const val STANDARD_POWDER_SENSITIVITY = 0.5

@Serializable
data class WeaponProfile(
    val id: String = newId(),
    val name: String = "New rifle",
    val caliber: String = "",
    val twistIn: String = "10",
    val rightHandTwist: Boolean = true,
    val barrelLengthCm: String = "",
    val barrelInches: Boolean = true,
    val sightType: SightType = SightType.SCOPE,
    val scopeName: String = "",
    val turretUnit: TurretUnit = TurretUnit.MRAD,
    /** One click in [turretUnit]; on a diopter, how far one click moves the impact in mm at [clickAtM]. */
    val clickValue: String = "0.1",
    /** Diopter only: the distance its click is given for, as makers state it ("1 mm at 50 m"). */
    val clickAtM: String = "50",
    /*
     * Diopter only, as on Android: the front tunnel's insert thread (M18 or M22), the ranges of the adjustable rear
     * aperture and front ring, up to three named rear aperture to ring distances, the eye to the rear aperture, the
     * rear aperture's hole and a plain ring's hole and outer edge (mm). Typed in the rifle editor only: the sliders
     * under the sight picture try other sizes without changing the rifle.
     */
    val tunnelThreadMm: Int = 18,
    val peepMinMm: String = "0.5",
    val peepMaxMm: String = "3.0",
    val ringIris: Boolean = false,
    val ringInnerMinMm: String = "2.8",
    val ringInnerMaxMm: String = "4.8",
    val ringOuterMinMm: String = "4.8",
    val ringOuterMaxMm: String = "9.0",
    val sightPositions: List<SightPosition> = listOf(SightPosition("Prone", "850")),
    val eyeToPeepMm: String = "45",
    val peepMm: String = "1.1",
    val ringInnerMm: String = "4.0",
    val ringOuterMm: String = "6.0",
    /** Turret correction: measured ÷ dialled; blank is 1. */
    val turretFactor: String = "",
    val sightHeightCm: String = "4.5",
    val reticleId: String = "mrad-hash",
    val reticleGraduation: String = "",
    val focalPlane: FocalPlane = FocalPlane.FFP,
    val calibratedMagnification: String = "10",
    val minMagnification: String = "1",
    val maxMagnification: String = "25",
    val zeroRangeM: String = "100",
    val zeroTemperatureC: String = "15",
    val zeroPressureHpa: String = "1013.25",
    /** The zero pressure is QNH, reduced to station pressure with [zeroAltitudeM]; off, it is station pressure. */
    val zeroPressureIsQnh: Boolean = false,
    val zeroAltitudeM: String = "0",
    val suppressor: Boolean = false,
    val suppressorMounted: Boolean = true,
    val zeroSuppressed: Boolean = true,
    val suppressorShiftUp: String = "",
    val suppressorShiftRight: String = "",
    val ammoId: String? = null,
    val groupMoa: String = "",
    val muzzleVelocities: Map<String, String> = emptyMap(),
) {
    /** The angle one diopter click moves the impact; null until click and distance are typed. */
    val diopterClickRad: Double?
        get() {
            val mm = clickValue.toNumber()?.takeIf { it > 0 } ?: return null
            val at = clickAtM.toNumber()?.takeIf { it > 0 } ?: return null
            return mm / 1000 / at
        }

    /** The diopter's geometry as numbers, typical values where a field is blank or unreadable. */
    val diopterGeometry: DiopterGeometry
        get() {
            fun mm(v: String, d: Double) = v.toNumber()?.takeIf { it > 0 } ?: d
            return DiopterGeometry(
                eyeToPeepMm = mm(eyeToPeepMm, 45.0),
                peepToRingMm = sightPositions.firstNotNullOfOrNull { it.peepToRingMm.toNumber()?.takeIf { v -> v > 0 } } ?: 850.0,
                peepMm = mm(peepMm, 1.1),
                ringInnerMm = mm(ringInnerMm, 4.0),
                ringOuterMm = mm(ringOuterMm, 6.0).coerceAtLeast(mm(ringInnerMm, 4.0)),
                tunnelThreadMm = tunnelThreadMm.toDouble(),
            )
        }

    /** The unit corrections are shown in: the turret's, or clicks on a diopter. */
    val scale: Scale
        get() = if (sightType == SightType.DIOPTER) Scale(CLICKS, diopterClickRad ?: DEFAULT_DIOPTER_CLICK_RAD, 0)
        else Scale(turretUnit.label, turretUnit.radians, if (turretUnit == TurretUnit.MRAD) 2 else 1)

    val elevationTurret: Turret
        get() = if (sightType == SightType.DIOPTER) Turret(scale.radians, 1.0, factor(turretFactor))
        else Turret(turretUnit.radians, clickValue.toNumber()?.takeIf { it > 0 }, factor(turretFactor))

    /** The same click and correction as elevation. */
    val windageTurret: Turret get() = elevationTurret

    /** Impact shift (up, right) in [turretUnit] against the zero while the suppressor is not as zeroed; null when it is. */
    fun suppressorShift(): Pair<Double, Double>? {
        if (!suppressor || suppressorMounted == zeroSuppressed) return null
        val up = suppressorShiftUp.toNumber() ?: 0.0
        val right = suppressorShiftRight.toNumber() ?: 0.0
        return if (up == 0.0 && right == 0.0) null else Pair(up, right)
    }

    /** Zeroing in the other state: the shift is now measured from there, so it changes sign. */
    fun withZeroSuppressed(suppressed: Boolean): WeaponProfile {
        if (suppressed == zeroSuppressed) return this
        fun flip(v: String) = v.trim().let { if (it.isEmpty() || it.trimStart('-').replace(',', '.').toDoubleOrNull() == 0.0) it else if (it.startsWith("-")) it.removePrefix("-") else "-$it" }
        return copy(zeroSuppressed = suppressed, suppressorShiftUp = flip(suppressorShiftUp), suppressorShiftRight = flip(suppressorShiftRight))
    }

    fun measuredVelocity(ammo: AmmoProfile): String? = muzzleVelocities[ammo.id]?.takeIf { it.isNotBlank() }

    fun muzzleVelocityFor(ammo: AmmoProfile): String = measuredVelocity(ammo) ?: ammo.muzzleVelocity

    fun withMeasuredVelocity(ammo: AmmoProfile, mps: String): WeaponProfile =
        copy(muzzleVelocities = if (mps.isBlank()) muzzleVelocities - ammo.id else muzzleVelocities + (ammo.id to mps))
}

@Serializable
data class AmmoProfile(
    val id: String = newId(),
    val name: String = "New load",
    val cartridge: String = "",
    val dragType: DragType = DragType.G7,
    val bc: String = "0.25",
    val bcByModel: Map<DragType, String> = emptyMap(),
    val customCurve: String = "",
    val massGr: String = "175",
    val diameterMm: String = "7.82",
    val lengthMm: String = "",
    val muzzleVelocity: String = "800",
    val testBarrelCm: String = "",
    val powderSensitivity: String = "",
    val powderReferenceTemp: String = "21",
    val velocitySd: String = "",
    val notes: String = "",
)

/** Switches the drag model without carrying the BC across, as on Android. */
fun AmmoProfile.withDragType(type: DragType): AmmoProfile {
    if (type == dragType) return this
    val known = if (dragType == DragType.CUSTOM || bc.isBlank()) bcByModel else bcByModel + (dragType to bc)
    return copy(dragType = type, bcByModel = known, bc = known[type].orEmpty())
}

@Serializable
data class Conditions(
    val temperatureC: String = "15",
    val pressureHpa: String = "1013.25",
    val pressureIsQnh: Boolean = true,
    val altitudeM: String = "0",
    val humidityPct: String = "50",
    val windSpeed: String = "0",
    /** Where the wind blows from, degrees clockwise from the line of fire (0 = from the target). */
    val windFromDeg: String = "90",
    val windDialNorthUp: Boolean = false,
    val lookAngleDeg: String = "0",
    val cantDeg: String = "0",
    val coriolis: Boolean = false,
    val latitudeDeg: String = "52",
    val azimuthDeg: String = "0",
    val spinDrift: Boolean = true,
    val aerodynamicJump: Boolean = true,
    val maxRangeM: String = "1000",
    val stepM: String = "50",
    val targetRangeM: String = "",
    val targetMoving: Boolean = false,
    val targetSpeedMps: String = "0",
    val targetDirectionDeg: String = "90",
    val targetWidthCm: String = "50",
    val targetHeightCm: String = "50",
    /** Android's target shape (RECTANGLE / DIAMOND / CIRCLE), kept so a save here does not drop it. */
    val targetShape: String = "RECTANGLE",
    val windMinMps: String = "",
    val windMaxMps: String = "",
    val windUncertaintyMps: String = "1",
    val rangeUncertaintyM: String = "5",
    /** Shooting through an opening (Android Target tab); kept so a save here does not drop them. */
    val openingDistanceM: String = "",
    val openingWidthCm: String = "",
    val openingHeightCm: String = "",
    val openingMarginCm: String = "",
)

@Serializable
data class SavedTarget(
    val id: String = newId(),
    val name: String = "",
    val rangeM: String = "",
    val lookAngleDeg: String = "0",
    val azimuthDeg: String = "0",
    val moving: Boolean = false,
    val speedMps: String = "0",
    val directionDeg: String = "90",
    val widthCm: String = "50",
    val heightCm: String = "50",
    val shape: String = "RECTANGLE",
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Serializable
data class Correction(val dialElevation: Boolean = false, val dialWindage: Boolean = false) {
    companion object {
        /** Tree reticles and red dots or holographic sights hold both axes; a diopter dials both; other reticles dial elevation. */
        fun defaultFor(reticleId: String) = when {
            reticleId == DIOPTER_KEY -> Correction(dialElevation = true, dialWindage = true)
            reticleId.endsWith("-tree") || reticleId.startsWith("rd-") || reticleId.startsWith("holo-") -> Correction()
            else -> Correction(dialElevation = true)
        }

        /** The settings key a diopter's corrections are stored under, as on Android. */
        const val DIOPTER_KEY = "diopter"
    }
}

@Serializable
data class UiSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val tabsAtTop: Boolean = false,
    val subTabsAtTop: Boolean = false,
    val keepScreenOn: Boolean = false,
    val locationSetsLatitude: Boolean = true,
    val pressureSource: PressureSource = PressureSource.NONE,
    val checkUpdateOnStart: Boolean = false,
    val corrections: Map<String, Correction> = emptyMap(),
) {
    fun correction(reticleId: String): Correction = corrections[reticleId] ?: Correction.defaultFor(reticleId)
}

/** Everything the app stores; also the export/import file format, shared with Android. */
@Serializable
data class AppData(
    val version: Int = CURRENT_VERSION,
    val weapons: List<WeaponProfile> = emptyList(),
    val ammo: List<AmmoProfile> = emptyList(),
    val activeWeaponId: String? = null,
    val conditions: Conditions = Conditions(),
    val targets: List<SavedTarget> = emptyList(),
    val activeTargetId: String? = null,
    val ui: UiSettings = UiSettings(),
    val modifiedAt: Long = 0,
) {
    val activeWeapon: WeaponProfile? get() = weapons.find { it.id == activeWeaponId } ?: weapons.firstOrNull()

    fun ammoFor(weapon: WeaponProfile): AmmoProfile? = ammo.find { it.id == weapon.ammoId }

    /** This copy's rifles, loads and settings with [device]'s conditions, targets and rifle picked (not synced). */
    fun withLocal(device: AppData): AppData = copy(
        conditions = device.conditions,
        targets = device.targets,
        activeTargetId = device.activeTargetId,
        activeWeaponId = device.activeWeaponId?.takeIf { id -> weapons.any { it.id == id } } ?: weapons.firstOrNull()?.id,
    )

    /**
     * The first cloud copy after signing in on this device, as on Android (Models.mergedWithCloud): rifles and loads
     * from both sides are kept (the cloud's wins for the same id), the untouched sample is dropped, the cloud's
     * settings are taken; null when the cloud copy already has everything (then it is taken as it is).
     */
    fun mergedWithCloud(cloud: AppData): AppData? {
        fun <T> union(remote: List<T>, local: List<T>, id: (T) -> String, isSample: (T) -> Boolean): List<T> {
            val ids = remote.map(id).toSet()
            return remote + local.filter { id(it) !in ids && !isSample(it) }
        }
        val sample = sample()
        val sampleWeapon = sample.weapons.single().copy(id = "", ammoId = null)
        val sampleAmmo = sample.ammo.single().copy(id = "")
        val weapons = union(cloud.weapons, this.weapons, { it.id }, { it.copy(id = "", ammoId = null) == sampleWeapon })
        val ammo = union(cloud.ammo, this.ammo, { it.id }, { it.copy(id = "") == sampleAmmo })
        if (weapons == cloud.weapons && ammo == cloud.ammo) return null
        val ammoIds = ammo.map { it.id }.toSet()
        return cloud.copy(
            weapons = weapons.map { if (it.ammoId != null && it.ammoId !in ammoIds) it.copy(ammoId = null) else it },
            ammo = ammo,
        )
    }

    companion object {
        /** Same as on Android; see DataMigration.kt. */
        const val CURRENT_VERSION = 2

        fun sample(): AppData {
            val ammo = AmmoProfile(
                name = "Sierra MatchKing 175 gr",
                dragType = DragType.G7,
                bc = "0.243",
                massGr = "175",
                diameterMm = "7.82",
                lengthMm = "31.5",
                muzzleVelocity = "790",
            )
            val weapon = WeaponProfile(name = ".308 rifle", caliber = ".308 Win", ammoId = ammo.id)
            return AppData(weapons = listOf(weapon), ammo = listOf(ammo), activeWeaponId = weapon.id)
        }
    }
}
