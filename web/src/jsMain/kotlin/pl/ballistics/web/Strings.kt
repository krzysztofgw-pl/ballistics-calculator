package pl.ballistics.web

/**
 * Every text the web app shows, in one place so a translation can be added later.
 * Wording follows the Android app's res/values/strings.xml.
 */
object S {
    const val tabProfiles = "Rifle"
    const val tabConditions = "Conditions"
    const val tabTable = "DOPE"
    const val tabTarget = "Target"
    const val titleSettings = "Settings"
    const val titleNewRifle = "New rifle"
    const val titleNewLoad = "New load"

    const val actionBack = "Back"
    const val actionSave = "Save"
    const val actionDelete = "Delete"
    const val actionCancel = "Cancel"
    const val actionEdit = "Edit"
    const val actionAddRifle = "Add rifle"
    const val actionAddLoad = "Add load"
    const val actionExport = "Export"
    const val actionImport = "Import"
    const val actionMyLocation = "Use my location"
    fun actionUseAngle(deg: String) = "Use $deg°"

    const val confirmDelete = "Delete this profile?"
    const val confirmImport = "Replace all profiles and settings on this device with the file?"
    fun imported(rifles: Int, loads: Int) = "Imported $rifles rifles and $loads loads"

    const val sectionRifles = "Rifles"
    const val sectionLoads = "Loads"
    const val sectionRifle = "Rifle"
    const val sectionScope = "Scope and mount"
    const val sectionZero = "Zero"
    const val sectionLoad = "Load"
    const val sectionBullet = "Bullet"
    const val sectionVelocity = "Velocity"
    const val sectionNotes = "Notes"
    const val sectionAtmosphere = "Atmosphere"
    const val sectionWind = "Wind"
    const val sectionShot = "Shot"
    const val sectionBallisticModel = "Ballistic model"
    const val sectionTarget = "Target"
    const val sectionInstall = "Install on the home screen"
    const val sectionAppearance = "Appearance"
    const val sectionCorrections = "Dial or hold"
    const val sectionBackup = "Export and import"
    const val sectionAbout = "About"

    const val labelName = "Name"
    const val labelCaliber = "Caliber"
    const val labelTwist = "Twist (1 turn in)"
    const val labelRightTwist = "Right-hand twist"
    const val labelScope = "Scope"
    const val labelTurretUnits = "Turret units"
    const val labelClickValue = "Click value"
    const val labelTurretCorrection = "Turret correction"
    const val turretCorrectionHint = "What the turret really moves per marked unit, from a tall-target test: measured ÷ dialled (dialled 10 MRAD, moved 9.8: 0.98). Blank is 1. SMOA is 1 in at 100 yd; an MOA turret that tests at about 0.955 is SMOA."
    fun factorLegend(factor: String) = "Turret correction ×$factor included."
    const val labelSightHeight = "Scope axis above bore axis"
    const val labelLoad = "Load"
    const val labelZeroRange = "Zero range"
    const val labelZeroTemperature = "Temperature"
    const val labelZeroPressure = "Pressure at zeroing"
    const val labelZeroAltitude = "Altitude at zeroing"
    const val labelRifleVelocity = "Muzzle velocity in this rifle (chronograph)"
    const val labelCartridge = "Cartridge"
    const val labelDragModel = "Drag model"
    const val dragCustom = "Custom Cd(Mach)"
    const val labelBc = "Ballistic coefficient"
    const val labelCustomCurve = "Drag curve: one Mach number and Cd per line"
    const val labelMass = "Weight"
    const val labelDiameter = "Diameter"
    const val labelBulletLength = "Bullet length (stability, spin drift)"
    const val labelMuzzleVelocity = "Muzzle velocity"
    const val labelTestBarrel = "in a barrel of"
    const val labelPowderSensitivity = "Powder temp sensitivity"
    const val labelAtTemperature = "at temperature"
    const val labelVelocitySd = "Velocity SD"
    const val hintNotes = "e.g. load data, lot, barrel length"

    const val labelTemperature = "Temperature"
    const val labelHumidity = "Humidity"
    const val labelPressure = "Pressure"
    const val labelAltitude = "Altitude"
    const val labelPressureKind = "Pressure type"
    const val optionQnh = "QNH"
    const val optionStation = "Station"
    const val labelWindSpeed = "Speed"
    const val labelWindFrom = "From"
    const val hintWindFrom = "Degrees clockwise from the line of fire: 0 from the target, 90 from the right, 270 from the left."
    const val labelLookAngle = "Shot angle"
    const val labelCant = "Cant"
    const val labelSpinDrift = "Spin drift"
    const val labelAeroJump = "Aerodynamic jump from crosswind"
    const val labelCoriolis = "Coriolis and Eötvös effects"
    const val labelLatitude = "Latitude"
    const val labelAzimuth = "Azimuth of fire"

    const val labelTableRange = "DOPE range"
    const val labelTableStep = "Step"
    val columns = listOf("m", "Drop cm", "Elev.", "Clicks", "Wind cm", "Wind.", "Clicks", "m/s", "J", "s", "Mach")
    fun summaryMuzzleVelocity(mps: Int) = "MV $mps m/s"
    fun summaryDensityAltitude(m: Int) = "density altitude $m m"
    fun summaryStability(sg: String) = "Sg $sg"
    const val warningUnstable = "Bullet is unstable (Sg < 1). Results are unreliable."
    const val warningMarginal = "Marginal stability (Sg < 1.4)."
    fun tableLegend(unit: String, click: String) = "Drop and drift in cm: where the bullet goes. Corrections in $unit: up unless marked ↓, R/L right/left. One click = $click $unit."

    // Sights, as on Android.
    const val labelSightType = "Sight"
    const val sightScope = "Scope"
    const val sightRedDot = "Red dot"
    const val sightHolo = "Holo"
    const val sightDiopter = "Diopter"
    const val labelSightName = "Sight name"
    const val labelSightHeightOpen = "Sight above bore axis"
    const val labelClickAt = "at"
    const val labelReticle = "Reticle"
    const val sectionDiopter = "Diopter"
    const val sectionPositions = "Rear aperture to ring"
    const val labelTunnel = "Front tunnel"
    const val labelPeepFrom = "Rear aperture"
    const val labelRangeTo = "to"
    const val labelEyeToPeep = "Eye to rear aperture"
    const val labelPeepInUse = "Aperture in use"
    const val labelRing = "Ring"
    const val ringFixed = "Fixed"
    const val ringIris = "Iris"
    const val labelRingInner = "Ring inside"
    const val labelRingOuter = "Ring outside"
    const val labelPositionName = "Name"
    const val labelDistanceShort = "Distance"
    const val actionAddPosition = "Add position"
    fun clicksPerRingAll(air: String, small: String, big: String) = "Clicks per ring: $air on the 10 m, $small on the 50 m, $big on the 300 m ISSF target."

    const val labelIssfTarget = "ISSF target"
    fun issfTarget(m: Int) = "$m m"
    const val labelDiopterHold = "Hold"
    const val diopterHoldBlack = "Black in ring"
    const val diopterHoldPeep = "Ring in aperture"
    fun diopterClickRing(mm: String, m: Int, clicks: String) = "1 click = $mm mm at $m m · $clicks clicks per ring"
    fun diopterShot(score: String, where: String) = "Black centred: $score · $where"
    fun ringsHigh(n: String) = "$n rings high"
    fun ringsLow(n: String) = "$n rings low"
    fun ringsRight(n: String) = "$n right"
    fun ringsLeft(n: String) = "$n left"
    const val ringsCentre = "centred"
    const val sectionSightPicture = "Sight picture"
    const val hintSightTrials = "Try other sizes here: they never change the rifle, whose sizes are typed in its editor."
    const val shortPeepToRing = "Aperture to ring"
    const val shortEyeToPeep = "Eye to aperture"
    const val actionResetSizes = "Rifle's sizes"
    const val actionUnlockRange = "Unlock range"
    const val actionResetTurrets = "Reset"
    fun orDial(up: String, right: String) = "Or dial $up, $right clicks"
    const val dialed = "dialed"
    const val holdOutsideWindow = "Hold point is outside the window."
    const val labelMagnifier = "Magnifier"
    fun holdBelow(v: String, unit: String) = "hold $v $unit below the dot"
    fun holdAbove(v: String, unit: String) = "hold $v $unit above the dot"

    // The bullet library, as on Android.
    const val sectionDataSource = "Data source"
    const val actionFactoryLoad = "Factory ammo"
    const val actionBullet = "Bullet for handload"
    const val titleBullets = "Bullets for handloads"
    const val titleFactoryLoads = "Factory ammo"
    const val labelLibraryCaliber = "Caliber"
    const val allCalibers = "All calibers"
    const val actionSearchLibrary = "Search maker or name"
    const val bulletNoVelocity = "no velocity"
    fun bulletLength(inch: String) = "$inch″"
    fun bulletTwist(inch: String) = "1:$inch″ twist"
    fun factoryLoadVelocity(mps: Int, cm: Int) = "$mps m/s, $cm cm barrel"
    const val libraryLoading = "The bullet library is loading…"
    const val libraryEmpty = "Nothing found."
    const val libraryCredit = "Community bullet database, CC BY-SA 4.0: github.com/krzysztofgw-pl/ballistics-bullets"

    // Sign-in and sync, as on Android.
    const val sectionSync = "Sync"
    const val actionSignInGoogle = "Sign in with Google"
    const val actionSignOut = "Sign out"
    fun confirmSignOut(email: String) = "Sign out $email?"
    const val syncSignedIn = "signed in"
    const val hintSync = "Rifles, loads and settings sync with the Android app and other browsers signed in to the same Google account. Conditions and targets stay on this device."
    const val syncNotConfigured = "Cloud sync is not configured in this build"
    const val syncSignInFailed = "Sign-in failed"
    const val syncFailed = "Sync failed. It tries again when the app is opened."
    const val syncUnreadable = "The cloud copy can't be read by this version. Reload the page; nothing is uploaded until then."

    const val labelTargetDistance = "Distance"
    const val labelMovingTarget = "Moving target"
    const val labelTargetSpeed = "Target speed"
    const val labelTargetCourse = "Course"
    const val labelElevation = "Elevation"
    const val labelWindage = "Windage"
    const val hold = "hold"
    const val right = "right"
    const val left = "left"
    fun dialClicks(clicks: Int) = "dial $clicks clicks"
    fun leadHint(m: String, side: String) = "Includes the lead of $m m to the $side."
    fun dropLine(drop: String, wind: String) = "Drop $drop cm, wind drift $wind cm"
    fun targetOutOfReach(m: Int) = "The bullet does not reach $m m."

    const val labelTheme = "Theme"
    const val themeSystem = "System"
    const val themeLight = "Light"
    const val themeDark = "Dark"
    const val labelElevationCorrection = "Elevation"
    const val labelWindageCorrection = "Windage"
    const val optionDial = "Dial"
    const val optionHold = "Hold"
    const val hintInstall = "In Safari tap Share, then Add to Home Screen. The app then opens full screen and works offline."
    const val hintBackup = "The same file as the Android app's Export: it imports there or in another browser. Import replaces the profiles and settings here."
    const val aboutWeb = "Web version of KGW Labs Ballistics, for phones without Android. It uses the same solver as the Android app. Garmin watch pressure, the weather forecast and maps are only in the Android app."

    const val errorNoWeapon = "Add a rifle profile on the Rifle tab."
    fun errorNoAmmo(rifle: String) = "Choose a load for $rifle."
    const val errorCannotSolve = "Cannot compute the trajectory"
    fun errorInvalid(field: String) = "Invalid value: $field"
    fun errorPositive(field: String) = "${field.replaceFirstChar { it.uppercase() }} must be greater than zero"
    const val errorStepTooSmall = "DOPE step is too small"
    fun errorBadCurveRow(row: String) = "Invalid drag curve row: $row"
    const val errorCurveTooShort = "The Cd curve needs at least two points (Mach Cd)"
    const val errorImport = "This file is not a Ballistics export"
    const val errorNoLocation = "Location is not available"

    const val fieldMass = "bullet weight"
    const val fieldDiameter = "diameter"
    const val fieldBc = "BC"
    const val fieldMuzzleVelocity = "muzzle velocity"
    const val fieldPowderSensitivity = "powder temperature sensitivity"
    const val fieldPowderReferenceTemp = "powder reference temperature"
    const val fieldSightHeight = "sight height"
    const val fieldZeroRange = "zero range"
    const val fieldAltitude = "altitude"
    const val fieldTemperature = "temperature"
    const val fieldPressure = "pressure"
    const val fieldHumidity = "humidity"
    const val fieldZeroPressure = "pressure at zeroing"
    const val fieldZeroAltitude = "altitude at zeroing"
    const val fieldZeroTemperature = "temperature at zeroing"
    const val fieldWindSpeed = "wind speed"
    const val fieldWindDirection = "wind direction"
    const val fieldLookAngle = "shot angle"
    const val fieldCant = "cant"
    const val fieldLatitude = "latitude"
    const val fieldAzimuth = "azimuth"
    const val fieldTableRange = "DOPE range"
    const val fieldTableStep = "DOPE step"

    /** The shared reticles' names by key ([pl.ballistics.core.Reticle.name]), as in the Android strings. */
    private val reticleNames = mapOf(
        "reticle_circle_dot" to "Circle dot, 65 + 2 MOA",
        "reticle_dlr_3" to "DLR-3",
        "reticle_dls_1" to "DLS-1 (MRAD)",
        "reticle_dls_3" to "DLS-3 (MOA)",
        "reticle_dot_1" to "Dot, 1 MOA",
        "reticle_dot_2" to "Dot, 2 MOA",
        "reticle_dot_3" to "Dot, 3 MOA",
        "reticle_duplex" to "Duplex, MOA",
        "reticle_duplex_mrad" to "Duplex, MRAD",
        "reticle_ebr_cqb" to "EBR-CQB",
        "reticle_family_dls_1_3" to "DLS-1 / DLS-3",
        "reticle_family_duplex" to "Duplex",
        "reticle_family_hash" to "Hash",
        "reticle_family_tree" to "Tree",
        "reticle_holo_dcr" to "DCR",
        "reticle_holo_dot" to "1-Reticle",
        "reticle_holo_ring_dot" to "0-Reticle",
        "reticle_holo_ring_four_dots" to "4-Reticle",
        "reticle_holo_ring_two_dots" to "2-Reticle",
        "reticle_mil_dot" to "Mil-Dot",
        "reticle_moa_hash" to "Hash, 2 MOA",
        "reticle_moa_tree" to "Tree, MOA",
        "reticle_mrad_hash" to "Hash, 0.2 MRAD",
        "reticle_mrad_tree" to "Tree, MRAD",
        "sight_diopter" to "Diopter",
    )

    fun reticle(key: String): String = reticleNames[key] ?: key
}
