package pl.ballistics.core

import kotlin.math.atan
import kotlin.math.max

/**
 * Shooting through an opening (a window, a loophole, a gap in cover) on the way to the target.
 *
 * The scope looks through the opening, but the bore sits a sight height lower and the bullet only climbs to the line
 * of sight at the near zero. So close in front of the muzzle the bullet passes well below where the reticle points:
 * the target can be in plain view while the bullet hits the bottom of the frame.
 *
 * Everything is measured from the aim line: the line from the scope to the point of impact on the target, i.e. where
 * the reticle's hold point (or the crosshair, with the correction dialed) is on the target. Offsets are positive up
 * and right.
 */
data class OpeningClearance(
    val distanceM: Double,
    /** The bullet's centre in the opening, from the aim line. */
    val bulletUpM: Double,
    val bulletRightM: Double,
    /** Half the bullet plus the margin and half the group at the opening: what must stay clear around its centre. */
    val clearRadiusM: Double,
    /** The least gap between the aim line and each edge of the frame for the bullet to pass; 0 where only the view sets a limit. */
    val belowM: Double,
    val aboveM: Double,
    val leftM: Double,
    val rightM: Double,
    /**
     * Where the aim line may cross the opening, from its centre (the opening's own size taken into account); null when
     * no size is given or the bullet cannot pass at all.
     */
    val zone: Zone?,
) {
    /** The same gaps as angles seen from the rifle: how far each edge must look from the hold point. */
    val belowRad: Double get() = atan(belowM / distanceM)
    val aboveRad: Double get() = atan(aboveM / distanceM)
    val leftRad: Double get() = atan(leftM / distanceM)
    val rightRad: Double get() = atan(rightM / distanceM)

    /** Rectangle of aim-line crossings that clear the frame, in metres from the opening's centre (up and right +). */
    data class Zone(val leftM: Double, val rightM: Double, val bottomM: Double, val topM: Double, val distanceM: Double) {
        val widthM: Double get() = rightM - leftM
        val heightM: Double get() = topM - bottomM
        /** How far the rifle can swing and still clear the frame: the zone seen from the rifle. */
        val horizontalRad: Double get() = atan(rightM / distanceM) - atan(leftM / distanceM)
        val verticalRad: Double get() = atan(topM / distanceM) - atan(bottomM / distanceM)
    }

    companion object {
        /**
         * Room to leave between the bullet and the frame so the air the bullet pushes ahead of it, squeezed against the
         * edge, does not lift or turn it: its axis at least 3 calibres from the edge, i.e. 2.5 calibres from its side.
         * CFD of rifle bullets at Mach 2 beside a wall (Sahoo et al., FME Transactions 51/1, 2023) finds the force from
         * the wall largest at 1 calibre and small from 2.5–3 calibres.
         */
        fun recommendedMarginM(bulletDiameterM: Double): Double = 2.5 * bulletDiameterM

        /**
         * @param atOpening the trajectory point [distanceM] from the muzzle (where the opening is).
         * @param atTarget the trajectory point at the target, which the shooter corrects for (dialed or held).
         * @param widthM opening width; null or not positive when unknown, then only the gaps are given.
         * @param groupRad extreme spread of the rifle's group, as an angle; half of it widens the clearance.
         */
        fun of(
            atOpening: TrajectoryPoint,
            atTarget: TrajectoryPoint,
            bulletDiameterM: Double,
            marginM: Double,
            widthM: Double? = null,
            heightM: Double? = null,
            groupRad: Double = 0.0,
        ): OpeningClearance? {
            val d = atOpening.rangeM
            val r = atTarget.rangeM
            if (d <= 0 || r <= 0 || d >= r) return null
            // The aim line runs from the scope (on the line of sight at the muzzle) through the impact on the target.
            val up = atOpening.dropM - atTarget.dropM * d / r
            val right = atOpening.windageM - atTarget.windageM * d / r
            val clear = bulletDiameterM / 2 + max(0.0, marginM) + groupRad * d / 2
            // The scope must see the target too, so the aim line itself has to pass inside the frame.
            val below = max(0.0, -up + clear)
            val above = max(0.0, up + clear)
            val left = max(0.0, -right + clear)
            val rightGap = max(0.0, right + clear)
            val zone = if (widthM != null && heightM != null && widthM > 0 && heightM > 0) {
                val z = Zone(-widthM / 2 + left, widthM / 2 - rightGap, -heightM / 2 + below, heightM / 2 - above, d)
                z.takeIf { it.widthM > 0 && it.heightM > 0 }
            } else null
            return OpeningClearance(d, up, right, clear, below, above, left, rightGap, zone)
        }
    }
}
