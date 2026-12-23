package pl.ballistics.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OpeningTest {
    private val projectile = Projectile(
        BallisticCoefficient(DragFunction.G7, 0.295), 142 * Units.GRAIN, 0.264 * Units.INCH, 1.37 * Units.INCH,
    )
    private val ammo = Ammunition(projectile, 820.0)
    private val rifle = Rifle(0.05, 100.0, twistM = 8 * Units.INCH)
    private val options = SolverOptions(maxRangeM = 600.0, stepM = 1.0, spinDrift = false, aerodynamicJump = false)
    private val points = Solver(options).solve(rifle, ammo, ShotConditions()).points
    private fun at(m: Double) = points.first { it.rangeM == m }

    @Test
    fun closeInTheBulletIsASightHeightBelowTheAimLine() {
        val c = OpeningClearance.of(at(2.0), at(600.0), projectile.diameterM, 0.0)!!
        // The sight height, less the bore's climb over 2 m and the drop of the aim line to the 600 m impact (held over).
        assertTrue(c.bulletUpM in -0.045..-0.03, "bullet ${c.bulletUpM}")
        assertEquals(-c.bulletUpM + projectile.diameterM / 2, c.belowM, 1e-9)
        assertEquals(0.0, c.aboveM, "only the view limits the top edge")
    }

    @Test
    fun theBulletMeetsTheAimLineAtTheTarget() {
        val near = OpeningClearance.of(at(300.0), at(600.0), projectile.diameterM, 0.0)!!
        val far = OpeningClearance.of(at(599.0), at(600.0), projectile.diameterM, 0.0)!!
        // Mid-way it flies above the line to the hold, and comes down onto it at the target.
        assertTrue(near.bulletUpM > 0.3, "bullet ${near.bulletUpM}")
        assertTrue(far.bulletUpM < near.bulletUpM && far.bulletUpM > 0)
    }

    @Test
    fun zoneShrinksTheOpeningByTheGaps() {
        val c = OpeningClearance.of(at(5.0), at(600.0), projectile.diameterM, 0.01, widthM = 0.3, heightM = 0.2)!!
        val z = assertNotNull(c.zone)
        assertEquals(-0.1 + c.belowM, z.bottomM, 1e-9)
        assertEquals(0.1 - c.aboveM, z.topM, 1e-9)
        assertEquals(0.3 - c.leftM - c.rightM, z.widthM, 1e-9)
        assertTrue(z.verticalRad > 0 && z.horizontalRad > z.verticalRad)
    }

    @Test
    fun tooSmallOrBeyondTheTarget() {
        assertNull(OpeningClearance.of(at(5.0), at(600.0), projectile.diameterM, 0.0, widthM = 0.3, heightM = 0.02)!!.zone)
        assertNull(OpeningClearance.of(at(600.0), at(300.0), projectile.diameterM, 0.0))
    }

    @Test
    fun recommendedMarginKeepsTheAxisThreeCalibresFromTheEdge() {
        val d = projectile.diameterM
        assertEquals(3 * d, d / 2 + OpeningClearance.recommendedMarginM(d), 1e-12)
    }
}
