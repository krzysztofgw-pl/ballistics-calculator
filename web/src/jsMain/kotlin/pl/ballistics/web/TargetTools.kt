package pl.ballistics.web

import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import pl.ballistics.core.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The Target tab's tools, as on Android (TargetTools.kt, OpeningCard.kt), from the same shared analysis in core
 * (TargetAnalysis, OpeningClearance): the wind bracket, the range error, the temperature, the hit probability with the
 * target drawn to scale, ranging with the reticle and shooting through an opening. Each opens on its own; only open
 * tools are worked out, a moment after the distance settles.
 *
 * The fields are drawn once ([render]); a change to the shot redraws only the results ([update]), so typing in a field
 * never loses the cursor.
 */
object TargetTools {

    /** What the tools need from the shot on screen; [dialedRightRad] is the windage the turret is set to. */
    class Shot(
        val result: CalcResult.Ok,
        val point: TrajectoryPoint,
        val distance: Double,
        val dialedRightRad: Double,
        /** The reticle to range with; null for a diopter, which has none. */
        val reticle: Reticle?,
    )

    private class Tool(val title: String, val fields: (HTMLElement) -> Unit, val results: (HTMLElement, Shot, TargetAnalysis?) -> Unit) {
        lateinit var out: HTMLElement
    }

    /** Which tools are open, by title, while the app runs (as Android keeps them). */
    private val open = mutableSetOf<String>()
    private var tools = emptyList<Tool>()
    private var shot: Shot? = null
    private var analysis: TargetAnalysis? = null
    private var analysisKey: Any? = null
    private var timer: Int? = null
    private var ranging = Pair("", "")

    fun render(root: HTMLElement) {
        val diopter = Store.data.activeWeapon?.sightType == SightType.DIOPTER
        tools = listOfNotNull(
            Tool(S.sectionWindBracket, ::bracketFields, ::bracketResults),
            Tool(S.sectionRangeError, {}, ::rangeErrorResults),
            Tool(S.sectionTemperature, {}, ::temperatureResults),
            Tool(S.sectionHitProbability, ::hitFields, ::hitResults),
            if (diopter) null else Tool(S.sectionRanging, ::rangingFields, ::rangingResults),
            Tool(S.sectionOpening, ::openingFields, ::openingResults),
        )
        root.card(S.sectionTools) {
            tools.forEach { t ->
                val body = el("div", "tool-body")
                val head = el("button", "tool-head") {
                    setAttribute("type", "button")
                    el("span", "tool-title", t.title)
                    el("span", "tool-chevron") { innerHTML = Icons.CHEVRON }
                }
                // The head goes above its body.
                insertBefore(head, body)
                fun show() {
                    val isOpen = t.title in open
                    head.classList.toggle("open", isOpen)
                    body.style.display = if (isOpen) "" else "none"
                }
                t.fields(body)
                t.out = body.el("div", "tool-results")
                head.onclick = {
                    if (t.title in open) open -= t.title else open += t.title
                    show()
                    shot?.let { update(it) }
                    null
                }
                show()
            }
        }
    }

    /** The shot changed (distance, conditions, turret): results now, the analysis a moment later. */
    fun update(s: Shot) {
        shot = s
        val inputs = inputs(s)
        val key = listOf(s.result, s.distance, inputs)
        if (key != analysisKey) {
            analysis = null
            timer?.let { window.clearTimeout(it) }
            if (open.isNotEmpty()) timer = window.setTimeout({
                analysisKey = key
                analysis = runCatching { TargetAnalysis.of(s.result.setup, s.result.solution.zeroElevationRad, s.distance, inputs) }.getOrNull()
                shot?.let(::draw)
            }, 250)
        }
        draw(s)
    }

    private fun draw(s: Shot) {
        tools.forEach { t ->
            if (t.title !in open) return@forEach
            t.out.clear()
            t.results(t.out, s, analysis)
        }
    }

    /** As on Android's Target tab; the charts are not worked out here. */
    private fun inputs(s: Shot): TargetInputs {
        val c = Store.data.conditions
        return TargetInputs(
            windMinMps = c.windMinMps.toNumber()?.takeIf { it >= 0 },
            windMaxMps = c.windMaxMps.toNumber()?.takeIf { it >= 0 },
            widthM = (c.targetWidthCm.toNumber()?.takeIf { it > 0 } ?: 50.0) / 100,
            heightM = ((if (c.targetShape == TargetShape.CIRCLE) c.targetWidthCm else c.targetHeightCm).toNumber()?.takeIf { it > 0 } ?: 50.0) / 100,
            shape = c.targetShape,
            velocitySdMps = s.result.ammo.velocitySd.toNumber()?.takeIf { it >= 0 } ?: TargetInputs.DEFAULT_VELOCITY_SD,
            windSdMps = c.windUncertaintyMps.toNumber()?.takeIf { it >= 0 } ?: 1.0,
            rangeSdM = c.rangeUncertaintyM.toNumber()?.takeIf { it >= 0 } ?: 5.0,
            groupRad = (s.result.weapon.groupMoa.toNumber()?.takeIf { it > 0 } ?: TargetInputs.DEFAULT_GROUP_MOA) * Units.MOA,
            charts = emptySet(),
            openingM = c.openingDistanceM.toNumber()?.takeIf { it > 0 },
        )
    }

    private fun HTMLElement.working(a: TargetAnalysis?): Boolean {
        if (a == null) el("p", "hint", S.working)
        return a != null
    }

    /** A correction with its side, R or L, in the turret's unit (clicks on a diopter). */
    private fun side(rad: Double, unit: Scale): String {
        val v = rad / unit.radians
        return when {
            abs(v) < 0.5 * pow10(-unit.decimals) -> "0"
            v > 0 -> "R" + fmt(abs(v), unit.decimals)
            else -> "L" + fmt(abs(v), unit.decimals)
        }
    }

    private fun pow10(n: Int): Double { var x = 1.0; repeat(abs(n)) { x *= 10 }; return if (n < 0) 1 / x else x }

    private fun HTMLElement.resultRow(label: String, value: String, sub: String? = null) {
        el("div", "tool-row") {
            el("span", "tool-label", label)
            el("span", "tool-value", value)
            if (sub != null) el("span", "tool-sub", sub)
        }
    }

    // Wind bracket: the lightest and strongest wind expected, and the windage for each after the turret.

    private fun bracketFields(body: HTMLElement) {
        val c = Store.data.conditions
        body.row {
            numberField(S.labelWindMin, c.windMinMps, "m/s") { v -> Store.updateConditions { it.copy(windMinMps = v) } }
            numberField(S.labelWindMax, c.windMaxMps, "m/s") { v -> Store.updateConditions { it.copy(windMaxMps = v) } }
        }
    }

    private fun bracketResults(out: HTMLElement, s: Shot, a: TargetAnalysis?) {
        if (!out.working(a)) return
        val b = a!!.bracket
        if (b == null) {
            out.el("p", "hint", S.hintWindBracket)
            return
        }
        val unit = s.result.unit
        val lo = b.minRad - s.dialedRightRad
        val hi = b.maxRad - s.dialedRightRad
        out.resultRow("${fmt(b.minMps, 1)} m/s", side(lo, unit), unit.label)
        if (abs(b.maxRad - b.minRad) > 1e-9) {
            out.resultRow("${fmt(b.maxMps, 1)} m/s", side(hi, unit), unit.label)
            val spread = abs(hi - lo)
            out.el("p", "summary", S.bracketSpread(fmt(spread / unit.radians, unit.decimals), unit.label, lengthText(spread * a.point.rangeM)))
        }
        out.el("p", "hint", S.hintBracketAfterTurret)
    }

    // Range error: where the bullet goes if the distance is off and the hold is for the one typed.

    private fun rangeErrorResults(out: HTMLElement, s: Shot, a: TargetAnalysis?) {
        if (!out.working(a)) return
        val t = a!!.tolerance
        t.misses.forEach { m ->
            out.resultRow(S.rangeErrorRow((if (m.errorM > 0) "+" else "−") + abs(m.errorM).roundToInt()), (if (m.missM >= 0) "↑" else "↓") + lengthText(abs(m.missM)))
        }
        val c = Store.data.conditions
        val heightCm = (if (c.targetShape == TargetShape.CIRCLE) c.targetWidthCm else c.targetHeightCm).toNumber()?.takeIf { it > 0 } ?: 50.0
        out.el("p", "summary", S.rangeErrorWindow(
            t.shortM?.let { "−" + abs(it).roundToInt() } ?: "−50+",
            t.longM?.let { "+" + it.roundToInt() } ?: "+50+",
            heightCm.roundToInt().toString(),
        ))
    }

    // Temperature: the shot 10 °C colder and warmer (air and powder).

    private fun temperatureResults(out: HTMLElement, s: Shot, a: TargetAnalysis?) {
        if (!out.working(a)) return
        val unit = s.result.unit
        a!!.temperatures.forEach { row ->
            out.el("div", if (row.deltaC == 0.0) "tool-row now" else "tool-row") {
                el("span", "tool-label", "${row.temperatureC.roundToInt()} °C")
                el("span", "tool-value", "↑" + fmt(s.result.elevationTurret.units(-row.point.dropRad), unit.decimals))
                el("span", "tool-sub", "${unit.label} · ${row.muzzleVelocityMps.roundToInt()} m/s")
            }
        }
    }

    // Hit probability: the target's shape and size, how well wind and distance are known, and the chance of a first hit.

    private fun hitFields(body: HTMLElement) {
        val c = Store.data.conditions
        body.select(S.labelTargetShape, TargetShape.entries.map { it to S.shape(it) }, c.targetShape, wide = true) { v ->
            Store.updateConditions { it.copy(targetShape = v) }
        }
        body.row {
            numberField(S.labelWidth, c.targetWidthCm, "cm") { v -> Store.updateConditions { it.copy(targetWidthCm = v) } }
            numberField(S.labelHeight, c.targetHeightCm, "cm") { v -> Store.updateConditions { it.copy(targetHeightCm = v) } }
        }
        body.row {
            numberField(S.labelWindUncertainty, c.windUncertaintyMps, "m/s") { v -> Store.updateConditions { it.copy(windUncertaintyMps = v) } }
            numberField(S.labelRangeUncertainty, c.rangeUncertaintyM, "m") { v -> Store.updateConditions { it.copy(rangeUncertaintyM = v) } }
        }
    }

    private fun hitResults(out: HTMLElement, s: Shot, a: TargetAnalysis?) {
        val c = Store.data.conditions
        val inputs = inputs(s)
        val h = a?.hit
        val picture = out.el("div", "sight-picture")
        ToolPictures.target(picture, c.targetShape, inputs.widthM, inputs.heightM, h?.horizontalSdM, h?.verticalSdM)
        out.el("p", "hint", S.hitInputs(
            fmt(inputs.velocitySdMps, 1) + if (s.result.ammo.velocitySd.toNumber() == null) " ${S.assumed}" else "",
            fmt(inputs.groupRad / Units.MOA, 2) + if (s.result.weapon.groupMoa.toNumber() == null) " ${S.assumed}" else "",
        ))
        if (!out.working(a)) return
        out.el("p", "summary big", S.hitResult((h!!.probability * 100).roundToInt()))
        out.el("p", "hint", S.hitBreakdown(
            lengthText(h.verticalSdM), lengthText(h.fromVelocityM), lengthText(h.fromRangeM), lengthText(h.fromRifleM),
            lengthText(h.horizontalSdM), lengthText(h.fromWindM), lengthText(h.fromRifleM),
        ))
    }

    // Ranging with the reticle: a known size read on the reticle gives the distance.

    private fun rangingFields(body: HTMLElement) {
        val unit = Reticles.byId(Store.data.activeWeapon?.reticleId ?: "").unit.label
        body.row {
            numberField(S.labelRangingSize, ranging.first, "cm") { v -> ranging = v to ranging.second; shot?.let(::draw) }
            numberField(S.labelRangingReading, ranging.second, unit) { v -> ranging = ranging.first to v; shot?.let(::draw) }
        }
    }

    private fun rangingResults(out: HTMLElement, s: Shot, a: TargetAnalysis?) {
        val reticle = s.reticle ?: return
        val sizeCm = ranging.first.toNumber() ?: (inputs(s).heightM * 100)
        if (ranging.first.isBlank()) out.el("p", "hint", S.rangingAssumedSize(sizeCm.roundToInt()))
        val d = rangeFromSize(sizeCm / 100, (ranging.second.toNumber() ?: 0.0) * reticle.unit.radians) ?: return
        out.el("div", "tool-row") {
            el("span", "tool-label", S.rangingResultLabel)
            el("span", "tool-value", "${d.roundToInt()} m")
            button(S.actionUseDistance, "btn tonal small") { Store.updateConditions { it.copy(targetRangeM = d.roundToInt().toString()) } }
        }
    }

    // Shooting through an opening: the gaps the bullet needs from the hold point to each edge.

    private fun openingFields(body: HTMLElement) {
        val c = Store.data.conditions
        val diameterM = (Store.data.activeWeapon?.let { Store.data.ammoFor(it) }?.diameterMm?.toNumber() ?: 7.82) / 1000
        body.row {
            numberField(S.labelOpeningDistance, c.openingDistanceM, "m") { v -> Store.updateConditions { it.copy(openingDistanceM = v) } }
            numberField(S.labelOpeningMargin, c.openingMarginCm, "cm") { v -> Store.updateConditions { it.copy(openingMarginCm = v) } }
                .setAttribute("placeholder", fmt(OpeningClearance.recommendedMarginM(diameterM) * 100, 1))
        }
        body.row {
            numberField(S.labelWidth, c.openingWidthCm, "cm") { v -> Store.updateConditions { it.copy(openingWidthCm = v) } }
            numberField(S.labelHeight, c.openingHeightCm, "cm") { v -> Store.updateConditions { it.copy(openingHeightCm = v) } }
        }
    }

    private fun openingResults(out: HTMLElement, s: Shot, a: TargetAnalysis?) {
        val c = Store.data.conditions
        val distance = c.openingDistanceM.toNumber()?.takeIf { it > 0 }
        if (distance == null) {
            out.el("p", "hint", S.hintOpening)
            return
        }
        if (distance >= s.point.rangeM) {
            out.el("p", "error", S.openingBeyondTarget)
            return
        }
        if (!out.working(a)) return
        val atOpening = a!!.opening?.takeIf { abs(it.rangeM - distance) < 1e-6 } ?: return
        val diameterM = (s.result.ammo.diameterMm.toNumber() ?: 7.82) / 1000
        val widthM = c.openingWidthCm.toNumber()?.takeIf { it > 0 }?.div(100)
        val heightM = c.openingHeightCm.toNumber()?.takeIf { it > 0 }?.div(100)
        val cl = OpeningClearance.of(
            atOpening, a.point, diameterM,
            c.openingMarginCm.toNumber()?.div(100) ?: OpeningClearance.recommendedMarginM(diameterM),
            widthM, heightM, inputs(s).groupRad,
        ) ?: return
        if (widthM != null && heightM != null) ToolPictures.opening(out.el("div", "sight-picture"), widthM, heightM, cl)
        val unit = s.result.unit
        val digits = minOf(unit.decimals, 1)
        val up = cl.bulletUpM
        val right = cl.bulletRightM
        out.el("p", "summary", buildString {
            append(S.openingBullet).append(" ").append(if (up < 0) "↓" else "↑").append(lengthText(abs(up)))
            if (abs(right) >= 0.005) append("  ").append(if (right < 0) "←" else "→").append(lengthText(abs(right)))
        })
        out.el("p", "hint", S.openingGaps)
        val sidesEqual = abs(cl.leftM - cl.rightM) < 0.0005
        listOfNotNull(
            S.edgeBottom to (cl.belowM to cl.belowRad),
            S.edgeTop to (cl.aboveM to cl.aboveRad),
            if (sidesEqual) S.edgeSides to (cl.leftM to cl.leftRad) else null,
            if (!sidesEqual) S.edgeLeft to (cl.leftM to cl.leftRad) else null,
            if (!sidesEqual) S.edgeRight to (cl.rightM to cl.rightRad) else null,
        ).forEach { (label, gap) ->
            if (gap.first <= 0) out.resultRow(label, S.edgeInView)
            else out.resultRow(label, "≥ ${lengthText(gap.first)}", "${fmt(gap.second / unit.radians, digits)} ${unit.label}")
        }
        if (widthM != null && heightM != null) {
            val zone = cl.zone
            if (zone == null) {
                out.el("p", "error", S.openingTooSmall(lengthText(cl.leftM + cl.rightM), lengthText(cl.belowM + cl.aboveM)))
            } else {
                out.el("p", "summary", S.openingSwing(fmt(zone.horizontalRad * 180 / PI, 1), fmt(zone.verticalRad * 180 / PI, 1)))
                fun cover(m: Double) = if (m < 10) fmt(m, 1) else m.roundToInt().toString()
                out.el("p", "hint", S.openingCovers(
                    a.point.rangeM.roundToInt(),
                    cover(zone.widthM / zone.distanceM * a.point.rangeM),
                    cover(zone.heightM / zone.distanceM * a.point.rangeM),
                ))
            }
        }
    }
}

/**
 * A correction or gap with its unit, as on Android (Length.kt): under 1 cm in mm, under 10 cm in cm, both with one
 * decimal, from 10 cm whole centimetres.
 */
fun lengthText(m: Double): String {
    val mm = abs(m) * 1000
    val sign = if (m < 0) "-" else ""
    return when {
        (mm * 10).roundToInt() < 100 -> sign + fmt(mm, 1) + " mm"
        mm.roundToInt() < 100 -> sign + fmt(mm / 10, 1) + " cm"
        else -> sign + (mm / 10).roundToInt() + " cm"
    }
}
