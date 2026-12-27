package pl.ballistics.web

import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import pl.ballistics.core.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.atan2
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
        /** Reticle units per reticle unit on the picture (a second focal plane scope off its calibrated power). */
        val reticleScale: Double = 1.0,
        /** A diopter's target face and ring geometry, for the wind bracket's picture. */
        val diopterFace: Pair<IssfTarget, DiopterGeometry>? = null,
    )

    /** The wind bracket picture's eyes through a diopter: black centred, light wind, strong wind. */
    private var showBlack = true
    private var showLight = true
    private var showStrong = true

    private class Tool(val title: String, val fields: (HTMLElement) -> Unit, val results: (HTMLElement, Shot, TargetAnalysis?) -> Unit) {
        lateinit var out: HTMLElement
        lateinit var body: HTMLElement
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
            Tool(S.sectionBcTruing, ::bcFields, ::bcResults),
            if (Store.data.ui.charts.any { it in ChartKind.card }) Tool(S.sectionCharts, {}, ::chartResults) else null,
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
                t.fields(body)
                t.out = body.el("div", "tool-results")
                t.body = body
                head.onclick = {
                    val opening = t.title !in open
                    if (opening) open += t.title else open -= t.title
                    head.classList.toggle("open", opening)
                    if (opening) {
                        // Its results (and charts) are worked out before it unrolls, so it opens once to its full
                        // height instead of growing again when they come in.
                        Motion.open(body) { shot?.let { update(it, now = true) } }
                    } else {
                        Motion.close(body)
                        shot?.let { update(it) }
                    }
                    null
                }
                val isOpen = t.title in open
                head.classList.toggle("open", isOpen)
                body.style.display = if (isOpen) "" else "none"
            }
        }
    }

    /**
     * The shot changed (distance, conditions, turret): results now, the analysis a moment later ([now]: at once, for a
     * tool being opened). Until the new analysis is ready the last one stays, so the open tools keep their height.
     */
    fun update(s: Shot, now: Boolean = false) {
        shot = s
        val inputs = inputs(s)
        val key = listOf(s.result, s.distance, inputs)
        fun solve() {
            analysisKey = key
            analysis = runCatching { TargetAnalysis.of(s.result.setup, s.result.solution.zeroElevationRad, s.distance, inputs) }.getOrNull()
        }
        if (key != analysisKey) {
            timer?.let { window.clearTimeout(it) }
            timer = null
            if (open.isNotEmpty()) {
                if (now) solve()
                else timer = window.setTimeout({ solve(); shot?.let(::draw) }, 250)
            }
        }
        draw(s)
    }

    private fun draw(s: Shot) {
        tools.forEach { t ->
            if (t.title !in open) return@forEach
            // New results that are taller or shorter move the tools below smoothly.
            Motion.resize(t.body) {
                t.out.clear()
                t.results(t.out, s, analysis)
            }
        }
    }

    /** As on Android's Target tab: only the charts of open tools (and of Settings' list) are worked out. */
    private fun inputs(s: Shot): TargetInputs {
        val c = Store.data.conditions
        val wanted = buildSet {
            if (S.sectionWindBracket in open) add(ChartKind.BRACKET_DIRECTION)
            if (S.sectionRangeError in open) add(ChartKind.RANGE_ERROR)
            if (S.sectionHitProbability in open) add(ChartKind.HIT_RANGE)
            if (S.sectionCharts in open) addAll(ChartKind.card)
        }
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
            charts = Store.data.ui.charts intersect wanted,
            chartsToM = c.maxRangeM.toNumber()?.takeIf { it > 0 } ?: 1000.0,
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

    /**
     * The holds on the reticle, as on Android: a scope's reticle slice (a hold on the side the bullet drifts to,
     * opposite the correction); a diopter's tunnel with the black held in the ring, or clicks on a strip.
     */
    private fun bracketPicture(out: HTMLElement, s: Shot, lo: Double, hi: Double, unit: Scale) {
        val diopter = s.result.weapon.sightType == SightType.DIOPTER
        val reticle = s.reticle
        fun x(rad: Double) = if (diopter || reticle == null) rad / unit.radians else -rad / reticle.unit.radians * s.reticleScale
        val holds = buildList {
            add(SightPicture.BracketHold(x(lo), side(lo, unit), strong = false))
            if (abs(hi - lo) > 1e-9) add(SightPicture.BracketHold(x(hi), side(hi, unit), strong = true))
        }.filter { it.x.isFinite() }
        val face = s.diopterFace
        if (face == null) {
            if (holds.isNotEmpty()) SightPicture.bracket(out, reticle, holds, minWidth = if (diopter) 10.0 else null)
            return
        }
        // A correction R lands the shot left, so the black is held left.
        val blacks = holds.map { SightPicture.BracketHold(-it.x * unit.radians, it.hold, it.strong) }
        val box = out.el("div", "bracket-diopter")
        fun draw() {
            box.clear()
            val shown = blacks.filter { if (it.strong) showStrong else showLight }
            val count = (if (showBlack) 1 else 0) + shown.size
            val pic = box.el("div", "bracket-pic")
            SightPicture.diopterBracket(pic, face.first, face.second, s.distance, shown, showBlack)
            // The eyes in a row under the tunnel (Krzysiek's pick); the picture keeps the whole width.
            box.el("div", "bracket-eyes") {
                fun eye(on: Boolean, color: String, label: String, flip: () -> Unit) = el("button", if (on) "icon-btn eye" else "icon-btn eye off") {
                    setAttribute("type", "button")
                    setAttribute("aria-label", label)
                    innerHTML = if (on) Icons.EYE else Icons.EYE_OFF
                    style.color = color
                    // At least one preview stays on.
                    onclick = { if (!on || count > 1) { flip(); draw() }; null }
                }
                eye(showBlack, "#111111", S.bracketShowBlack) { showBlack = !showBlack }
                if (blacks.any { !it.strong }) eye(showLight, BRACKET_LIGHT, S.bracketShowLight) { showLight = !showLight }
                if (blacks.any { it.strong }) eye(showStrong, BRACKET_STRONG, S.bracketShowStrong) { showStrong = !showStrong }
            }
        }
        draw()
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
        bracketPicture(out, s, lo, hi, unit)
        out.el("p", "hint", S.hintBracketAfterTurret)
        val sw = a.bracketSweep ?: return
        val light = sw.light.map { (d, c) -> d to c - s.dialedRightRad }
        val strong = sw.strong.map { (d, c) -> d to c - s.dialedRightRad }
        val c = Store.data.conditions
        val from = c.windFromMinDeg.toNumber()?.mod(360.0)
        val to = c.windFromMaxDeg.toNumber()?.mod(360.0)
        // The forecast's swing of direction, clockwise; dropped once the direction is set outside it by hand.
        val bands = if (from != null && to != null && inArc(b.fromDeg, from, to)) arc(from, to) else emptyList()
        val spreadText = S.bracketSpread(fmt(abs(hi - lo) / unit.radians, unit.decimals), unit.label, lengthText(abs(hi - lo) * a.point.rangeM))
        fun pair(l: Double, st: Double) = listOf(side(l, unit) to BRACKET_LIGHT, " – " to css("--text"), side(st, unit) to BRACKET_STRONG)
        Charts.line(
            out, S.chartBracketDirection(unit.label, a.point.rangeM.roundToInt()),
            listOf(
                ChartSeries("${fmt(b.minMps, 1)} m/s", BRACKET_LIGHT, light.map { (d, v) -> d to v / unit.radians }),
                ChartSeries("${fmt(b.maxMps, 1)} m/s", BRACKET_STRONG, strong.map { (d, v) -> d to v / unit.radians }),
            ),
            xTicks = (0..4).map { it * 90.0 },
            xLabel = { clockText(it) },
            yLabel = { v -> side(v * unit.radians, unit) },
            markerX = b.fromDeg,
            xValue = { S.windFromClock(clockText(it)) },
            points = listOf(
                ChartPoint(b.fromDeg, lo / unit.radians, BRACKET_LIGHT),
                ChartPoint(b.fromDeg, hi / unit.radians, BRACKET_STRONG, pair(lo, hi), "${clockText(b.fromDeg)} · $spreadText"),
            ),
            fillBetween = BRACKET_SPREAD,
            readout = { x ->
                val l = light.valueAt(x)
                val st = strong.valueAt(x)
                if (l == null || st == null) emptyList()
                else listOf(
                    ChartPoint(x, l / unit.radians, BRACKET_LIGHT),
                    ChartPoint(x, st / unit.radians, BRACKET_STRONG, pair(l, st),
                        "${clockText(x)} · ↔ ${fmt(abs(st - l) / unit.radians, unit.decimals)} ${unit.label}"),
                )
            },
            xBands = bands,
            xBandLabel = if (from != null && to != null) S.chartForecastDirection(clockText(from), clockText(to)) else null,
        )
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
        val curve = a.rangeCurve.map { it.errorM to it.missM * 100 }
        if (curve.size < 2) return
        val half = heightCm / 2
        val color = chartColors[1]
        fun signed(e: Double) = if (e > 0.5) "+" + e.roundToInt() else if (e < -0.5) "−" + abs(e).roundToInt() else "0"
        Charts.line(
            out, S.chartRangeError, listOf(ChartSeries("", color, curve)),
            xTicks = listOf(-50.0, -25.0, 0.0, 25.0, 50.0).filter { e -> a.rangeCurve.any { abs(it.errorM - e) < 1e-6 } },
            xLabel = ::signed,
            yLabel = { v -> if (abs(v) < 1e-9) "0" else (if (v > 0) "↑" else "↓") + abs(v).roundToInt() },
            markerX = 0.0,
            points = listOfNotNull(t.shortM?.let { ChartPoint(it, half, color) }, t.longM?.let { ChartPoint(it, -half, color) }),
            yBand = -half..half,
            readout = { x ->
                listOfNotNull(curve.valueAt(x)?.let { v ->
                    ChartPoint(x, v, color, (if (v >= 0) "↑" else "↓") + lengthText(abs(v) / 100), "${signed(x)} m")
                })
            },
        )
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
        if (a!!.hitByRange.size < 2) return
        val curve = listOf(0.0 to 100.0) + a.hitByRange.map { (r, p) -> r to p * 100 }
        val to = a.hitByRange.last().first
        val color = chartColors[2]
        Charts.line(
            out, S.chartHitRange, listOf(ChartSeries("", color, curve)),
            xTicks = niceTicks(0.0, to).filter { it <= to + 1e-6 },
            xLabel = { it.roundToInt().toString() },
            yLabel = { "${it.roundToInt()} %" },
            markerX = a.point.rangeM,
            points = listOf(ChartPoint(a.point.rangeM, h.probability * 100, color, "${(h.probability * 100).roundToInt()} %", "${a.point.rangeM.roundToInt()} m")),
            readout = { x -> listOfNotNull(curve.valueAt(x)?.let { v -> ChartPoint(x, v, color, "${v.roundToInt()} %", "${x.roundToInt()} m") }) },
            onPick = ::useDistance,
        )
    }

    private fun useDistance(m: Double) {
        val max = Store.data.conditions.maxRangeM.toNumber()?.takeIf { it > 0 } ?: 1000.0
        Store.updateConditions { it.copy(targetRangeM = m.coerceIn(1.0, max).roundToInt().toString()) }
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
            button(S.actionUseDistance, "btn tonal compact") { Store.updateConditions { it.copy(targetRangeM = d.roundToInt().toString()) } }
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
    // Charts: wind drift by speed and by direction, spin drift by distance, Coriolis and Eötvös by azimuth.

    private fun chartResults(out: HTMLElement, s: Shot, a: TargetAnalysis?) {
        if (!out.working(a)) return
        a!!
        val unit = s.result.unit
        val digits = unit.decimals
        val charts = Store.data.ui.charts
        fun correction(v: Double) = side(v * unit.radians, unit)
        val wind = s.result.setup.conditions.winds.firstOrNull()
        if (ChartKind.WIND_SPEED in charts) Charts.line(
            out, S.chartWindSpeed(unit.label),
            TargetAnalysis.DIRECTIONS.mapIndexed { i, d ->
                ChartSeries(S.windFromClock(clockText(d)), chartColors[i % chartColors.size], a.bySpeed[d].orEmpty().map { (v, c) -> v to c / unit.radians })
            },
            xTicks = TargetAnalysis.SPEEDS.filter { it.roundToInt() % 2 == 0 },
            xLabel = { it.roundToInt().toString() },
            yLabel = ::correction,
            markerX = wind?.speedMps?.takeIf { it > 0 },
            markAllSeries = true,
            xValue = { "${fmt(it, 1)} m/s" },
        )
        if (ChartKind.WIND_DIRECTION in charts) Charts.line(
            out, S.chartWindDirection(unit.label),
            TargetAnalysis.DIRECTION_SPEEDS.mapIndexed { i, v ->
                ChartSeries("${v.roundToInt()} m/s", chartColors[i % chartColors.size], a.byDirection[v].orEmpty().map { (d, c) -> d to c / unit.radians })
            },
            xTicks = (0..12).map { it * 30.0 },
            xLabel = { clockText(it) },
            yLabel = ::correction,
            markerX = wind?.fromRad?.let { (it * 180 / PI).mod(360.0) },
            markAllSeries = true,
            xValue = { S.windFromClock(clockText(it)) },
        )

        val drift = s.result.solution.points.filter { it.rangeM > 0 }
        if (ChartKind.SPIN_DRIFT in charts) {
            if (drift.any { it.spinDriftM != 0.0 }) {
                // Spin drift pushes the bullet one way and grows with distance; the correction is the other way.
                fun corr(p: TrajectoryPoint) = -atan2(p.spinDriftM, p.rangeM) / unit.radians
                val sideText = if (drift.sumOf { corr(it) } >= 0) "R" else "L"
                fun held(v: Double) = if (abs(v) < 0.5 * pow10(-digits)) "0" else sideText + fmt(abs(v), digits)
                val p = a.point
                val series = drift.map { it.rangeM to abs(corr(it)) }
                val driftCm = drift.map { it.rangeM to abs(it.spinDriftM) * 100 }
                val color = chartColors[0]
                Charts.line(
                    out, S.chartSpinDrift(unit.label), listOf(ChartSeries("", color, series)),
                    xTicks = niceTicks(0.0, drift.last().rangeM).filter { it <= drift.last().rangeM },
                    xLabel = { it.roundToInt().toString() },
                    yLabel = ::held,
                    markerX = s.distance,
                    xValue = { "${it.roundToInt()} m" },
                    points = listOf(ChartPoint(p.rangeM, abs(corr(p)), color, "${held(abs(corr(p)))} ${unit.label}", S.spinDriftPoint(lengthText(abs(p.spinDriftM)), p.rangeM.roundToInt()))),
                    readout = { x ->
                        listOfNotNull(series.valueAt(x)?.let { v ->
                            ChartPoint(x, v, color, "${held(v)} ${unit.label}", S.spinDriftPoint(lengthText((driftCm.valueAt(x) ?: 0.0) / 100), x.roundToInt()))
                        })
                    },
                    onPick = ::useDistance,
                )
            } else out.el("p", "hint", if (s.result.setup.options.spinDrift) S.spinDriftNeedsData else S.spinDriftOff)
        }

        // Coriolis and Eötvös by direction of fire, without wind, at the chosen distance.
        if (ChartKind.AZIMUTH_WINDAGE in charts || ChartKind.AZIMUTH_ELEVATION in charts) {
            val rows = a.byAzimuth
            if (rows.size > 1) {
                val az = (s.result.setup.conditions.azimuthRad * 180 / PI).mod(360.0)
                val range = a.point.rangeM.roundToInt()
                fun compass(deg: Double) = when (deg.roundToInt()) { 0, 360 -> "N"; 90 -> "E"; 180 -> "S"; 270 -> "W"; else -> "" }
                fun upDown(v: Double) = if (abs(v) < 0.5 * pow10(-(digits + 1))) "0" else (if (v > 0) "↑" else "↓") + fmt(abs(v), digits + 1)
                fun chart(title: String, color: String, value: (AzimuthRow) -> Double, label: (Double) -> String) {
                    val curve = rows.map { it.azimuthDeg to value(it) / unit.radians }
                    val here = curve.valueAt(az) ?: return
                    Charts.line(
                        out, title, listOf(ChartSeries("", color, curve)),
                        xTicks = (0..4).map { it * 90.0 },
                        xLabel = ::compass,
                        yLabel = label,
                        markerX = az,
                        xValue = { "${it.roundToInt().mod(360)}° ${compassPoint(it)}" },
                        points = listOf(ChartPoint(az, here, color, "${label(here)} ${unit.label}", "${az.roundToInt()}° · $range m")),
                        readout = { x -> listOfNotNull(curve.valueAt(x)?.let { v -> ChartPoint(x, v, color, "${label(v)} ${unit.label}", "${x.roundToInt()}° · $range m") }) },
                    )
                }
                if (ChartKind.AZIMUTH_WINDAGE in charts) chart(S.chartAzimuthWindage(unit.label, range), chartColors[0], { it.windageRad }, ::correction)
                if (ChartKind.AZIMUTH_ELEVATION in charts) chart(S.chartAzimuthElevation(unit.label, range), chartColors[1], { it.elevationChangeRad }, ::upDown)
            } else out.el("p", "hint", S.azimuthChartsNeedCoriolis)
        }
    }

    // BC from range data: two measured velocities, or the elevation that centred the group at a known distance.

    private var bcByVelocity = false
    private val bcInput = mutableMapOf<String, String>()
    private var bcAsking = false

    private fun bcFields(body: HTMLElement) {
        val holder = body.el("div")
        fun fields() {
            holder.clear()
            val s = shot
            holder.select(S.labelBcMethod, listOf(false to S.bcMethodDrop, true to S.bcMethodVelocity), bcByVelocity, wide = true) { v ->
                bcByVelocity = v; bcAsking = false; fields(); shot?.let(::draw)
            }
            fun field(key: String, label: String, unit: String, placeholder: String? = null) =
                holder.numberField(label, bcInput[key] ?: "", unit) { v -> bcInput[key] = v; bcAsking = false; shot?.let(::draw) }
                    .also { f -> placeholder?.let { f.setAttribute("placeholder", it) } }
            if (bcByVelocity) {
                holder.row {
                    field("nearRange", S.labelNearDistance, "m", "0")
                    field("nearVelocity", S.labelNearVelocity, "m/s", s?.result?.solution?.muzzleVelocityMps?.roundToInt()?.toString())
                }
                holder.row {
                    field("farRange", S.labelFarDistance, "m")
                    field("farVelocity", S.labelFarVelocity, "m/s")
                }
            } else {
                holder.row {
                    field("dropRange", S.labelBcDistance, "m", s?.point?.rangeM?.roundToInt()?.toString())
                    field("correction", S.labelElevationUp, s?.result?.unit?.label ?: "")
                }
                holder.el("p", "hint", S.bcDropHint)
            }
        }
        fields()
        bcRefreshFields = ::fields
    }

    /** Draws the fields again once a shot is known (their placeholders come from it). */
    private var bcRefreshFields: (() -> Unit)? = null
    private var bcFieldsFor: Any? = null

    private fun bcResults(out: HTMLElement, s: Shot, a: TargetAnalysis?) {
        val forKey = listOf(s.result.unit.label, s.result.solution.muzzleVelocityMps.roundToInt(), s.point.rangeM.roundToInt())
        if (forKey != bcFieldsFor) { bcFieldsFor = forKey; bcRefreshFields?.invoke() }
        val ammo = s.result.ammo
        if (ammo.dragType == DragType.CUSTOM) {
            out.el("p", "hint", S.bcNeedsGModel)
            return
        }
        val function = DragFunction.valueOf(ammo.dragType.name)
        val unit = s.result.unit
        val turret = s.result.elevationTurret
        val step = turret.click ?: unit.defaultClick.toDouble()
        val velocityError = 3.0
        fun num(key: String) = bcInput[key]?.toNumber()
        val bc = runCatching {
            if (bcByVelocity) {
                val far = num("farRange") ?: return
                val farV = num("farVelocity") ?: return
                s.result.setup.bcFromVelocities(function, num("nearRange") ?: 0.0, num("nearVelocity") ?: s.result.solution.muzzleVelocityMps, far, farV, velocityError)
            } else {
                val c = num("correction") ?: return
                s.result.setup.bcFromDrop(function, num("dropRange") ?: s.point.rangeM, turret.angle(c), turret.angle(step))
            }
        }.getOrNull()
        if (bc == null) {
            out.el("p", "error", S.bcNoFit)
            return
        }
        val newBc = fmt(bc.bc, 3)
        out.el("div", "tool-row") {
            el("span", "tool-value", S.bcResult(function.name, newBc))
            if (!bcAsking) button(S.actionApplyToLoad, "btn tonal compact") { bcAsking = true; shot?.let(::draw) }
        }
        val spread = if (bcByVelocity) "±${velocityError.roundToInt()} m/s" else "±$step ${unit.label}"
        out.el("p", "hint", S.bcResultDetails(spread, bc.low?.let { fmt(it, 3) } ?: "?", bc.high?.let { fmt(it, 3) } ?: "?", ammo.bc))
        if (bcAsking) out.el("div", "bc-save") {
            // As on Android: the old value and the difference, green for a higher BC, red for a lower one.
            el("p", "hint", ammo.name)
            el("p", "summary") {
                el("span", null, "${function.name}  ${ammo.bc.ifBlank { "—" }} → $newBc")
                ammo.bc.toNumber()?.let { old ->
                    val diff = newBc.toDouble() - old
                    el("span", if (diff > 0) "gain" else if (diff < 0) "loss" else "hint", "  " + (if (diff >= 0) "+" else "−") + fmt(abs(diff), 3))
                }
            }
            el("div", "button-row") {
                button(S.actionCancel, "btn text") { bcAsking = false; shot?.let(::draw) }
                button(S.actionNewLoadCopy, "btn tonal compact") {
                    val name = S.bcCopyName(ammo.name, newBc)
                    Store.update { d -> d.copy(ammo = d.ammo + ammo.copy(id = newId(), name = name, bc = newBc)) }
                    bcAsking = false
                    toast(S.toastBcCopySaved(name))
                }
                button(S.actionReplaceBc, "btn tonal compact") {
                    Store.update { d -> d.copy(ammo = d.ammo.map { if (it.id == ammo.id) it.copy(bc = newBc) else it }) }
                    bcAsking = false
                    toast(S.toastBcSaved(newBc, ammo.name))
                }
            }
        }
    }

    private fun css(name: String): String =
        window.getComputedStyle(kotlinx.browser.document.documentElement!!).getPropertyValue(name).trim()

    private const val BRACKET_LIGHT = "#1E88E5"
    private const val BRACKET_STRONG = "#E53935"
    private const val BRACKET_SPREAD = "#F08A24"

    /** The stretch clockwise from [from] to [to] degrees, split in two where it passes north. */
    private fun arc(from: Double, to: Double): List<ClosedFloatingPointRange<Double>> =
        if (from <= to) listOf(from..to) else listOf(from..360.0, 0.0..to)

    private fun inArc(deg: Double, from: Double, to: Double): Boolean {
        val d = deg.mod(360.0)
        return if (from <= to) d in from..to else d >= from || d <= to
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
