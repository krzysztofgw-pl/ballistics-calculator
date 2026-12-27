package pl.ballistics.web

import pl.ballistics.core.*
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import pl.ballistics.core.DiopterGeometry
import pl.ballistics.core.FaceShot
import pl.ballistics.core.FocalPlane
import pl.ballistics.core.IssfTarget
import pl.ballistics.core.Reticles
import pl.ballistics.core.RingInserts
import pl.ballistics.core.SightType
import pl.ballistics.core.TrajectoryPoint
import pl.ballistics.core.Turret
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** One shot: the corrections to dial or hold at the chosen distance. */
object TargetScreen {

    /*
     * What the Target tab keeps while the app runs, as on Android: the ISSF target picked by hand, how a diopter hold
     * is shown, turrets turned by hand, the magnifier behind a red dot or holo, and the diopter sizes tried with the
     * sliders by rifle id (never saved into the rifle; cleared when the rifle is saved).
     */
    private var forWeapon: String? = null
    private var pickedFace: IssfTarget? = null
    private var inPeep = false
    private var manualUp: Int? = null
    private var manualRight: Int? = null
    private var magnification = 1.0
    private var scopeMagnification: Double? = null
    private var magnificationUnlocked = false
    private var manualUpFigure: Double? = null
    private var manualRightFigure: Double? = null
    val trials = mutableMapOf<String, DiopterGeometry>()

    fun render(root: HTMLElement) {
        val out = root.el("div")
        val c = Store.data.conditions
        val weapon = Store.data.activeWeapon
        if (weapon?.id != forWeapon) {
            forWeapon = weapon?.id
            pickedFace = null
            manualUp = null
            manualRight = null
            scopeMagnification = null
            magnificationUnlocked = false
            manualUpFigure = null
            manualRightFigure = null
        }
        val sight = weapon?.sightType ?: SightType.SCOPE
        val diopter = sight == SightType.DIOPTER
        root.card(S.sectionTarget) {
            // A diopter shoots set ISSF distances: the target is picked at the top and brings its distance along.
            if (diopter) {
                val face = pickedFace ?: IssfTarget.nearest(rangeOf(c))
                select(S.labelIssfTarget, IssfTarget.entries.map { it to S.issfTarget(it.distanceM.toInt()) }, face) { t ->
                    pickedFace = t
                    manualUp = null
                    manualRight = null
                    Store.updateConditions { it.copy(targetRangeM = t.distanceM.toInt().toString()) }
                    App.closeEditor()
                }
            }
            val max = c.maxRangeM.toNumber() ?: 1000.0
            lateinit var distance: HTMLInputElement
            lateinit var slider: HTMLInputElement
            fun setDistance(v: String, fromSlider: Boolean = false) {
                if (fromSlider) distance.value = v else v.toNumber()?.let { slider.value = it.toString() }
                Store.updateConditions { it.copy(targetRangeM = v) }
            }
            el("div", "distance-row") {
                button("−1", "btn tonal small") { (rangeOf(Store.data.conditions) - 1).coerceAtLeast(1.0).let { setDistance(it.roundToInt().toString()); distance.value = it.roundToInt().toString() } }
                distance = numberField(S.labelTargetDistance, rangeOf(c).roundToInt().toString(), "m") { setDistance(it) }
                button("+1", "btn tonal small") { (rangeOf(Store.data.conditions) + 1).let { setDistance(it.roundToInt().toString()); distance.value = it.roundToInt().toString() } }
            }
            slider = el("input", "slider") {
                this as HTMLInputElement
                type = "range"
                min = "10"
                this.max = max.roundToInt().toString()
                step = "5"
                value = rangeOf(c).toString()
                oninput = { setDistance(value, fromSlider = true); null }
            } as HTMLInputElement
            // A diopter has no moving target, as on Android.
            if (diopter) return@card
            lateinit var fields: HTMLElement
            switch(S.labelMovingTarget, c.targetMoving) { v ->
                Store.updateConditions { it.copy(targetMoving = v) }
                if (v) Motion.open(fields) else Motion.close(fields)
            }
            fields = row {
                style.display = if (c.targetMoving) "" else "none"
                numberField(S.labelTargetSpeed, c.targetSpeedMps, "m/s") { v -> Store.updateConditions { it.copy(targetSpeedMps = v) } }
                numberField(S.labelTargetCourse, c.targetDirectionDeg, "°") { v -> Store.updateConditions { it.copy(targetDirectionDeg = v) } }
            }
        }
        root.card(S.sectionShot) { ConditionsScreen.shotAngle(this) }
        TargetTools.render(root)
        fun draw() {
            out.clear()
            solution(out)
        }
        draw()
        Store.onChange(::draw)
    }

    /** The picked distance; blank picks the middle of the table, as on Android. */
    private fun rangeOf(c: Conditions): Double =
        c.targetRangeM.toNumber()?.takeIf { it > 0 } ?: ((c.maxRangeM.toNumber() ?: 1000.0) / 2)

    private fun solution(root: HTMLElement) {
        val result = Store.result
        if (result is CalcResult.Error) {
            root.card { el("p", "error", result.message) }
            return
        }
        result as CalcResult.Ok
        val c = Store.data.conditions
        val distance = rangeOf(c)
        val zero = result.solution.zeroElevationRad
        val sight = result.weapon.sightType
        val speed = c.targetSpeedMps.toNumber()?.takeIf { c.targetMoving && it != 0.0 && sight != SightType.DIOPTER }
        val lead = speed?.let { result.setup.lead(distance, zero, it, c.targetDirectionDeg.toNumber() ?: 90.0) }
        val point = lead?.point ?: result.setup.pointAt(distance, zero)
        if (point == null) {
            root.card { el("p", "error", S.targetOutOfReach(distance.roundToInt())) }
            return
        }
        when {
            sight == SightType.DIOPTER -> diopter(root, result, point, distance)
            sight.collimator -> collimator(root, result, point, lead)
            else -> scope(root, result, point, lead)
        }
    }

    /**
     * A scope, as on Android: the turrets set as Settings say (the computed figure on a dialed axis, zero on a held one)
     * and turned by hand with − and +, what is left to hold on the reticle, and the lens at true scale with the
     * reticle, a dot per table distance where the bullet goes, and the zoom (SFP holds change with it).
     */
    private fun scope(root: HTMLElement, result: CalcResult.Ok, point: TrajectoryPoint, lead: Lead?) {
        val w = result.weapon
        val unit = result.unit
        val reticle = Reticles.byId(w.reticleId, w.reticleGraduation.toNumber()).takeIf { it.sight == SightType.SCOPE }
            ?: Reticles.defaultFor(SightType.SCOPE)
        val ru = reticle.unit.radians
        val correction = Store.data.ui.correction(correctionKey(w))
        val et = result.elevationTurret
        val wt = result.windageTurret
        val sfp = w.focalPlane == FocalPlane.SFP
        val maxMag = w.maxMagnification.toNumber()?.takeIf { it > 1 } ?: 25.0
        val minMag = w.minMagnification.toNumber()?.takeIf { it > 0 && it < maxMag } ?: 1.0
        val calMag = w.calibratedMagnification.toNumber()?.takeIf { it > 0 } ?: maxMag
        // Where the reticle reads true and looks as designed: SFP at its calibrated power, FFP at full power.
        var mag = scopeMagnification ?: if (sfp) calMag.coerceIn(minMag, maxMag) else maxMag
        // The moving target's lead is held, never dialed, as on Android.
        val upDial = et.dial(-point.dropRad)
        val rightDial = wt.dial(-point.windageRad)
        val points = (result.solution.points.filter { it.rangeM > 0 } + point).distinctBy { it.rangeM }.sortedBy { it.rangeM }
        val step = { t: Turret -> t.click ?: 0.1 }

        val advice = root.card {}
        val lensCard = root.card(S.reticle(reticle.name)) {}
        val picture = lensCard.el("div", "sight-picture")
        val note = lensCard.el("p", "hint")
        lateinit var drawAll: () -> Unit
        fun drawAdvice(holdUp: Double, holdRight: Double, setUp: Double, setRight: Double) {
            advice.clear()
            advice.el("div", "advice") {
                fun figure(v: Double, pos: String, neg: String, click: Double?) =
                    if (abs(v) < 1e-9) "0" else (if (v > 0) pos else neg) + dialFmt(abs(v), click)
                fun holdText(v: Double, pos: String, neg: String) =
                    if (abs(v) < 0.025) S.dialed else S.holdBy(fmt((abs(v) / 0.05).roundToInt() * 0.05, 2), reticle.unit.label, if (v > 0) pos else neg)
                turretRow(S.labelElevation, figure(setUp, "↑", "↓", et.click), unit.label, holdText(holdUp, S.aboveCentre, S.belowCentre),
                    { manualUpFigure = setUp - step(et); drawAll() }, { manualUpFigure = setUp + step(et); drawAll() })
                turretRow(S.labelWindage, figure(setRight, "R", "L", wt.click), unit.label, holdText(holdRight, S.right, S.left),
                    { manualRightFigure = setRight - step(wt); drawAll() }, { manualRightFigure = setRight + step(wt); drawAll() })
            }
            val manual = manualUpFigure != null || manualRightFigure != null
            if (manual || !correction.dialElevation && !correction.dialWindage) advice.el("div", "advice-note") {
                el("span", "hint", S.orDialUnit((if (upDial >= 0) "↑" else "↓") + dialFmt(abs(upDial), et.click),
                    (if (rightDial > 0) "R" else if (rightDial < 0) "L" else "") + dialFmt(abs(rightDial), wt.click), unit.label))
                if (manual) button(S.actionResetTurrets, "btn text") { manualUpFigure = null; manualRightFigure = null; drawAll() }
            }
            advice.details(point, lead)
        }
        drawAll = {
            val setUp = manualUpFigure ?: if (correction.dialElevation) upDial else 0.0
            val setRight = manualRightFigure ?: if (correction.dialWindage) rightDial else 0.0
            // In an SFP scope the reticle's angular size scales with calibrated / current power; in FFP it zooms with the target.
            val scale = if (sfp) mag / calMag else 1.0
            val field = if (sfp) reticle.extent else reticle.extent * maxMag / mag
            val dialX = -wt.angle(setRight) / ru * scale
            val dialY = -et.angle(setUp) / ru * scale
            val holds = points.map { p -> SightPicture.Hold(p.rangeM, p.windageRad / ru * scale - dialX, p.dropRad / ru * scale - dialY) }
            val aim = holds.first { it.rangeM == point.rangeM }
            val leadHold = lead?.let { l -> SightPicture.Hold(l.point.rangeM, (l.point.windageRad - l.leadRad) / ru * scale - dialX, aim.y) }
            val leadText = leadHold?.let { h ->
                S.leadHold(fmt((abs(h.x) / 0.05).roundToInt() * 0.05, 2), if (h.x >= 0) "R" else "L")
            }
            // A hold is the reticle mark the target goes on: where the bullet goes after the turrets, as on Android.
            drawAdvice(aim.y, (leadHold ?: aim).x, setUp, setRight)
            TargetTools.update(TargetTools.Shot(result, point, point.rangeM, wt.angle(setRight), reticle, scale))
            picture.clear()
            SightPicture.scope(picture, reticle, field, holds, aim, leadHold, leadText, windFlag(result).takeIf { Store.data.ui.windFlagOnLens })
            val outside = abs((leadHold ?: aim).x) > field || abs(aim.y) > field
            note.textContent = if (outside) S.holdOutsideLens else ""
            note.style.display = if (outside) "" else "none"
        }
        lensCard.lockedMagnification(minMag, maxMag, mag) { v -> mag = v; scopeMagnification = v; drawAll() }
        drawAll()
    }

    /** The wind as a flag in the lens: speed and side from Conditions, the forecast's range under it (as on Android). */
    private fun windFlag(result: CalcResult.Ok): SightPicture.WindFlag {
        val c = Store.data.conditions
        fun one(v: Double) = if (v % 1.0 == 0.0) fmt(v, 0) else fmt(v, 1)
        val w = result.setup.conditions.winds.firstOrNull()
        val speed = w?.speedMps ?: 0.0
        val lo = c.windMinMps.toNumber()?.takeIf { it >= 0 }
        val hi = c.windMaxMps.toNumber()?.takeIf { it >= 0 }
        return SightPicture.WindFlag(
            speed, w?.fromRad ?: 0.0, "${one(speed)} m/s",
            if (lo != null || hi != null) "${one(lo ?: speed)}–${one(hi ?: speed)} m/s" else null,
        )
    }

    /** The zoom: the scope's range, locked; unlocked, from 1× to twice its top power (as on Android). */
    private fun HTMLElement.lockedMagnification(minMag: Double, maxMag: Double, value: Double, onMove: (Double) -> Unit) {
        val box = el("div", "rows")
        fun build() {
            box.clear()
            val lo = if (magnificationUnlocked) minOf(1.0, minMag) else minMag
            val hi = if (magnificationUnlocked) maxMag * 2 else maxMag
            val now = (scopeMagnification ?: value).coerceIn(lo, hi)
            box.sliderRow(S.labelMagnification, lo, hi, 0.1, now, { v -> onMove(v); "${fmt(v, 1)}×" },
                lock = !magnificationUnlocked to { magnificationUnlocked = !magnificationUnlocked; build() }) { "${fmt(now, 1)}×" }
        }
        build()
    }

    /** One turret: the figure set, what is left to hold, and − and + to turn it by hand one click. */
    private fun HTMLElement.turretRow(label: String, figure: String, unit: String, sub: String, minus: () -> Unit, plus: () -> Unit) {
        el("div", "advice-row") {
            el("span", "advice-label", label)
            el("span", "advice-value", figure.ifEmpty { "0" }) { el("span", "advice-unit", unit) }
            el("div", "drum") {
                button("−", "btn tonal small", minus)
                el("span", "advice-sub", sub)
                button("+", "btn tonal small", plus)
            }
        }
    }

    /** A turret figure with as many decimals as the click needs, as on Android. */
    private fun dialFmt(v: Double, click: Double?): String {
        val decimals = click?.let { c -> (0..3).firstOrNull { d -> val k = c * 10.0.pow(d); abs(k - k.roundToInt()) < 1e-6 } } ?: 1
        return fmt(v, decimals)
    }

    private fun HTMLElement.details(point: TrajectoryPoint, lead: Lead?) {
        if (lead != null) {
            el("p", "hint", S.leadHint(fmt(abs(lead.leadM), 2), if (lead.leadM >= 0) S.right else S.left))
        }
        el("p", "summary", listOf(
            "${point.rangeM.roundToInt()} m",
            "${point.velocityMps.roundToInt()} m/s",
            "${point.energyJ.roundToInt()} J",
            "${fmt(point.timeS, 2)} s",
            "Mach ${fmt(point.mach, 2)}",
        ).joinToString("  ·  "))
        el("p", "hint", S.dropLine(fmt(point.dropM * 100, 1), fmt(point.windageM * 100, 1)))
    }

    /**
     * A red dot or holographic sight is held, never dialed (its turrets are for zeroing only): the holds in the
     * reticle's unit, and its window with the lit mark and the hold for the distance.
     */
    private fun collimator(root: HTMLElement, result: CalcResult.Ok, point: TrajectoryPoint, lead: Lead?) {
        val reticle = Reticles.byId(result.weapon.reticleId).takeIf { it.sight == result.weapon.sightType }
            ?: Reticles.defaultFor(result.weapon.sightType)
        val unit = Scale(reticle.unit.label, reticle.unit.radians, 1, "1")
        val up = -point.dropRad / unit.radians
        val right = (-point.windageRad + (lead?.leadRad ?: 0.0)) / unit.radians
        root.card {
            el("div", "advice") {
                adviceRow(S.labelElevation, if (up >= 0) "↑" else "↓", abs(up), unit, result.elevationTurret, false)
                adviceRow(S.labelWindage, TableScreen.side(right).ifEmpty { "" }, abs(right), unit, result.windageTurret, false)
            }
            details(point, lead)
        }
        TargetTools.update(TargetTools.Shot(result, point, point.rangeM, 0.0, reticle))
        root.card(S.reticle(reticle.name)) {
            val picture = el("div", "sight-picture")
            val note = el("p", "hint")
            fun draw() {
                picture.clear()
                // Where the target sits in the window: as far from the dot as the impact, against the lead.
                val outside = SightPicture.collimator(picture, reticle, magnification, -right, -up, "${point.rangeM.roundToInt()} m", windFlag(result).takeIf { Store.data.ui.windFlagOnLens })
                note.textContent = if (outside) S.holdOutsideWindow else ""
                note.style.display = if (outside) "" else "none"
            }
            el("div", "slider-row") {
                el("span", "slider-label", S.labelMagnifier)
                val value = el("span", "slider-value", "${fmt(magnification, 1)}×")
                slider(1.0, 3.0, 0.5, magnification, { v -> magnification = v; value.textContent = "${fmt(v, 1)}×"; draw() })
            }
            draw()
        }
    }

    /**
     * A diopter: both axes dialed in whole clicks (they can be turned by hand), the ISSF score with the black centred,
     * and the true-scale view through the sight with sliders that try other sizes without changing the rifle.
     */
    private fun diopter(root: HTMLElement, result: CalcResult.Ok, point: TrajectoryPoint, distance: Double) {
        val weapon = result.weapon
        val turret = result.elevationTurret
        val upDial = turret.dial(-point.dropRad).roundToInt()
        val rightDial = turret.dial(-point.windageRad).roundToInt()
        val setUp = manualUp ?: upDial
        val setRight = manualRight ?: rightDial
        // With the black centred in the ring the shot lands where the trajectory and the clicks put it (mm on the target).
        val shot = FaceShot(
            rightMm = (point.windageRad + turret.angle(setRight.toDouble())) * distance * 1000,
            upMm = (point.dropRad + turret.angle(setUp.toDouble())) * distance * 1000,
        )
        val face = pickedFace ?: IssfTarget.nearest(distance)
        val clickRad = weapon.diopterClickRad ?: DEFAULT_DIOPTER_CLICK_RAD
        val bulletMm = result.ammo.diameterMm.toNumber()?.takeIf { it > 0 } ?: 5.6

        root.card {
            el("div", "advice") {
                clickRow(S.labelElevation, if (setUp >= 0) "↑" else "↓", abs(setUp), { manualUp = setUp - 1; redraw() }, { manualUp = setUp + 1; redraw() })
                clickRow(S.labelWindage, if (setRight > 0) "R" else if (setRight < 0) "L" else "", abs(setRight), { manualRight = setRight - 1; redraw() }, { manualRight = setRight + 1; redraw() })
            }
            if (manualUp != null || manualRight != null) el("div", "advice-note") {
                el("span", "hint", S.orDial((if (upDial >= 0) "↑" else "↓") + abs(upDial), (if (rightDial > 0) "R" else if (rightDial < 0) "L" else "") + abs(rightDial)))
                button(S.actionResetTurrets, "btn text") { manualUp = null; manualRight = null; redraw() }
            }
            el("p", "hint", S.diopterClickRing(fmt(clickRad * face.distanceM * 1000, 2), face.distanceM.toInt(), fmt(face.clicksPerRing(clickRad), 1)))
            el("p", "hint", shotText(face, shot, bulletMm))
            details(point, null)
        }
        TargetTools.update(TargetTools.Shot(result, point, distance, turret.angle(setRight.toDouble()), null, diopterFace = face to (trials[weapon.id] ?: weapon.diopterGeometry).copy(tunnelThreadMm = weapon.diopterGeometry.tunnelThreadMm)))

        root.card(S.sectionSightPicture) {
            val picture = el("div", "sight-picture")
            val own = weapon.diopterGeometry
            fun shown() = (trials[weapon.id] ?: own).copy(tunnelThreadMm = own.tunnelThreadMm)
            fun draw() {
                picture.clear()
                SightPicture.diopter(picture, face, shown(), distance, shot, inPeep, windFlag(result).takeIf { Store.data.ui.windFlagOnLens })
            }
            select(S.labelDiopterHold, listOf(false to S.diopterHoldBlack, true to S.diopterHoldPeep), inPeep, wide = true) { v -> inPeep = v; draw() }
            draw()
            geometrySliders(weapon, ::shown) { g -> trials[weapon.id] = g; draw() }
            el("p", "hint", S.hintSightTrials)
        }
    }

    /** Redraws the tab after a turret was turned by hand. */
    private fun redraw() = App.closeEditor()

    /** The ISSF decimal score (no X: the tenths already rank it) with the black centred, and how far off the centre the shot is, in mm, each way (as on Android). */
    private fun shotText(face: IssfTarget, shot: FaceShot, bulletMm: Double): String {
        val up = shot.upMm
        val right = shot.rightMm
        fun mm(v: Double) = fmt(v, if (v >= 9.95) 0 else 1)
        val parts = listOfNotNull(
            if (abs(up) >= 0.05) (if (up > 0) S.shotMmHigh(mm(abs(up))) else S.shotMmLow(mm(abs(up)))) else null,
            if (abs(right) >= 0.05) (if (right > 0) S.shotMmRight(mm(abs(right))) else S.shotMmLeft(mm(abs(right)))) else null,
        )
        val scoreText = fmt(face.decimalScore(shot.offMm, bulletMm), 1)
        return S.diopterShot(scoreText, parts.ifEmpty { listOf(S.shotCentre) }.joinToString(", "))
    }

    /** One axis of a diopter: the clicks set, with − and + to turn the drum by hand. */
    private fun HTMLElement.clickRow(label: String, direction: String, clicks: Int, minus: () -> Unit, plus: () -> Unit) {
        el("div", "advice-row") {
            el("span", "advice-label", label)
            el("span", "advice-value", "$direction$clicks") { el("span", "advice-unit", CLICKS) }
            el("div", "drum") {
                button("−", "btn tonal small", minus)
                el("span", "advice-sub", S.dialed)
                button("+", "btn tonal small", plus)
            }
        }
    }

    /**
     * The sizes to try on the sight picture, in the Android order (top down: aperture to ring, eye to aperture, rear
     * aperture, ring). Locked (the default) a slider keeps to the rifle's range; the ring keeps its thickness and
     * moves its hole, to fit the clearance round the black. Unlocked, the program's full ranges and the ring's two edges
     * on their own. They never change the rifle; [onTry] keeps what is tried while the app runs.
     */
    private fun HTMLElement.geometrySliders(rifle: WeaponProfile, shown: () -> DiopterGeometry, onTry: (DiopterGeometry) -> Unit) {
        fun n(v: String) = v.toNumber()?.takeIf { it > 0 }
        val positions = rifle.sightPositions.mapNotNull { p -> n(p.peepToRingMm)?.let { it to p.name } }
        val g0 = shown()
        val lo = minOf(600.0, (positions.minOfOrNull { it.first } ?: g0.peepToRingMm) - 50).coerceAtLeast(100.0)
        val hi = maxOf(1200.0, (positions.maxOfOrNull { it.first } ?: g0.peepToRingMm) + 50)
        fun mm(v: Double, d: Int) = if (v < 10 && d > 0) "${fmt(v, d)} mm" else "${v.roundToInt()} mm"
        sliderRow(S.shortPeepToRing, lo, hi, 5.0, g0.peepToRingMm, { v ->
            // A rifle's own distances hold the finger a little, as on Android; their names show when there are several.
            val stop = positions.minByOrNull { abs(it.first - v) }?.takeIf { abs(it.first - v) <= 10 }
            val at = stop?.first ?: v
            onTry(shown().copy(peepToRingMm = at))
            mm(at, 0) + (stop?.second?.takeIf { positions.size > 1 && it.isNotBlank() }?.let { " · $it" } ?: "")
        }) { mm(g0.peepToRingMm, 0) }
        sliderRow(S.shortEyeToPeep, 15.0, 100.0, 1.0, g0.eyeToPeepMm, { v -> onTry(shown().copy(eyeToPeepMm = v)); mm(v, 0) }) { mm(g0.eyeToPeepMm, 0) }
        val peepLocked = (n(rifle.peepMinMm) ?: 0.5)..(n(rifle.peepMaxMm) ?: 3.0)
        lockedSliderRow(S.labelPeepFrom, peepLocked, 0.2..6.0, 0.05, g0.peepMm, { v -> onTry(shown().copy(peepMm = v)); "${fmt(v, 2)} mm" })
        ringSliders(rifle, shown, onTry)
    }

    private fun HTMLElement.ringSliders(rifle: WeaponProfile, shown: () -> DiopterGeometry, onTry: (DiopterGeometry) -> Unit) {
        fun n(v: String) = v.toNumber()?.takeIf { it > 0 }
        val box = el("div", "rows")
        var locked = true
        val tunnel = shown().tunnelThreadMm
        val maxOuter = RingInserts.outerMax(tunnel)
        val innerRange = (n(rifle.ringInnerMinMm) ?: 2.8)..(n(rifle.ringInnerMaxMm) ?: 4.8)
        val outerRange = (n(rifle.ringOuterMinMm) ?: 4.8)..(n(rifle.ringOuterMaxMm) ?: 9.0)
        fun label() = shown().let { "${fmt(it.ringInnerMm, 1)} – ${fmt(it.ringOuterMm, 1)} mm" }
        fun build() {
            box.clear()
            val g = shown()
            val thick = (g.ringOuterMm - g.ringInnerMm).coerceAtLeast(0.0)
            if (locked) {
                // The ring keeps its thickness; its hole moves where the whole ring stays in its ranges.
                val holes = if (rifle.ringIris) {
                    val from = maxOf(innerRange.start, outerRange.start - thick)
                    from..maxOf(from, minOf(innerRange.endInclusive, outerRange.endInclusive - thick))
                } else {
                    val h = RingInserts.holes(tunnel)
                    val from = minOf(h.start, g.ringInnerMm)
                    from..maxOf(from, minOf(h.endInclusive, maxOuter - thick))
                }
                box.sliderRow(S.labelRing, holes.start, holes.endInclusive, 0.1, g.ringInnerMm, { v ->
                    onTry(shown().copy(ringInnerMm = v, ringOuterMm = v + thick)); label()
                }, lock = true to { locked = false; build() }) { label() }
            } else {
                box.sliderRow(S.labelRingInner, 1.0, 15.0, 0.1, g.ringInnerMm, { v ->
                    val now = shown()
                    val hole = if (rifle.ringIris) v.coerceAtMost(now.ringOuterMm) else v.coerceAtMost(maxOuter - 2 * RingInserts.WIDTH.start)
                    val outer = if (rifle.ringIris) now.ringOuterMm else now.ringOuterMm.coerceIn(hole + 2 * RingInserts.WIDTH.start, hole + 2 * RingInserts.WIDTH.endInclusive).coerceAtMost(maxOuter)
                    onTry(now.copy(ringInnerMm = hole, ringOuterMm = maxOf(hole, outer))); label()
                }, lock = false to { locked = true; build() }) { label() }
                box.sliderRow(S.labelRingOuter, 1.0, maxOf(maxOuter, g.ringOuterMm), 0.1, g.ringOuterMm, { v ->
                    val now = shown()
                    var outer = v.coerceAtMost(maxOuter)
                    if (!rifle.ringIris) outer = outer.coerceIn(now.ringInnerMm + 2 * RingInserts.WIDTH.start, now.ringInnerMm + 2 * RingInserts.WIDTH.endInclusive)
                    onTry(now.copy(ringOuterMm = maxOf(now.ringInnerMm, outer))); label()
                }) { label() }
            }
        }
        build()
    }

    /** A slider in the rifle's range ([inRifle], locked) or the program's ([full], unlocked), with its lock button. */
    private fun HTMLElement.lockedSliderRow(
        label: String, inRifle: ClosedFloatingPointRange<Double>, full: ClosedFloatingPointRange<Double>, step: Double,
        value: Double, onMove: (Double) -> String,
    ) {
        val box = el("div", "rows")
        var locked = true
        var now = value
        fun build() {
            box.clear()
            val r = if (locked) inRifle else full
            box.sliderRow(label, r.start, r.endInclusive, step, now.coerceIn(r), { v -> now = v; onMove(v) }, lock = locked to { locked = !locked; build() }) {
                "${fmt(now, 2)} mm"
            }
        }
        build()
    }

    /** One compact row: label and value, the slider, and a lock button when [lock] is given (locked, toggle). */
    private fun HTMLElement.sliderRow(
        label: String, min: Double, max: Double, step: Double, value: Double, onMove: (Double) -> String,
        lock: Pair<Boolean, () -> Unit>? = null, shownValue: () -> String,
    ) {
        el("div", "slider-row") {
            el("span", "slider-label", label)
            val v = el("span", "slider-value", shownValue())
            slider(min, max, step, value.coerceIn(min, max), { x -> v.textContent = onMove(x) })
            if (lock != null) el("button", "icon-btn lock") {
                setAttribute("type", "button")
                setAttribute("aria-label", S.actionUnlockRange)
                setAttribute("aria-pressed", lock.first.toString())
                innerHTML = if (lock.first) Icons.LOCK else Icons.LOCK_OPEN
                onclick = { lock.second(); null }
            }
        }
    }

    /** Where Dial or Hold is stored for [w]: its reticle design, or one key for every diopter (as on Android). */
    fun correctionKey(w: WeaponProfile): String =
        if (w.sightType == SightType.DIOPTER) Correction.DIOPTER_KEY else Reticles.designKey(Reticles.byId(w.reticleId))

    private fun HTMLElement.adviceRow(label: String, direction: String, value: Double, unit: Scale, turret: Turret, dial: Boolean) {
        el("div", "advice-row") {
            el("span", "advice-label", label)
            val click = turret.click
            if (dial && click != null) {
                // What to dial, after the turret correction; value is the true angle in the unit.
                val clicks = turret.clicks(value * unit.radians)!!
                el("span", "advice-value", "$direction${fmt(clicks * click, 2)}") { el("span", "advice-unit", unit.label) }
                el("span", "advice-sub", S.dialClicks(clicks))
            } else {
                // Holds to the nearest 0.05 of the unit, the finest a reticle can be read to.
                el("span", "advice-value", "$direction${fmt((value / 0.05).roundToInt() * 0.05, 2)}") { el("span", "advice-unit", unit.label) }
                el("span", "advice-sub", S.hold)
            }
        }
    }
}
