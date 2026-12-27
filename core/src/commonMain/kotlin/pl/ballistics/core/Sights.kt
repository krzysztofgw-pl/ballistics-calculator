package pl.ballistics.core

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln

/*
 * Sights: shared by the Android app and the web version, which draw them each in their own way.
 * Labels live in each app's strings.
 */

enum class FocalPlane {
    FFP,
    SFP,
}

/** A reticle's unit, and how a turret unit is stored (each app's turret units map onto it). */
enum class AngularUnit(val label: String, val radians: Double) {
    MRAD("MRAD", Units.MRAD),
    MOA("MOA", Units.MOA),
}

/**
 * What the rifle is aimed with. A scope has a magnified reticle; a red dot and a holographic sight show their mark
 * at 1×; a diopter (an aperture rear sight with a ring front sight, as on ISSF rifles) has no reticle at all, and
 * its clicks are counted on a target face instead.
 */
enum class SightType {
    SCOPE,
    RED_DOT,
    HOLOGRAPHIC,
    DIOPTER,
    ;

    /** A red dot or holographic sight: an illuminated mark seen at 1×. */
    val collimator: Boolean get() = this == RED_DOT || this == HOLOGRAPHIC
}

/**
 * The ISSF rifle targets (ISSF General Technical Rules 6.3.4: 300 m, 50 m and 10 m rifle targets), in mm.
 * The rings are [stepMm] apart in radius, from the 10 ring of [tenMm] across out to the 1 ring.
 *
 * @param blackMm the aiming black's diameter.
 * @param innerTenMm the inner ten (X) used to break ties; null on the air rifle target, whose 10 is a dot.
 * @param blackFromRing the outermost ring printed on the black.
 * @param cardMm the side of the white target card (or the 300 m target frame).
 */
enum class IssfTarget(
    val distanceM: Double,
    val tenMm: Double,
    val stepMm: Double,
    val blackMm: Double,
    val innerTenMm: Double?,
    val blackFromRing: Int,
    val cardMm: Double,
) {
    AIR_10M(10.0, 0.5, 2.5, 30.5, null, 4, 80.0),
    RIFLE_50M(50.0, 10.4, 8.0, 112.4, 5.0, 4, 250.0),
    RIFLE_300M(300.0, 100.0, 50.0, 600.0, 50.0, 5, 1300.0),
    ;

    /** The outer diameter of ring [n] (1…10). */
    fun ringMm(n: Int): Double = tenMm + 2 * stepMm * (10 - n)

    /**
     * The ring a shot [offMm] from the centre scores with a bullet [bulletMm] across: a hole touching a ring's
     * outer line scores that ring (gauged by the hole's edge); 0 off the scoring rings.
     */
    fun score(offMm: Double, bulletMm: Double): Int =
        (10 downTo 1).firstOrNull { offMm - bulletMm / 2 <= ringMm(it) / 2 + 1e-9 } ?: 0

    /**
     * The ISSF decimal score (electronic targets): each ring's width split into ten equal bands, counted down from
     * 10.9 at the centre; the whole number is [score], gauged by the hole's edge the same way. 0.0 off the rings.
     */
    fun decimalScore(offMm: Double, bulletMm: Double): Double {
        if (score(offMm, bulletMm) == 0) return 0.0
        val v = 10 - (offMm - bulletMm / 2 - tenMm / 2) / stepMm
        return minOf(floor(v * 10 + 1e-6) / 10, 10.9)
    }

    /** An inner ten (X): the whole hole's edge touches the inner ten ring. */
    fun innerTen(offMm: Double, bulletMm: Double): Boolean =
        innerTenMm != null && offMm - bulletMm / 2 <= innerTenMm / 2 + 1e-9

    /** Clicks it takes to move the impact one ring at this target's own distance, for a click of [clickRad]. */
    fun clicksPerRing(clickRad: Double): Double = stepMm / (clickRad * distanceM * 1000)

    companion object {
        /** The target shot at about [distanceM]: 10, 50 or 300 m, whichever is nearest in ratio. */
        fun nearest(distanceM: Double): IssfTarget =
            entries.minBy { abs(ln(maxOf(distanceM, 1.0) / it.distanceM)) }
    }
}

/** Where the shot lands on the face, in mm from the centre: right and up positive. */
class FaceShot(val rightMm: Double, val upMm: Double) {
    val offMm: Double get() = hypot(rightMm, upMm)
}

/**
 * A diopter as the eye sees it, in mm. Seen from the eye everything is an angle: half a size over its distance.
 * The rear aperture is out of focus right in front of the eye, so it shows as a bright field with a soft edge.
 */
data class DiopterGeometry(
    val eyeToPeepMm: Double,
    val peepToRingMm: Double,
    val peepMm: Double,
    val ringInnerMm: Double,
    val ringOuterMm: Double,
    val tunnelThreadMm: Double,
) {
    private val toRing get() = eyeToPeepMm + peepToRingMm

    /**
     * Light through a small hole near the eye: every direction whose ray bundle through the hole still meets the
     * pupil is seen. Fully lit out to |pupil − hole| / 2 off axis, dark from (pupil + hole) / 2 (over the eye distance).
     */
    val fieldFullRad get() = abs(PUPIL_MM - peepMm) / 2 / eyeToPeepMm
    val fieldEdgeRad get() = (PUPIL_MM + peepMm) / 2 / eyeToPeepMm

    /** The tunnel's clear bore (about 1 mm under the insert thread) and its outer wall (about 4 mm over). */
    val tunnelBoreRad get() = (tunnelThreadMm - 1) / 2 / toRing
    val tunnelWallRad get() = (tunnelThreadMm + 4) / 2 / toRing
    val ringInnerRad get() = ringInnerMm / 2 / toRing
    val ringOuterRad get() = ringOuterMm / 2 / toRing

    companion object {
        /** A daylight pupil. */
        const val PUPIL_MM = 3.0
    }
}


/**
 * Front sight ring sizes rings are sold in (Krzysiek's data), for the sliders that try rings beside the sight picture.
 * AHG's single rings run 2.8 to 8.0 mm in 0.1 mm steps; MEC's High End Circle goes to 10.0 mm in M22 tunnels. The widest
 * outer edge per tunnel is the biggest High End Circle: M18 a 7.5 mm hole at 1.4 mm (Centra), M22 10.0 mm at 1.4 mm (MEC).
 * Unlocked, a plain ring is 1.0 mm (ready-made) to 3.1 mm thick (AHG Duo-Iris: (9.0 - 2.8) / 2) on each side.
 */
object RingInserts {
    val HOLES_M18 = 2.8..8.0
    val HOLES_M22 = 2.8..10.0
    const val OUTER_MAX_M18 = 10.3
    const val OUTER_MAX_M22 = 12.8
    val WIDTH = 1.0..3.1

    fun holes(tunnelThreadMm: Double) = if (tunnelThreadMm >= 22) HOLES_M22 else HOLES_M18
    fun outerMax(tunnelThreadMm: Double) = if (tunnelThreadMm >= 22) OUTER_MAX_M22 else OUTER_MAX_M18
}
