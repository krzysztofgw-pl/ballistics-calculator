package pl.ballistics.web

import pl.ballistics.core.*
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import pl.ballistics.core.Cartridges
import pl.ballistics.core.FocalPlane
import pl.ballistics.core.IssfTarget
import pl.ballistics.core.Reticles
import pl.ballistics.core.SightType
import pl.ballistics.core.fixed
import kotlin.math.roundToInt

/** Rifles and loads: pick the active rifle, open a profile to edit it. */
object ProfilesScreen {

    fun render(root: HTMLElement) {
        val data = Store.data
        val active = data.activeWeapon
        root.card(S.sectionRifles) {
            data.weapons.forEach { w ->
                el("div", if (w.id == active?.id) "list-item active" else "list-item") {
                    el("span", "list-check") { if (w.id == active?.id) innerHTML = Icons.CHECK }
                    el("div", "list-text") {
                        el("div", "list-title", w.name)
                        el("div", "list-sub", listOfNotNull(w.caliber.ifBlank { null }, data.ammoFor(w)?.name).joinToString(" · "))
                    }
                    onclick = { e ->
                        // The Edit button inside the row opens the editor instead.
                        if ((e.target as? HTMLElement)?.closest("button") == null) {
                            Store.update { it.copy(activeWeaponId = w.id) }
                            App.closeEditor()
                        }
                        null
                    }
                    button(S.actionEdit, "btn text") { editWeapon(w, isNew = false) }
                }
            }
            button(S.actionAddRifle, "btn tonal") { editWeapon(WeaponProfile(ammoId = data.ammo.firstOrNull()?.id), isNew = true) }
        }
        root.card(S.sectionLoads) {
            // The active rifle's load is ticked; a tap on another load that fits the rifle picks it, as on Android.
            data.ammo.forEach { a ->
                val picked = active?.ammoId == a.id
                val fits = active != null && a.fits(active)
                el("div", if (picked) "list-item active" else if (fits) "list-item" else "list-item off") {
                    el("span", "list-check") { if (picked) innerHTML = Icons.CHECK }
                    if (fits && !picked) onclick = { e ->
                        if ((e.target as? HTMLElement)?.closest("button") == null) {
                            Store.update { d -> d.copy(weapons = d.weapons.map { if (it.id == active!!.id) it.copy(ammoId = a.id) else it }) }
                            App.closeEditor()
                        }
                        null
                    }
                    el("div", "list-text") {
                        el("div", "list-title", a.name)
                        el("div", "list-sub", listOf(a.cartridge, "${a.massGr} gr", "${a.dragType} ${if (a.dragType == DragType.CUSTOM) "" else a.bc}").filter { it.isNotBlank() }.joinToString(" · "))
                    }
                    button(S.actionEdit, "btn text") { editAmmo(a, isNew = false) }
                }
            }
            button(S.actionAddLoad, "btn tonal") { editAmmo(AmmoProfile(), isNew = true) }
        }
    }

    private fun editWeapon(initial: WeaponProfile, isNew: Boolean) = App.openEditor(if (isNew) S.titleNewRifle else initial.name) { root ->
        var w = initial
        root.card(S.sectionRifle) {
            textField(S.labelName, w.name) { w = w.copy(name = it) }
            row {
                textField(S.labelCaliber, w.caliber) { w = w.copy(caliber = it) }
                numberField(S.labelTwist, w.twistIn, "in") { w = w.copy(twistIn = it) }
            }
            switch(S.labelRightTwist, w.rightHandTwist) { w = w.copy(rightHandTwist = it) }
        }
        // Scope, red dot, holographic sight or diopter: the fields below follow the kind of sight, as on Android.
        lateinit var sightCards: HTMLElement
        fun sightFields() {
            sightCards.clear()
            sightCards.sightSection({ w }) { w = it }
        }
        root.card(S.sectionScope) {
            select(S.labelSightType, SightType.entries.map { it to sightLabel(it) }, w.sightType, wide = true) { v ->
                w = withSight(w, v)
                sightFields()
            }
        }
        sightCards = root.el("div")
        sightFields()
        root.card(S.sectionZero) {
            val loads = Store.data.ammo
            lateinit var velocity: org.w3c.dom.HTMLInputElement
            select(S.labelLoad, listOf<Pair<String?, String>>(null to "—") + loads.map { it.id to it.name }, w.ammoId) { id ->
                w = w.copy(ammoId = id)
                velocity.value = loads.find { it.id == id }?.let { w.measuredVelocity(it) }.orEmpty()
            }
            row {
                numberField(S.labelZeroRange, w.zeroRangeM, "m") { w = w.copy(zeroRangeM = it) }
                numberField(S.labelZeroTemperature, w.zeroTemperatureC, "°C") { w = w.copy(zeroTemperatureC = it) }
            }
            numberField(S.labelZeroPressure, w.zeroPressureHpa, "hPa") { w = w.copy(zeroPressureHpa = it) }
            lateinit var altitude: org.w3c.dom.HTMLInputElement
            fun showAltitude() { (altitude.closest("label") as? org.w3c.dom.HTMLElement)?.style?.display = if (w.zeroPressureIsQnh) "" else "none" }
            select(S.labelPressureKind, listOf(true to S.optionQnh, false to S.optionStation), w.zeroPressureIsQnh) {
                w = w.copy(zeroPressureIsQnh = it); showAltitude()
            }
            altitude = numberField(S.labelZeroAltitude, w.zeroAltitudeM, "m") { w = w.copy(zeroAltitudeM = it) }
            showAltitude()
            velocity = numberField(S.labelRifleVelocity, loads.find { it.id == w.ammoId }?.let { w.measuredVelocity(it) }.orEmpty(), "m/s") { v ->
                loads.find { it.id == w.ammoId }?.let { w = w.withMeasuredVelocity(it, v) }
            }
        }
        editorButtons(root, isNew, onSave = {
            // Sizes tried beside the sight picture give way to the rifle's own once it is saved, as on Android.
            TargetScreen.trials.remove(w.id)
            Store.update { d ->
                val list = if (isNew) d.weapons + w else d.weapons.map { if (it.id == w.id) w else it }
                d.copy(weapons = list, activeWeaponId = if (isNew) w.id else d.activeWeaponId)
            }
        }, onDelete = {
            Store.update { d -> d.copy(weapons = d.weapons.filterNot { it.id == w.id }) }
        })
    }

    private fun editAmmo(initial: AmmoProfile, isNew: Boolean): Unit = App.openEditor(if (isNew) S.titleNewLoad else initial.name) { root ->
        var a = initial
        // Factory ammo or a bullet for a handload from the community database fill the fields below, as on Android.
        root.card(S.sectionDataSource) {
            run {
                button(S.actionFactoryLoad, "btn tonal") {
                    pickFrom(
                        S.titleFactoryLoads,
                        BulletLibrary.factoryLoads.sortedWith(compareBy({ it.bullet.diameterIn }, { it.cartridge })),
                        label = { it.label },
                        group = { it.cartridge },
                        filters = BulletLibrary.factoryLoads.sortedBy { it.bullet.diameterIn }.map { it.cartridge }.distinct(),
                        matches = { load, f -> load.cartridge == f },
                        initialFilter = Cartridges.find(a.cartridge)?.name,
                        detail = {
                            listOfNotNull(
                                S.factoryLoadVelocity(it.muzzleVelocityMps.roundToInt(), it.testBarrelCm.roundToInt()),
                                it.bullet.g7?.let { g -> "G7 $g" } ?: it.bullet.g1?.let { g -> "G1 $g" },
                            ).joinToString(" · ")
                        },
                        onBack = { editAmmo(a, isNew) },
                    ) { load, _ -> editAmmo(a.withFactoryLoad(load), isNew) }
                }
                button(S.actionBullet, "btn tonal") {
                    val bullets = BulletLibrary.bullets
                    pickFrom(
                        S.titleBullets,
                        bullets,
                        label = { it.label },
                        group = { Cartridges.caliberName(it.diameterIn) },
                        filters = bulletFilters(bullets),
                        matches = { b, f -> Cartridges.find(f)?.let { Cartridges.sameDiameter(it.bulletDiameterIn, b.diameterIn) } ?: true },
                        initialFilter = Cartridges.find(a.cartridge)?.name,
                        detail = { b ->
                            listOfNotNull(
                                S.bulletNoVelocity,
                                b.g1?.let { "G1 $it" },
                                b.g7?.let { "G7 $it" },
                                b.lengthIn?.let { S.bulletLength(fixed(it, 3)) },
                                b.twistIn?.let { S.bulletTwist(if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()) },
                            ).joinToString(" · ")
                        },
                        onBack = { editAmmo(a, isNew) },
                    ) { b, filter -> editAmmo(a.withHandloadBullet(b).copy(cartridge = filter ?: a.cartridgeFor(b.diameterIn)), isNew) }
                }
            }
        }
        root.card(S.sectionLoad) {
            textField(S.labelName, a.name) { a = a.copy(name = it) }
            textField(S.labelCartridge, a.cartridge) { a = a.copy(cartridge = it) }
        }
        root.card(S.sectionBullet) {
            lateinit var bc: HTMLElement
            lateinit var curve: HTMLElement
            lateinit var bcInput: org.w3c.dom.HTMLInputElement
            fun showDrag() {
                bc.style.display = if (a.dragType == DragType.CUSTOM) "none" else ""
                curve.style.display = if (a.dragType == DragType.CUSTOM) "" else "none"
                bcInput.value = a.bc
            }
            select(S.labelDragModel, DragType.entries.map { it to if (it == DragType.CUSTOM) S.dragCustom else it.name }, a.dragType) {
                a = a.withDragType(it)
                showDrag()
            }
            bc = el("div") { bcInput = numberField(S.labelBc, a.bc) { a = a.copy(bc = it) } }
            curve = el("div") { textArea(S.labelCustomCurve, a.customCurve, "0.80 0.157") { a = a.copy(customCurve = it) } }
            showDrag()
            row {
                numberField(S.labelMass, a.massGr, "gr") { a = a.copy(massGr = it) }
                numberField(S.labelDiameter, a.diameterMm, "mm") { a = a.copy(diameterMm = it) }
            }
            numberField(S.labelBulletLength, a.lengthMm, "mm") { a = a.copy(lengthMm = it) }
        }
        root.card(S.sectionVelocity) {
            row {
                numberField(S.labelMuzzleVelocity, a.muzzleVelocity, "m/s") { a = a.copy(muzzleVelocity = it) }
                numberField(S.labelTestBarrel, a.testBarrelCm, "cm") { a = a.copy(testBarrelCm = it) }
            }
            row {
                numberField(S.labelPowderSensitivity, a.powderSensitivity, "m/s/°C") { a = a.copy(powderSensitivity = it) }
                numberField(S.labelAtTemperature, a.powderReferenceTemp, "°C") { a = a.copy(powderReferenceTemp = it) }
            }
            numberField(S.labelVelocitySd, a.velocitySd, "m/s") { a = a.copy(velocitySd = it) }
        }
        root.card(S.sectionNotes) {
            textArea(S.sectionNotes, a.notes, S.hintNotes) { a = a.copy(notes = it) }
        }
        editorButtons(root, isNew, onSave = {
            Store.update { d -> d.copy(ammo = if (isNew) d.ammo + a else d.ammo.map { if (it.id == a.id) a else it }) }
        }, onDelete = {
            Store.update { d ->
                d.copy(ammo = d.ammo.filterNot { it.id == a.id }, weapons = d.weapons.map { if (it.ammoId == a.id) it.copy(ammoId = null) else it })
            }
        })
    }

    private fun editorButtons(root: HTMLElement, isNew: Boolean, onSave: () -> Unit, onDelete: () -> Unit) {
        root.el("div", "actions") {
            if (!isNew) button(S.actionDelete, "btn danger") {
                if (window.confirm(S.confirmDelete)) {
                    onDelete()
                    App.closeEditor()
                }
            }
            button(S.actionCancel, "btn text") { App.closeEditor() }
            button(S.actionSave, "btn filled") {
                onSave()
                App.closeEditor()
            }
        }
    }

    fun sightLabel(t: SightType) = when (t) {
        SightType.SCOPE -> S.sightScope
        SightType.RED_DOT -> S.sightRedDot
        SightType.HOLOGRAPHIC -> S.sightHolo
        SightType.DIOPTER -> S.sightDiopter
    }

    /** The sight's own fields under the kind of sight; [get] and [set] reach the rifle being edited. */
    private fun HTMLElement.sightSection(get: () -> WeaponProfile, set: (WeaponProfile) -> Unit) {
        val w = get()
        val sight = w.sightType
        card {
            textField(if (sight == SightType.SCOPE) S.labelScope else S.labelSightName, w.scopeName) { v -> set(get().copy(scopeName = v)) }
            when {
                sight == SightType.DIOPTER -> {
                    // Makers give a diopter's click as the impact's move at a distance: "1 mm at 50 m".
                    lateinit var perRing: HTMLElement
                    fun showPerRing() {
                        val click = get().diopterClickRad ?: DEFAULT_DIOPTER_CLICK_RAD
                        fun f(t: IssfTarget) = fmt(t.clicksPerRing(click), 1)
                        perRing.textContent = S.clicksPerRingAll(f(IssfTarget.AIR_10M), f(IssfTarget.RIFLE_50M), f(IssfTarget.RIFLE_300M))
                    }
                    row {
                        numberField(S.labelClickValue, w.clickValue, "mm") { v -> set(get().copy(clickValue = v)); showPerRing() }
                        numberField(S.labelClickAt, w.clickAtM, "m") { v -> set(get().copy(clickAtM = v)); showPerRing() }
                    }
                    perRing = el("p", "hint")
                    showPerRing()
                    numberField(S.labelTurretCorrection, w.turretFactor) { v -> set(get().copy(turretFactor = v)) }
                    numberField(S.labelSightHeightOpen, w.sightHeightCm, "cm") { v -> set(get().copy(sightHeightCm = v)) }
                }
                sight.collimator -> {
                    // A red dot or holographic sight is only held: its turrets are for zeroing, so no click fields.
                    reticleSelect(w, sight, set, get)
                    numberField(S.labelSightHeightOpen, w.sightHeightCm, "cm") { v -> set(get().copy(sightHeightCm = v)) }
                }
                else -> {
                    row {
                        select(S.labelTurretUnits, TurretUnit.entries.map { it to it.label }, w.turretUnit) { v -> set(get().copy(turretUnit = v)) }
                        numberField(S.labelClickValue, w.clickValue) { v -> set(get().copy(clickValue = v)) }
                    }
                    numberField(S.labelTurretCorrection, w.turretFactor) { v -> set(get().copy(turretFactor = v)) }
                    el("p", "hint", S.turretCorrectionHint)
                    reticleSelect(w, sight, set, get)
                    numberField(S.labelSightHeight, w.sightHeightCm, "cm") { v -> set(get().copy(sightHeightCm = v)) }
                }
            }
        }
        if (sight != SightType.DIOPTER) return
        // The front tunnel's thread, the ranges of the adjustable rear aperture and ring, the sizes the sight picture
        // starts from and the rear aperture to ring distance per position (the Android rifle editor's fields).
        card(S.sectionDiopter) {
            select(S.labelTunnel, listOf(18 to "M18", 22 to "M22"), w.tunnelThreadMm) { v -> set(get().copy(tunnelThreadMm = v)) }
            row {
                numberField(S.labelPeepFrom, w.peepMinMm, "mm") { v -> set(get().copy(peepMinMm = v)) }
                numberField(S.labelRangeTo, w.peepMaxMm, "mm") { v -> set(get().copy(peepMaxMm = v)) }
            }
            row {
                numberField(S.labelEyeToPeep, w.eyeToPeepMm, "mm") { v -> set(get().copy(eyeToPeepMm = v)) }
                numberField(S.labelPeepInUse, w.peepMm, "mm") { v -> set(get().copy(peepMm = v)) }
            }
            lateinit var ring: HTMLElement
            fun ringFields() {
                ring.clear()
                val r = get()
                if (r.ringIris) {
                    ring.row {
                        numberField(S.labelRingInner, r.ringInnerMinMm, "mm") { v -> set(get().copy(ringInnerMinMm = v)) }
                        numberField(S.labelRangeTo, r.ringInnerMaxMm, "mm") { v -> set(get().copy(ringInnerMaxMm = v)) }
                    }
                    ring.row {
                        numberField(S.labelRingOuter, r.ringOuterMinMm, "mm") { v -> set(get().copy(ringOuterMinMm = v)) }
                        numberField(S.labelRangeTo, r.ringOuterMaxMm, "mm") { v -> set(get().copy(ringOuterMaxMm = v)) }
                    }
                } else ring.row {
                    // A plain insert: its own sizes, set here once.
                    numberField(S.labelRingInner, r.ringInnerMm, "mm") { v -> set(get().copy(ringInnerMm = v)) }
                    numberField(S.labelRingOuter, r.ringOuterMm, "mm") { v -> set(get().copy(ringOuterMm = v)) }
                }
            }
            select(S.labelRing, listOf(false to S.ringFixed, true to S.ringIris), w.ringIris) { v -> set(get().copy(ringIris = v)); ringFields() }
            ring = el("div", "rows")
            ringFields()
        }
        // Up to three named distances (e.g. prone, kneeling, standing); a row without a distance is dropped, the first stays.
        lateinit var positions: HTMLElement
        fun positionRows() {
            positions.clear()
            val list = get().sightPositions.ifEmpty { listOf(SightPosition()) }
            fun setRow(i: Int, p: SightPosition) {
                val all = get().sightPositions.ifEmpty { listOf(SightPosition()) }.toMutableList().also { it[i] = p }
                set(get().copy(sightPositions = all))
            }
            list.forEachIndexed { i, p ->
                positions.row {
                    textField(S.labelPositionName, p.name) { v -> setRow(i, get().sightPositions[i].copy(name = v.take(SightPosition.NAME_LENGTH))) }
                    numberField(S.labelDistanceShort, p.peepToRingMm, "mm") { v -> setRow(i, get().sightPositions[i].copy(peepToRingMm = v)) }
                }
            }
            if (list.size < SightPosition.MAX) positions.button(S.actionAddPosition, "btn tonal") {
                set(get().copy(sightPositions = list + SightPosition()))
                positionRows()
            }
        }
        positions = card(S.sectionPositions) {}
        positionRows()
    }

    private fun HTMLElement.reticleSelect(w: WeaponProfile, sight: SightType, set: (WeaponProfile) -> Unit, get: () -> WeaponProfile) {
        val unit = if (w.turretUnit == TurretUnit.MRAD) pl.ballistics.core.AngularUnit.MRAD else pl.ballistics.core.AngularUnit.MOA
        val options = Reticles.all.filter { it.sight == sight }.let { all ->
            if (sight == SightType.SCOPE) Reticles.families(unit, sight) else all
        }
        val current = options.find { it.id == w.reticleId } ?: Reticles.byId(w.reticleId).takeIf { it.sight == sight } ?: options.first()
        select(S.labelReticle, options.map { it.id to S.reticle(if (sight == SightType.SCOPE) it.family else it.name) }, current.id) { id ->
            val r = Reticles.byId(id)
            set(
                get().copy(
                    reticleId = r.id,
                    reticleGraduation = "",
                    focalPlane = r.focalPlane ?: get().focalPlane,
                    calibratedMagnification = r.calibratedMagnification?.let { m -> if (m % 1.0 == 0.0) m.toInt().toString() else m.toString() }
                        ?: get().calibratedMagnification,
                ),
            )
        }
    }

    /** The rifle with [sight], as on Android: a diopter starts at 1 mm at 50 m, a red dot or holo at 1× in MOA. */
    private fun withSight(w: WeaponProfile, sight: SightType): WeaponProfile {
        if (sight == w.sightType) return w
        val keepReticle = Reticles.byId(w.reticleId).sight == sight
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

    /**
     * A library list over the whole screen: a caliber filter, a search over maker and name (every word must match),
     * and the entries grouped under their caliber; a tap picks one ([onPick] gets it and the filter in use).
     */
    private fun <T> pickFrom(
        title: String,
        options: List<T>,
        label: (T) -> String,
        group: (T) -> String,
        filters: List<String>,
        matches: (T, String) -> Boolean,
        initialFilter: String?,
        detail: (T) -> String,
        onBack: () -> Unit,
        onPick: (T, String?) -> Unit,
    ): Unit = App.openEditor(title, onBack) { root ->
        var filter = initialFilter?.takeIf { it in filters }
        var query = ""
        lateinit var list: HTMLElement
        fun show() {
            list.clear()
            if (options.isEmpty()) {
                list.el("p", "hint", S.libraryLoading)
                return
            }
            val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val shown = options.filter { o ->
                (filter == null || matches(o, filter!!)) && label(o).let { l -> words.all { l.contains(it, ignoreCase = true) } }
            }
            if (shown.isEmpty()) list.el("p", "hint", S.libraryEmpty)
            shown.groupBy(group).forEach { (name, rows) ->
                list.el("h2", "group-title", name)
                list.el("div", "card") {
                    rows.forEach { item ->
                        el("div", "list-item") {
                            el("div", "list-text") {
                                el("div", "list-title", label(item))
                                el("div", "list-sub wrap", detail(item))
                            }
                            onclick = { onPick(item, filter); null }
                        }
                    }
                }
            }
        }
        root.card {
            select(S.labelLibraryCaliber, listOf<Pair<String?, String>>(null to S.allCalibers) + filters.map { it to it }, filter) { f -> filter = f; show() }
            textField(S.actionSearchLibrary, "") { q -> query = q; show() }
        }
        list = root.el("div", "library")
        show()
        root.el("p", "group-foot", S.libraryCredit)
    }
}
