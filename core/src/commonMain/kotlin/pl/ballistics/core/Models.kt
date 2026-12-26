package pl.ballistics.core

import kotlinx.serialization.Serializable
import kotlin.math.pow
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/*
 * The app's data, shared by the Android app and the web version, so both read and write every field: the local
 * store, the export file and the synced cloud copy (users/{uid}) have one format. Labels are the apps' own (Android
 * string resources, the web's Strings.kt). Format changes go through [DataMigration] and [AppData.CURRENT_VERSION].
 */

/** A number as typed: blank or unreadable is null; a decimal comma is read as a point. */
internal fun String.toNumber(): Double? = trim().replace(',', '.').toDoubleOrNull()

/**
 * The unit marked on a scope's turrets; SMOA is shooter's MOA (1 in at 100 yd).
 * [reticleUnit] is the reticle unit it goes with; [decimals] is how finely angles in this unit are shown.
 */
enum class TurretUnit(val label: String, val radians: Double, val reticleUnit: AngularUnit, val defaultClick: String, val decimals: Int) {
    MRAD("MRAD", Units.MRAD, AngularUnit.MRAD, "0.1", 2),
    MOA("MOA", Units.MOA, AngularUnit.MOA, "0.25", 1),
    SMOA("SMOA", Units.SMOA, AngularUnit.MOA, "0.25", 1),
}

/**
 * How corrections are counted and shown: in the turret's marked unit, or for a diopter in clicks.
 * [radians] is one [label] unit; [defaultClick] is the click a new turret in this unit starts with.
 */
data class TurretScale(val label: String, val radians: Double, val decimals: Int, val defaultClick: String)

/** G1…RA4 map to the standard drag functions; CUSTOM uses a pasted Cd(Mach) curve. */
enum class DragType { G1, G7, G2, G5, G6, G8, GI, GS, RA4, CUSTOM }

@OptIn(ExperimentalUuidApi::class)
fun newId(): String = Uuid.random().toString()

/** A turret correction as typed; blank, unreadable or not positive is 1. */
private fun factor(text: String): Double = text.toNumber()?.takeIf { it > 0 } ?: 1.0

/** A named rear aperture to front ring distance, e.g. for one position; at most [MAX] per rifle, names up to [NAME_LENGTH]. */
@Serializable
data class SightPosition(val name: String = "", val peepToRingMm: String = "") {
    companion object {
        const val MAX = 3
        const val NAME_LENGTH = 20
    }
}

/** The unit label of a diopter's corrections, which are counted in clicks. */
const val CLICKS = "clicks"

/** A typical match diopter click, 1 mm at 50 m (Anschütz 7002/20, Feinwerkbau), used until one is typed. */
const val DEFAULT_DIOPTER_CLICK_RAD = 0.001 / 50

/** Typical change of muzzle velocity with powder temperature, used when a load gives none: 0.5 m/s per °C (Prof. Ejsmond). */
const val STANDARD_POWDER_SENSITIVITY = 0.5

/*
 * Numeric fields are kept as text so the editors can hold half-typed values
 * ("0," while typing "0,5"). They are parsed by Calculator.
 */

/** A rifle with its scope and mount; the zero belongs here because it depends on all three. */
@Serializable
data class WeaponProfile(
    val id: String = newId(),
    val name: String = "New rifle",
    val caliber: String = "",
    val twistIn: String = "10",
    val rightHandTwist: Boolean = true,
    /** Stored in cm whatever unit the editor shows. */
    val barrelLengthCm: String = "",
    /** The editor shows the barrel length in inches; off, in cm. */
    val barrelInches: Boolean = true,

    val sightType: SightType = SightType.SCOPE,
    val scopeName: String = "",
    val turretUnit: TurretUnit = TurretUnit.MRAD,
    /** One click in [turretUnit]; on a diopter, how far one click moves the impact in mm at [clickAtM]. */
    val clickValue: String = "0.1",
    /** Diopter only: the distance its click is given for, as makers state it ("1 mm at 50 m"). */
    val clickAtM: String = "50",
    /*
     * Diopter only: the sight's geometry, for the sight picture on the Target tab (all in mm). In the rifle: the front
     * tunnel's insert thread (M18 or M22), the ranges of the adjustable rear aperture and front ring, and up to three
     * named rear aperture to ring distances (e.g. one per position), the eye to the rear aperture, the rear aperture's
     * hole and a plain ring's hole and outer edge. All typed in the rifle editor only: the sliders beside the sight
     * picture try other sizes (a [DiopterGeometry] kept while the app runs) without changing the rifle (Krzysiek).
     */
    val tunnelThreadMm: Int = 18,
    val peepMinMm: String = "0.5",
    val peepMaxMm: String = "3.0",
    // A plain ring insert (Krzysiek's: 4.0 mm hole, 1 mm thick, so 4/6 mm) or an adjustable iris, whose hole and outer
    // edge each have their own range (his defaults after AHG 9750 Duo-Iris, 2.8–4.8 / 6.4–9.0 mm: 2.8–4.8 and 4.8–9).
    val ringIris: Boolean = false,
    val ringInnerMinMm: String = "2.8",
    val ringInnerMaxMm: String = "4.8",
    val ringOuterMinMm: String = "4.8",
    val ringOuterMaxMm: String = "9.0",
    val sightPositions: List<SightPosition> = listOf(SightPosition("Prone", "850")),
    /** About 4–5 cm is what shooters are advised (Krzysiek). */
    val eyeToPeepMm: String = "45",
    val peepMm: String = "1.1",
    val ringInnerMm: String = "4.0",
    val ringOuterMm: String = "6.0",
    /** Turret correction: what the turrets really move per marked unit, measured ÷ dialled; blank is 1. */
    val turretFactor: String = "",
    val sightHeightCm: String = "4.5",
    val reticleId: String = "mrad-hash",
    /** The finest step of the scope's reticle scale, in the reticle's unit; blank uses the reticle's own. */
    val reticleGraduation: String = "",
    val focalPlane: FocalPlane = FocalPlane.FFP,
    /** SFP only: magnification at which the reticle subtensions are true. */
    val calibratedMagnification: String = "10",
    val minMagnification: String = "1",
    val maxMagnification: String = "25",

    val zeroRangeM: String = "100",
    val zeroTemperatureC: String = "15",
    val zeroPressureHpa: String = "1013.25",
    /** The zero pressure is QNH, reduced to station pressure with [zeroAltitudeM]; off, it is station pressure. */
    val zeroPressureIsQnh: Boolean = false,
    val zeroAltitudeM: String = "0",

    /** The rifle has a suppressor; the rest of these fields count only then. */
    val suppressor: Boolean = false,
    /** The suppressor is on now. */
    val suppressorMounted: Boolean = true,
    /** The zero was shot with the suppressor on. */
    val zeroSuppressed: Boolean = true,
    /** Where the impact goes in the state the rifle was not zeroed in, against the zero, in [turretUnit]: up and right positive. */
    val suppressorShiftUp: String = "",
    val suppressorShiftRight: String = "",

    /** Ammunition this rifle is zeroed with. */
    val ammoId: String? = null,
    /** Extreme spread of a 5-shot group in MOA; used for the hit probability. */
    val groupMoa: String = "",
    /** Muzzle velocity measured with this rifle, by ammo id; it overrides the load's reference velocity. */
    val muzzleVelocities: Map<String, String> = emptyMap(),
) {
    /** Impact shift (up, right) in [turretUnit] against the zero while the suppressor is not as zeroed; null when it is. */
    fun suppressorShift(): Pair<Double, Double>? {
        if (!suppressor || suppressorMounted == zeroSuppressed) return null
        val up = suppressorShiftUp.trim().replace(',', '.').toDoubleOrNull() ?: 0.0
        val right = suppressorShiftRight.trim().replace(',', '.').toDoubleOrNull() ?: 0.0
        return if (up == 0.0 && right == 0.0) null else Pair(up, right)
    }

    /** Zeroing in the other state: the shift is now measured from there, so it changes sign. */
    fun withZeroSuppressed(suppressed: Boolean): WeaponProfile {
        if (suppressed == zeroSuppressed) return this
        fun flip(v: String) = v.trim().let { if (it.isEmpty() || it.trimStart('-').replace(',', '.').toDoubleOrNull() == 0.0) it else if (it.startsWith("-")) it.removePrefix("-") else "-$it" }
        return copy(zeroSuppressed = suppressed, suppressorShiftUp = flip(suppressorShiftUp), suppressorShiftRight = flip(suppressorShiftRight))
    }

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
    val turretScale: TurretScale
        get() = if (sightType == SightType.DIOPTER) {
            TurretScale(CLICKS, diopterClickRad ?: DEFAULT_DIOPTER_CLICK_RAD, 0, "1")
        } else {
            TurretScale(turretUnit.label, turretUnit.radians, turretUnit.decimals, turretUnit.defaultClick)
        }

    val elevationTurret: Turret
        get() = if (sightType == SightType.DIOPTER) {
            Turret(turretScale.radians, 1.0, factor(turretFactor))
        } else {
            Turret(turretUnit.radians, clickValue.toNumber()?.takeIf { it > 0 }, factor(turretFactor))
        }

    /** The same click and correction as elevation: a different windage turret is too rare to ask about. */
    val windageTurret: Turret get() = elevationTurret

    fun measuredVelocity(ammo: AmmoProfile): String? = muzzleVelocities[ammo.id]?.takeIf { it.isNotBlank() }

    /** The velocity the solver uses: measured with this rifle if known, else the load's reference velocity. */
    fun muzzleVelocityFor(ammo: AmmoProfile): String = measuredVelocity(ammo) ?: ammo.muzzleVelocity

    fun withMeasuredVelocity(ammo: AmmoProfile, mps: String): WeaponProfile =
        copy(muzzleVelocities = if (mps.isBlank()) muzzleVelocities - ammo.id else muzzleVelocities + (ammo.id to mps))
}

@Serializable
data class AmmoProfile(
    val id: String = newId(),
    val name: String = "New load",
    /** Cartridge name such as "6.5 Creedmoor"; empty means any cartridge with this bullet diameter. */
    val cartridge: String = "",
    val dragType: DragType = DragType.G7,
    /** BC for [dragType]; a number for one drag model is meaningless for another. */
    val bc: String = "0.25",
    /** BCs entered or loaded for the other drag models, restored when the model is switched back. */
    val bcByModel: Map<DragType, String> = emptyMap(),
    val customCurve: String = "",
    val massGr: String = "175",
    val diameterMm: String = "7.82",
    val lengthMm: String = "",
    /** Reference velocity: from the box, or a chronograph, in a barrel of [testBarrelCm]. */
    val muzzleVelocity: String = "800",
    val testBarrelCm: String = "",
    /** m/s per °C; empty uses [STANDARD_POWDER_SENSITIVITY], 0 means the velocity doesn't change. */
    val powderSensitivity: String = "",
    /** Temperature the reference velocity was measured at; factory data is for 21 °C (SAAMI, CIP). */
    val powderReferenceTemp: String = "21",
    /** Shot-to-shot standard deviation of the muzzle velocity; used for the hit probability. */
    val velocitySd: String = "",
    val notes: String = "",
)

/**
 * Switches the drag model without carrying the BC across: a G7 BC read as G1
 * (or the other way round) would be off by a factor of about two. The BC known
 * for the new model is restored, otherwise the field is left empty to be filled in.
 */
fun AmmoProfile.withDragType(type: DragType): AmmoProfile {
    if (type == dragType) return this
    val known = if (dragType == DragType.CUSTOM || bc.isBlank()) bcByModel else bcByModel + (dragType to bc)
    return copy(dragType = type, bcByModel = known, bc = known[type].orEmpty())
}

/** Conditions at the firing point and table settings, shared by all profiles. */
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
    /** The wind dial is shown north-up, as in weather forecasts; the stored value stays relative. */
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
    /** The distance picked on the target screen; blank picks the middle of the table. */
    val targetRangeM: String = "",
    /** Moving target: its speed and the direction it moves, degrees from the line of fire (90 = to the right). */
    val targetMoving: Boolean = false,
    val targetSpeedMps: String = "0",
    val targetDirectionDeg: String = "90",
    val targetWidthCm: String = "50",
    val targetHeightCm: String = "50",
    /** For the hit probability; a circle's diameter is [targetWidthCm]. */
    val targetShape: TargetShape = TargetShape.RECTANGLE,
    /** Lightest and strongest wind expected; the forecast fills them in. Blank means not given. */
    val windMinMps: String = "",
    val windMaxMps: String = "",
    /** The forecast's swing of the wind direction, degrees from the line of fire like [windFromDeg]; blank when not given. */
    val windFromMinDeg: String = "",
    val windFromMaxDeg: String = "",
    /** How well the wind and the distance are known (1 σ), for the hit probability. */
    val windUncertaintyMps: String = "1",
    val rangeUncertaintyM: String = "5",
    /**
     * An opening the shot goes through (window, loophole, gap in cover): its distance from the muzzle, blank when there
     * is none, its size, and the extra room to leave around the bullet (blank: 2.5 calibres).
     */
    val openingDistanceM: String = "",
    val openingWidthCm: String = "",
    val openingHeightCm: String = "",
    val openingMarginCm: String = "",
) {
    /** Everything the table depends on; the target settings are solved on the target screen. */
    fun withoutTarget(): Conditions {
        val d = Conditions()
        return copy(
            targetRangeM = d.targetRangeM, targetMoving = d.targetMoving, targetSpeedMps = d.targetSpeedMps, targetDirectionDeg = d.targetDirectionDeg,
            targetWidthCm = d.targetWidthCm, targetHeightCm = d.targetHeightCm, targetShape = d.targetShape, windMinMps = d.windMinMps,
            windMaxMps = d.windMaxMps, windFromMinDeg = d.windFromMinDeg, windFromMaxDeg = d.windFromMaxDeg, windUncertaintyMps = d.windUncertaintyMps, rangeUncertaintyM = d.rangeUncertaintyM,
            openingDistanceM = d.openingDistanceM, openingWidthCm = d.openingWidthCm, openingHeightCm = d.openingHeightCm,
            openingMarginCm = d.openingMarginCm,
        )
    }

    /** The conditions with [t]'s distance, angles, motion, size and shape. */
    fun withTarget(t: SavedTarget) = copy(
        targetRangeM = t.rangeM, lookAngleDeg = t.lookAngleDeg, azimuthDeg = t.azimuthDeg,
        targetMoving = t.moving, targetSpeedMps = t.speedMps, targetDirectionDeg = t.directionDeg, targetWidthCm = t.widthCm, targetHeightCm = t.heightCm,
        targetShape = t.shape,
    )
}

/** A target on the range card: where it is and how it moves, recalled from a sub-tab of the target screen. */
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
    val shape: TargetShape = TargetShape.RECTANGLE,
) {
    /** This target with the values currently set in [c]. */
    fun from(c: Conditions) = copy(
        rangeM = c.targetRangeM, lookAngleDeg = c.lookAngleDeg, azimuthDeg = c.azimuthDeg,
        moving = c.targetMoving, speedMps = c.targetSpeedMps, directionDeg = c.targetDirectionDeg, widthCm = c.targetWidthCm, heightCm = c.targetHeightCm,
        shape = c.targetShape,
    )
}

/** Shape of the target the hit probability is worked out for; unknown values from newer versions read as a rectangle. */
enum class TargetShape {
    RECTANGLE,
    DIAMOND,
    CIRCLE,
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

/** Where the app's colours come from. */
enum class ColorSource {
    /** The phone's Material You colours (Android 12 and later; Material's defaults before). */
    SYSTEM,
    /** Greys only. */
    NEUTRAL,
    /** Built from the orange of the KGW Labs logo. */
    KGW,
}

/** How far the section cards stand out from the page, from the strongest; one of Material's surface container tones. */
enum class CardShade {
    STRONG,
    MEDIUM,
    SOFT,
    SUBTLE,
    INVERSE,
}

/** How the app looks; synced with the profiles. */
@Serializable
data class UiSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val colors: ColorSource = ColorSource.SYSTEM,
    /** Section card background in the light theme. */
    val cardShadeLight: CardShade = CardShade.SUBTLE,
    /** Section card background in the dark theme. */
    val cardShadeDark: CardShade = CardShade.SUBTLE,
    val tabsAtTop: Boolean = false,
    val subTabsAtTop: Boolean = false,
    val keepScreenOn: Boolean = false,
    /** The wind bracket's lightest and strongest wind as marks beside the aim point in the target lens. */
    val windBracketOnLens: Boolean = true,
    /** The wind flag (speed, forecast range and direction) in the upper left of the target lens. */
    val windFlagOnLens: Boolean = true,
    /** Charts in the target tools and the Charts card; off saves the work of drawing them. */
    val showCharts: Boolean = true,
    /** Single charts turned off under [showCharts]. */
    val hiddenCharts: Set<ChartKind> = emptySet(),
    /** A location fix (forecast, compass) also sets the latitude for Coriolis. */
    val locationSetsLatitude: Boolean = true,
    /** Where the altitude comes from; it can always be typed in as well. */
    val altitudeSource: AltitudeSource = AltitudeSource.TERRAIN,
    /** The forecast shows wind directions as true bearings, north up; otherwise relative to the line of fire, as a clock. */
    val forecastTrueBearing: Boolean = false,
    /** Where the button under the pressure on the conditions screen reads the station pressure from. */
    val pressureSource: PressureSource = PressureSource.NONE,
    /** How the forecast's 10 m wind is brought down to the line of fire; the forecast dialog and Refresh both use it. */
    val forecastHeight: WindHeight = WindHeight.OPEN,
    /** The forecast also fills temperature and humidity, and QNH unless a pressure source is set (the sensor wins). */
    val forecastFillAtmosphere: Boolean = false,
    /** Refresh the conditions when the app starts and the last refresh is older than [refreshMaxAgeHours]. */
    val refreshOnStart: Boolean = false,
    val refreshMaxAgeHours: Int = 3,
    /** After a refresh, the wind flag, elevation turret and windage hold light up for a moment. */
    val highlightRefreshed: Boolean = false,
    /** Where the Compass button on Conditions takes the direction of fire from. */
    val compassSource: CompassSource = CompassSource.PHONE,
    /** What the target map shows: imagery, imagery with OSM roads and names, or the OSM map. */
    val mapLayer: MapLayer = MapLayer.HYBRID,
    /** Look for a newer release each time the app starts. */
    val checkUpdateOnStart: Boolean = false,
    /** Per reticle design (Reticles.designKey): which corrections the target screen advises dialing; the rest are held. */
    val corrections: Map<String, Correction> = emptyMap(),
) {
    /** The charts to draw (and work out). */
    val charts: Set<ChartKind> get() = if (showCharts) ChartKind.entries.toSet() - hiddenCharts else emptySet()

    fun correction(reticleId: String): Correction = corrections[reticleId] ?: Correction.defaultFor(reticleId)
}

/** The charts on the target screen, each of which can be turned off in Settings. */
enum class ChartKind {
    BRACKET_DIRECTION,
    RANGE_ERROR,
    HIT_RANGE,
    WIND_SPEED,
    WIND_DIRECTION,
    SPIN_DRIFT,
    AZIMUTH_WINDAGE,
    AZIMUTH_ELEVATION,
    ;

    companion object {
        /** The charts on the Charts card; the others sit in their tools. */
        val card = setOf(WIND_SPEED, WIND_DIRECTION, SPIN_DRIFT, AZIMUTH_WINDAGE, AZIMUTH_ELEVATION)
    }
}

/** Where the button under the pressure reads the station pressure from. */
enum class PressureSource {
    NONE,
    GARMIN,
    PHONE,
}

/** The background of the target map (Android's MapStyles). */
enum class MapLayer {
    PHOTO,
    HYBRID,
    MAP,
}

/** Where the direction of fire comes from: the phone's compass, or the Garmin watch's (pointed at the target, START). */
enum class CompassSource {
    PHONE,
    GARMIN,
}

/** Where the altitude of the firing point comes from. */
enum class AltitudeSource {
    /** Terrain height at the location from an elevation model: GUGiK's 1 m lidar model in Poland, Copernicus elsewhere. Needs the network. */
    TERRAIN,
    /** The phone's own GPS, converted to height above sea level; works offline. */
    GPS,
}

/** Forecast wind is for 10 m; near the ground it is slower. Power-law factors for a ~2 m line of fire. */
enum class WindHeight(val factor: Double) {
    FORECAST(1.0),
    OPEN((2.0 / 10).pow(1.0 / 7)),
    ROUGH((2.0 / 10).pow(0.25)),
}

/** Whether to dial each axis on the turrets or hold it on the reticle. */
@Serializable
data class Correction(val dialElevation: Boolean = false, val dialWindage: Boolean = false) {
    companion object {
        /**
         * Tree reticles and red dot / holographic marks are made for holding both; on a diopter both are dialed
         * (ISSF shooters click); on the other reticles elevation is dialed and wind held.
         */
        fun defaultFor(reticleId: String) = when {
            reticleId == DIOPTER_KEY -> Correction(dialElevation = true, dialWindage = true)
            reticleId.endsWith("-tree") || reticleId.startsWith("rd-") || reticleId.startsWith("holo-") -> Correction()
            else -> Correction(dialElevation = true)
        }

        /** A diopter has no reticle; its dial-or-hold choice is kept under this key, and both axes are dialed. */
        const val DIOPTER_KEY = "diopter"
    }
}

/** Everything the app stores; also the export/import file format. */
@Serializable
data class AppData(
    /** The data format; see [DataMigration] for what changed in each. */
    val version: Int = CURRENT_VERSION,
    val weapons: List<WeaponProfile> = emptyList(),
    val ammo: List<AmmoProfile> = emptyList(),
    val activeWeaponId: String? = null,
    val conditions: Conditions = Conditions(),
    val targets: List<SavedTarget> = emptyList(),
    /** The range-card target being edited; changes on the target screen are saved to it. */
    val activeTargetId: String? = null,
    val ui: UiSettings = UiSettings(),
    /** Wall-clock time of the last local edit; the newer copy wins when syncing. */
    val modifiedAt: Long = 0,
) {
    val activeWeapon: WeaponProfile? get() = weapons.find { it.id == activeWeaponId } ?: weapons.firstOrNull()

    fun ammoFor(weapon: WeaponProfile): AmmoProfile? = ammo.find { it.id == weapon.ammoId }

    /**
     * The first cloud copy after signing in on this device. Last-write-wins would let
     * whichever side was touched last replace the other, so a fresh install with the
     * sample rifle could wipe the profiles in the cloud. Instead rifles and loads from
     * both sides are kept (the cloud copy wins for the same id), the untouched sample is
     * dropped, and the cloud's settings are taken. The conditions, targets and the rifle
     * picked are this device's ([LocalData]), never the cloud's.
     */
    fun mergedWithCloud(cloud: AppData, now: Long): AppData {
        fun <T> union(remote: List<T>, local: List<T>, id: (T) -> String, isSample: (T) -> Boolean): List<T> {
            val ids = remote.map(id).toSet()
            return remote + local.filter { id(it) !in ids && !isSample(it) }
        }
        val sample = sample()
        val sampleWeapon = sample.weapons.single().copy(id = "", ammoId = null)
        val sampleAmmo = sample.ammo.single().copy(id = "")
        val weapons = union(cloud.weapons, this.weapons, { it.id }, { it.copy(id = "", ammoId = null) == sampleWeapon })
        val ammo = union(cloud.ammo, this.ammo, { it.id }, { it.copy(id = "") == sampleAmmo })
        // The rifle picked here stays picked if it is still there (on a fresh install it is the dropped sample).
        val local = localData()
        if (weapons == cloud.weapons && ammo == cloud.ammo) return cloud.withLocal(local)
        val ammoIds = ammo.map { it.id }.toSet()
        return cloud.copy(
            // A sample rifle that was kept would still point at the dropped sample load.
            weapons = weapons.map { if (it.ammoId != null && it.ammoId !in ammoIds) it.copy(ammoId = null) else it },
            ammo = ammo,
            modifiedAt = now,
        ).withLocal(local)
    }

    companion object {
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

/**
 * What stays on the device only, never backed up or synced: the conditions (weather, the target being set up), the
 * range-card targets and which rifle is picked. Only rifles, loads and settings are worth a backup (Krzysiek, 2026-12-26).
 */
@Serializable
data class LocalData(
    val activeWeaponId: String? = null,
    val conditions: Conditions = Conditions(),
    val targets: List<SavedTarget> = emptyList(),
    val activeTargetId: String? = null,
)

fun AppData.localData() = LocalData(activeWeaponId, conditions, targets, activeTargetId)

/** [this] with what [local] keeps on the device. */
fun AppData.withLocal(local: LocalData) = copy(
    activeWeaponId = local.activeWeaponId?.takeIf { id -> weapons.any { it.id == id } } ?: activeWeaponId ?: weapons.firstOrNull()?.id,
    conditions = local.conditions,
    targets = local.targets,
    activeTargetId = local.activeTargetId?.takeIf { id -> local.targets.any { it.id == id } },
)

/** The part that is backed up and synced: everything but [LocalData]; equal when nothing worth a backup changed. */
fun AppData.shared() = copy(activeWeaponId = null, conditions = Conditions(), targets = emptyList(), activeTargetId = null, modifiedAt = 0)
