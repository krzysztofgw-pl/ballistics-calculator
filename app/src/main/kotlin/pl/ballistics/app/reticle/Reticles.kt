package pl.ballistics.app.reticle

import androidx.annotation.StringRes
import pl.ballistics.app.R
import pl.ballistics.app.data.AngularUnit
import pl.ballistics.app.data.FocalPlane
import pl.ballistics.app.data.SightType
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

enum class Weight { FINE, MEDIUM, HEAVY }

/** Reticle elements in the reticle's own angular unit; x to the right, y up. */
sealed interface Mark {
    /** [width], when given, is the line's real thickness in the reticle's unit (lit holographic lines) and wins over [weight]. */
    data class Line(val x1: Double, val y1: Double, val x2: Double, val y2: Double, val weight: Weight = Weight.FINE, val width: Double? = null) : Mark
    data class Dot(val x: Double, val y: Double, val r: Double) : Mark
    data class Label(val x: Double, val y: Double, val text: String) : Mark
    /** A circle of radius [r] drawn as a line [width] thick (both in the reticle's unit), as on holographic sights. */
    data class Ring(val x: Double, val y: Double, val r: Double, val width: Double) : Mark
}

/**
 * A generic reticle pattern. Subtensions are exact at the calibrated
 * magnification; in a first focal plane scope that is every magnification.
 *
 * @param extent half-width of the visible field, in [unit].
 * @param family reticles that are the same design in MRAD and MOA share a family.
 * @param graduation the finest scale step, in [unit]; null for a reticle without a scale.
 * @param focalPlane and [calibratedMagnification] are known for reticles of a specific scope;
 *   picking the reticle sets them on the rifle.
 * @param sight the kind of sight the reticle belongs to; red dot and holographic marks are illuminated and seen at 1×.
 */
data class Reticle(
    val id: String,
    @StringRes val name: Int,
    val unit: AngularUnit,
    val extent: Double,
    val marks: List<Mark>,
    @StringRes val family: Int = name,
    val focalPlane: FocalPlane? = null,
    val calibratedMagnification: Double? = null,
    val graduation: Double? = null,
    val sight: SightType = SightType.SCOPE,
) {
    /** Drawn lit (red), as a red dot's or holographic sight's mark is. */
    val illuminated: Boolean get() = sight.collimator
}

object Reticles {
    val all: List<Reticle> by lazy {
        val duplex = duplex()
        listOf(
            mradHash(), moaHash(),
            mradTree(), moaTree(),
            milDot(),
            duplex, inUnit(duplex, "duplex-mrad", R.string.reticle_duplex_mrad, AngularUnit.MRAD),
            dls1(), dls3(),
            dlr3(),
            redDot("rd-dot-1", R.string.reticle_dot_1, 1.0),
            redDot("rd-dot-2", R.string.reticle_dot_2, 2.0),
            redDot("rd-dot-3", R.string.reticle_dot_3, 3.0),
            circleDot(),
            holoRingDot(),
            holoDot(),
            holoRingTwoDots(),
            holoRingFourDots(),
            holoDangerClose(),
            ebrCqb(),
        )
    }

    fun byId(id: String): Reticle = all.find { it.id == id } ?: all.first()

    /** A diopter's "reticle": nothing to draw; it only carries the unit (MRAD) the target screen works in. */
    val none: Reticle = Reticle("none", R.string.sight_diopter, AngularUnit.MRAD, 12.0, emptyList(), sight = SightType.DIOPTER)

    /** Reticles whose scale can be redrawn with another step, by id. */
    private val regraduate: Map<String, (Double) -> Reticle> = mapOf(
        "mrad-hash" to ::mradHash, "moa-hash" to ::moaHash,
        "mrad-tree" to ::mradTree, "moa-tree" to ::moaTree,
        "dls-1" to ::dls1, "dls-3" to ::dls3, "dlr-3" to ::dlr3,
    )

    fun canRegraduate(reticle: Reticle) = reticle.id in regraduate

    /**
     * [id]'s reticle with its scale drawn every [graduation] instead of the design's step, for a scope
     * whose reticle is finer or coarser. Steps under a tenth of the design's are ignored.
     */
    fun byId(id: String, graduation: Double?): Reticle {
        val base = byId(id)
        val build = regraduate[base.id] ?: return base
        val g = graduation?.takeIf { base.graduation != null && it >= base.graduation / 10 && it <= base.extent } ?: return base
        return if (abs(g - base.graduation!!) < 1e-9) base else build(g)
    }

    /** One reticle per design, whatever its unit: the first listed version stands for the design. */
    val designs: List<Reticle> get() = all.distinctBy { it.family }

    /** The id that settings for [reticle]'s design are stored under, the same for its MRAD and MOA versions. */
    fun designKey(reticle: Reticle): String = all.first { it.family == reticle.family }.id

    /** One entry per design, in [unit] when the design comes in it. */
    fun families(unit: AngularUnit, sight: SightType = SightType.SCOPE): List<Reticle> =
        all.filter { it.sight == sight }.groupBy { it.family }.values.map { v -> v.find { it.unit == unit } ?: v.first() }

    /** The reticle a rifle starts with when its sight becomes [sight]. */
    fun defaultFor(sight: SightType): Reticle = all.first { it.sight == sight || (sight == SightType.DIOPTER && it.sight == SightType.SCOPE) }

    /** The MRAD and MOA versions of [reticle]'s design. */
    fun variants(reticle: Reticle): List<Reticle> = all.filter { it.family == reticle.family }

    /** [reticle]'s design in [unit], or [reticle] itself when there is no such version. */
    fun variant(reticle: Reticle, unit: AngularUnit): Reticle = variants(reticle).find { it.unit == unit } ?: reticle

    /** The same plain design measured in another unit; only for reticles without a scale. */
    private fun inUnit(r: Reticle, id: String, @StringRes name: Int, unit: AngularUnit): Reticle {
        val k = r.unit.radians / unit.radians
        return Reticle(id, name, unit, r.extent * k, r.marks.map { m ->
            when (m) {
                is Mark.Line -> m.copy(x1 = m.x1 * k, y1 = m.y1 * k, x2 = m.x2 * k, y2 = m.y2 * k, width = m.width?.let { it * k })
                is Mark.Dot -> m.copy(x = m.x * k, y = m.y * k, r = m.r * k)
                is Mark.Label -> m.copy(x = m.x * k, y = m.y * k)
                is Mark.Ring -> m.copy(x = m.x * k, y = m.y * k, r = m.r * k, width = m.width * k)
            }
        }, r.family, r.focalPlane, r.calibratedMagnification, r.graduation, r.sight)
    }

    private fun label(v: Double) = abs(v).let { if (it % 1.0 == 0.0) it.roundToInt().toString() else it.toString() }

    /** Crosshair with ticks every [minor], longer every [half] and [major]; numbers every [labelEvery]. */
    private fun MutableList<Mark>.tickedCross(
        left: Double, right: Double, down: Double, up: Double,
        minor: Double, half: Double, major: Double, labelEvery: Double, tick: Double,
    ) {
        add(Mark.Line(-left, 0.0, right, 0.0))
        add(Mark.Line(0.0, -down, 0.0, up))
        val n = floor(maxOf(left, right, down, up) / minor + 1e-9).toInt()
        for (i in 1..n) {
            val v = i * minor
            val len = when {
                isMultiple(v, major) -> tick
                isMultiple(v, half) -> tick * 0.7
                else -> tick * 0.4
            }
            if (v <= right + 1e-9) add(Mark.Line(v, -len, v, len))
            if (v <= left + 1e-9) add(Mark.Line(-v, -len, -v, len))
            if (v <= up + 1e-9) add(Mark.Line(-len, v, len, v))
            if (v <= down + 1e-9) add(Mark.Line(-len, -v, len, -v))
            if (isMultiple(v, labelEvery)) {
                if (v <= right + 1e-9) add(Mark.Label(v, -tick * 2.2, label(v)))
                if (v <= left + 1e-9) add(Mark.Label(-v, -tick * 2.2, label(v)))
                if (v <= down + 1e-9) add(Mark.Label(-tick * 2.6, -v, label(v)))
            }
        }
    }

    private fun isMultiple(v: Double, step: Double) = abs(v / step - (v / step).roundToInt()) < 1e-6

    private fun MutableList<Mark>.posts(from: Double, to: Double) {
        add(Mark.Line(from, 0.0, to, 0.0, Weight.HEAVY))
        add(Mark.Line(-from, 0.0, -to, 0.0, Weight.HEAVY))
        add(Mark.Line(0.0, from, 0.0, to, Weight.HEAVY))
        add(Mark.Line(0.0, -from, 0.0, -to, Weight.HEAVY))
    }

    private fun mradHash(g: Double = 0.2) = Reticle("mrad-hash", R.string.reticle_mrad_hash, AngularUnit.MRAD, 12.0, family = R.string.reticle_family_hash, graduation = g, marks = buildList<Mark> {
        tickedCross(10.0, 10.0, 10.0, 6.0, minor = g, half = 0.5, major = 1.0, labelEvery = 2.0, tick = 0.3)
        add(Mark.Line(10.0, 0.0, 12.0, 0.0, Weight.HEAVY))
        add(Mark.Line(-10.0, 0.0, -12.0, 0.0, Weight.HEAVY))
        add(Mark.Line(0.0, -10.0, 0.0, -12.0, Weight.HEAVY))
        add(Mark.Line(0.0, 6.0, 0.0, 12.0, Weight.HEAVY))
    })

    /** Holdover grid: a dot every 1 mil, rows widening with drop, like modern "tree" reticles. */
    private fun mradTree(g: Double = 0.2) = Reticle("mrad-tree", R.string.reticle_mrad_tree, AngularUnit.MRAD, 12.0, family = R.string.reticle_family_tree, graduation = g, marks = buildList<Mark> {
        tickedCross(10.0, 10.0, 12.0, 6.0, minor = g, half = 0.5, major = 1.0, labelEvery = 2.0, tick = 0.25)
        for (row in 1..11) {
            val y = -row.toDouble()
            val width = minOf(1 + row / 2, 6)
            for (k in 1..width) {
                add(Mark.Dot(k.toDouble(), y, 0.06))
                add(Mark.Dot(-k.toDouble(), y, 0.06))
                add(Mark.Line(k - 0.5, y - 0.08, k - 0.5, y + 0.08))
                add(Mark.Line(-(k - 0.5), y - 0.08, -(k - 0.5), y + 0.08))
            }
        }
        add(Mark.Line(10.0, 0.0, 12.0, 0.0, Weight.HEAVY))
        add(Mark.Line(-10.0, 0.0, -12.0, 0.0, Weight.HEAVY))
        add(Mark.Line(0.0, 6.0, 0.0, 12.0, Weight.HEAVY))
    })

    private fun milDot() = Reticle("mil-dot", R.string.reticle_mil_dot, AngularUnit.MRAD, 8.0, graduation = 1.0, marks = buildList<Mark> {
        add(Mark.Line(-5.0, 0.0, 5.0, 0.0))
        add(Mark.Line(0.0, -5.0, 0.0, 5.0))
        for (k in 1..4) {
            val v = k.toDouble()
            add(Mark.Dot(v, 0.0, 0.125)); add(Mark.Dot(-v, 0.0, 0.125))
            add(Mark.Dot(0.0, v, 0.125)); add(Mark.Dot(0.0, -v, 0.125))
        }
        posts(5.0, 8.0)
    })

    private fun moaHash(g: Double = 2.0) = Reticle("moa-hash", R.string.reticle_moa_hash, AngularUnit.MOA, 40.0, family = R.string.reticle_family_hash, graduation = g, marks = buildList<Mark> {
        tickedCross(30.0, 30.0, 34.0, 20.0, minor = g, half = 10.0, major = 10.0, labelEvery = 10.0, tick = 1.0)
        posts(34.0, 40.0)
    })

    private fun moaTree(g: Double = 2.0) = Reticle("moa-tree", R.string.reticle_moa_tree, AngularUnit.MOA, 40.0, family = R.string.reticle_family_tree, graduation = g, marks = buildList<Mark> {
        tickedCross(30.0, 30.0, 38.0, 20.0, minor = g, half = 10.0, major = 10.0, labelEvery = 10.0, tick = 0.9)
        for (row in 1..9) {
            val y = -4.0 * row
            val width = minOf(1 + row / 2, 6)
            for (k in 1..width) {
                add(Mark.Dot(4.0 * k, y, 0.25))
                add(Mark.Dot(-4.0 * k, y, 0.25))
            }
        }
        add(Mark.Line(30.0, 0.0, 40.0, 0.0, Weight.HEAVY))
        add(Mark.Line(-30.0, 0.0, -40.0, 0.0, Weight.HEAVY))
        add(Mark.Line(0.0, 20.0, 0.0, 40.0, Weight.HEAVY))
    })

    /**
     * Delta Optical Stryker HD DLS-1: MRAD, second focal plane, calibrated at 40x.
     * Delta publishes 0.2 and 1 MRAD markings, 0.005 MRAD lines and a 0.03 MRAD
     * centre point; the extent of the scale is drawn to the published diagram.
     */
    private fun dls1(g: Double = 0.2) = Reticle("dls-1", R.string.reticle_dls_1, AngularUnit.MRAD, 12.0, family = R.string.reticle_family_dls_1_3,
        focalPlane = FocalPlane.SFP, calibratedMagnification = 40.0, graduation = g, marks = buildList<Mark> {
        tickedCross(10.0, 10.0, 10.0, 5.0, minor = g, half = 0.5, major = 1.0, labelEvery = 5.0, tick = 0.25)
        add(Mark.Dot(0.0, 0.0, 0.015))
        add(Mark.Line(10.0, 0.0, 12.0, 0.0, Weight.HEAVY))
        add(Mark.Line(-10.0, 0.0, -12.0, 0.0, Weight.HEAVY))
        add(Mark.Line(0.0, -10.0, 0.0, -12.0, Weight.HEAVY))
        add(Mark.Line(0.0, 5.0, 0.0, 12.0, Weight.HEAVY))
    })

    /** DLS-3: the DLS-1 layout scaled in MOA, with 1 and 5 MOA markings. */
    private fun dls3(g: Double = 1.0) = Reticle("dls-3", R.string.reticle_dls_3, AngularUnit.MOA, 40.0, family = R.string.reticle_family_dls_1_3,
        focalPlane = FocalPlane.SFP, calibratedMagnification = 40.0, graduation = g, marks = buildList<Mark> {
        tickedCross(34.0, 34.0, 34.0, 17.0, minor = g, half = 5.0, major = 5.0, labelEvery = 10.0, tick = 0.9)
        add(Mark.Dot(0.0, 0.0, 0.05))
        add(Mark.Line(34.0, 0.0, 40.0, 0.0, Weight.HEAVY))
        add(Mark.Line(-34.0, 0.0, -40.0, 0.0, Weight.HEAVY))
        add(Mark.Line(0.0, -34.0, 0.0, -40.0, Weight.HEAVY))
        add(Mark.Line(0.0, 17.0, 0.0, 40.0, Weight.HEAVY))
    })

    /**
     * Delta Optical Stryker HD 3.5-21x44 FFP DLR-3: MRAD, first focal plane, so the
     * subtensions hold at every magnification. Drawn from Delta's published diagram: a broken centre,
     * 0.2 MRAD ticks out to 1 ([g] when the scope's reticle differs), then 0.5 MRAD ticks, numbered at 5 and 10, a
     * T-bar at 3 MRAD up and heavy side posts from 5.5 MRAD.
     */
    private fun dlr3(g: Double = 0.2) = Reticle("dlr-3", R.string.reticle_dlr_3, AngularUnit.MRAD, 10.5, focalPlane = FocalPlane.FFP, graduation = g, marks = buildList<Mark> {
        // Broken centre: two short dashes on each arm around a fine dot.
        for ((from, to) in listOf(0.08 to 0.18, 0.26 to 0.34)) {
            add(Mark.Line(from, 0.0, to, 0.0)); add(Mark.Line(-from, 0.0, -to, 0.0))
            add(Mark.Line(0.0, from, 0.0, to)); add(Mark.Line(0.0, -from, 0.0, -to))
        }
        add(Mark.Dot(0.0, 0.0, 0.02))
        add(Mark.Line(0.42, 0.0, 5.5, 0.0)); add(Mark.Line(-0.42, 0.0, -5.5, 0.0))
        add(Mark.Line(0.0, 0.42, 0.0, 3.0)); add(Mark.Line(0.0, -0.42, 0.0, -10.5))
        add(Mark.Line(5.5, 0.0, 10.5, 0.0, Weight.HEAVY)); add(Mark.Line(-5.5, 0.0, -10.5, 0.0, Weight.HEAVY))

        fun len(v: Double) = when {
            abs(v - v.roundToInt()) < 1e-6 -> 0.16
            else -> 0.08
        }
        // Fine ticks every [g] between the broken centre and 1 MRAD, then every 0.5.
        val fine = generateSequence(g) { it + g }.takeWhile { it < 1.0 - 1e-9 }.filter { it > 0.42 }.toList()
        val stops = fine + generateSequence(1.0) { it + 0.5 }.takeWhile { it <= 10.0 + 1e-9 }
        for (v in stops) {
            val l = len(v)
            if (v <= 5.0 + 1e-9) {
                val h = if (abs(v - 5.0) < 1e-6) 0.35 else l
                add(Mark.Line(v, -h, v, h)); add(Mark.Line(-v, -h, -v, h))
            }
            if (v < 3.0 - 1e-9) add(Mark.Line(-l, v, l, v))
            add(Mark.Line(-l, -v, l, -v))
        }
        add(Mark.Line(-0.3, 3.0, 0.3, 3.0))
        add(Mark.Line(-0.3, -5.0, 0.3, -5.0))
        add(Mark.Label(5.0, 0.8, "5")); add(Mark.Label(-5.0, 0.8, "5"))
        add(Mark.Label(0.6, 3.0, "3"))
        add(Mark.Label(0.6, -5.0, "5"))
        add(Mark.Label(0.7, -10.0, "10"))
    })

    /** Classic hunting duplex: fine centre, heavy outer posts. */
    private fun duplex() = Reticle("duplex", R.string.reticle_duplex, AngularUnit.MOA, 40.0, family = R.string.reticle_family_duplex, marks = buildList<Mark> {
        add(Mark.Line(-12.0, 0.0, 12.0, 0.0))
        add(Mark.Line(0.0, -12.0, 0.0, 12.0))
        posts(12.0, 40.0)
    })

    /*
     * Red dot and holographic marks, in MOA as their makers give them. They are seen at 1×, so the field of view
     * ([Reticle.extent]) is what a typical window shows around the mark: on EOTech's own picture the 68 MOA ring takes
     * under half the window's width (Krzysiek), so the window reaches about 80 MOA from the centre, holds far below
     * the ring included.
     */

    private const val COLLIMATOR_FIELD = 80.0

    /** A plain dot sits in the same window. */
    private const val DOT_FIELD = COLLIMATOR_FIELD

    /** A plain dot [size] MOA across. */
    private fun redDot(id: String, @StringRes name: Int, size: Double) =
        Reticle(id, name, AngularUnit.MOA, DOT_FIELD, listOf(Mark.Dot(0.0, 0.0, size / 2)), sight = SightType.RED_DOT)

    /** A 2 MOA dot inside a 65 MOA circle, the common red dot multi-reticle. */
    private fun circleDot() = Reticle("rd-circle-dot", R.string.reticle_circle_dot, AngularUnit.MOA, COLLIMATOR_FIELD, sight = SightType.RED_DOT, marks = listOf(
        Mark.Dot(0.0, 0.0, 1.0),
        Mark.Ring(0.0, 0.0, 32.5, 1.0),
    ))

    /** Line thickness of a holographic pattern: ring, ticks and figures are as thick as the 1 MOA dot, as on EOTech's. */
    private const val HOLO_LINE = 1.0

    /** A 1 MOA dot inside a 68 MOA ring with short marks at 3, 6, 9 and 12 o'clock: the classic holographic pattern. */
    private fun holoRingDot() = Reticle("holo-ring-dot", R.string.reticle_holo_ring_dot, AngularUnit.MOA, COLLIMATOR_FIELD, sight = SightType.HOLOGRAPHIC, marks = buildList {
        add(Mark.Dot(0.0, 0.0, 0.5))
        add(Mark.Ring(0.0, 0.0, 34.0, HOLO_LINE))
        for ((x, y) in listOf(1.0 to 0.0, -1.0 to 0.0, 0.0 to 1.0, 0.0 to -1.0)) {
            add(Mark.Line(x * 43.0, y * 43.0, x * 34.0, y * 34.0, Weight.MEDIUM, HOLO_LINE))
        }
    })

    /**
     * The holographic ring with a second 1 MOA dot under the centre (EOTech's 2-reticle): the centre zeroed at 50/200 yd,
     * the lower dot for 500 yd, 10.0 MOA down by this app's solution for .223 62 gr at 2,900 fps (G7 0.151, sight 6.6 cm).
     */
    private fun holoRingTwoDots() = Reticle("holo-ring-2-dots", R.string.reticle_holo_ring_two_dots, AngularUnit.MOA, COLLIMATOR_FIELD, sight = SightType.HOLOGRAPHIC, marks = buildList {
        add(Mark.Dot(0.0, 0.0, 0.5))
        add(Mark.Dot(0.0, -10.0, 0.5))
        add(Mark.Ring(0.0, 0.0, 34.0, HOLO_LINE))
        for ((x, y) in listOf(1.0 to 0.0, -1.0 to 0.0, 0.0 to 1.0, 0.0 to -1.0)) {
            add(Mark.Line(x * 43.0, y * 43.0, x * 34.0, y * 34.0, Weight.MEDIUM, HOLO_LINE))
        }
    })

    /** A lone 1 MOA holographic dot (EOTech's 1-reticle). */
    private fun holoDot() =
        Reticle("holo-dot-1", R.string.reticle_holo_dot, AngularUnit.MOA, DOT_FIELD, listOf(Mark.Dot(0.0, 0.0, 0.5)), sight = SightType.HOLOGRAPHIC)

    /**
     * EOTech's DCR: a 1 MOA dot zeroed at 50 yd, the 68 MOA ring with its top cut away and ticks at 3 and 9 o'clock, and a
     * chevron in place of the ring's bottom whose point is the 7 yd hold: 30.5 MOA down by this app's solution for .223
     * 62 gr at 2,900 fps with the sight 6.6 cm over the bore (EOTech says it covers about 2.5" height over bore).
     */
    private fun holoDangerClose() = Reticle("holo-dcr", R.string.reticle_holo_dcr, AngularUnit.MOA, COLLIMATOR_FIELD, sight = SightType.HOLOGRAPHIC, marks = buildList {
        add(Mark.Dot(0.0, 0.0, 0.5))
        // The ring's sides: from 40° off the top round to 35° off the bottom, in short chords, both sides.
        val r = 34.0
        val steps = 24
        for (side in listOf(1.0, -1.0)) {
            for (i in 0 until steps) {
                val a1 = Math.toRadians(40.0 + (145.0 - 40.0) * i / steps)
                val a2 = Math.toRadians(40.0 + (145.0 - 40.0) * (i + 1) / steps)
                add(Mark.Line(side * r * sin(a1), r * cos(a1), side * r * sin(a2), r * cos(a2), Weight.MEDIUM, HOLO_LINE))
            }
            add(Mark.Line(side * 34.0, 0.0, side * 43.0, 0.0, Weight.MEDIUM, HOLO_LINE))
        }
        // The chevron: its point on the 7 yd hold, its arms down and out towards the ring's ends.
        add(Mark.Line(0.0, -30.5, 4.0, -34.5, Weight.MEDIUM, HOLO_LINE))
        add(Mark.Line(0.0, -30.5, -4.0, -34.5, Weight.MEDIUM, HOLO_LINE))
    })

    /**
     * Vortex's EBR-CQB (Razor AMG UH-1): a 1 MOA dot zeroed at 50 yd in a 65 MOA ring broken at 12, 3, 6 and 9 o'clock,
     * and a CQB triangle below whose point marks impact at 10 yd: 19.0 MOA down by this app's solution for .223 62 gr at
     * 2,900 fps with the sight 6.6 cm over the bore (Vortex gives no figure for it).
     */
    private fun ebrCqb() = Reticle("holo-ebr-cqb", R.string.reticle_ebr_cqb, AngularUnit.MOA, COLLIMATOR_FIELD, sight = SightType.HOLOGRAPHIC, marks = buildList {
        add(Mark.Dot(0.0, 0.0, 0.5))
        val r = 32.5
        val steps = 10
        for (q in 0 until 4) {
            val from = 90.0 * q + 12.0
            val to = 90.0 * (q + 1) - 12.0
            for (i in 0 until steps) {
                val a1 = Math.toRadians(from + (to - from) * i / steps)
                val a2 = Math.toRadians(from + (to - from) * (i + 1) / steps)
                add(Mark.Line(r * sin(a1), r * cos(a1), r * sin(a2), r * cos(a2), Weight.MEDIUM, HOLO_LINE))
            }
        }
        // The triangle, point up on the 10 yd hold.
        add(Mark.Line(0.0, -19.0, 3.0, -24.0, Weight.MEDIUM, HOLO_LINE))
        add(Mark.Line(3.0, -24.0, -3.0, -24.0, Weight.MEDIUM, HOLO_LINE))
        add(Mark.Line(-3.0, -24.0, 0.0, -19.0, Weight.MEDIUM, HOLO_LINE))
    })

    /**
     * The holographic ring with drop dots for 5.56 (EOTech's 4-reticle): the centre dot zeroed at 50/200 yd and 1 MOA dots
     * for 400, 500 and 600 yd. The maker gives only the yards (M855 62 gr at about 2,680 fps from a 14.5" barrel), so the
     * angles are this app's solution for that load (G7 0.151, sight 6.6 cm over the bore, standard atmosphere).
     */
    private fun holoRingFourDots() = Reticle("holo-ring-4-dots", R.string.reticle_holo_ring_four_dots, AngularUnit.MOA, COLLIMATOR_FIELD, sight = SightType.HOLOGRAPHIC, marks = buildList {
        add(Mark.Dot(0.0, 0.0, 0.5))
        for (y in listOf(7.1, 12.1, 18.4)) add(Mark.Dot(0.0, -y, 0.5))
        add(Mark.Ring(0.0, 0.0, 34.0, HOLO_LINE))
        for ((x, y) in listOf(1.0 to 0.0, -1.0 to 0.0, 0.0 to 1.0, 0.0 to -1.0)) {
            add(Mark.Line(x * 43.0, y * 43.0, x * 34.0, y * 34.0, Weight.MEDIUM, HOLO_LINE))
        }
    })
}
