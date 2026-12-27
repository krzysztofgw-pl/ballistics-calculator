package pl.ballistics.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.ballistics.app.data.CLICKS
import pl.ballistics.app.data.SightType
import pl.ballistics.app.data.WeaponProfile

class IssfTargetTest {
    @Test fun ringsMatchTheIssfRules() {
        assertEquals(154.4, IssfTarget.RIFLE_50M.ringMm(1), 1e-9)
        assertEquals(10.4, IssfTarget.RIFLE_50M.ringMm(10), 1e-9)
        assertEquals(1000.0, IssfTarget.RIFLE_300M.ringMm(1), 1e-9)
        assertEquals(600.0, IssfTarget.RIFLE_300M.ringMm(5), 1e-9)
        assertEquals(45.5, IssfTarget.AIR_10M.ringMm(1), 1e-9)
        assertEquals(30.5, IssfTarget.AIR_10M.ringMm(4), 1e-9)
    }

    @Test fun aHoleTouchingTheLineScoresTheHigherRing() {
        // 50 m, .22 LR: the 10 ring is 5.2 mm in radius, the hole 2.8 mm, so a shot up to 8.0 mm off is a 10.
        assertEquals(10, IssfTarget.RIFLE_50M.score(7.9, 5.6))
        assertEquals(9, IssfTarget.RIFLE_50M.score(8.1, 5.6))
        assertEquals(0, IssfTarget.RIFLE_50M.score(80.1, 5.6))
        assertTrue(IssfTarget.RIFLE_50M.innerTen(5.3, 5.6))
        assertFalse(IssfTarget.RIFLE_50M.innerTen(5.5, 5.6))
        // 10 m air rifle: a 4.5 mm pellet scores 10 up to 2.5 mm off.
        assertEquals(10, IssfTarget.AIR_10M.score(2.5, 4.5))
        assertEquals(9, IssfTarget.AIR_10M.score(2.6, 4.5))
    }

    @Test fun decimalScoreCountsTenthsDownFromTenNine() {
        // 50 m, .22 LR: the centre is 10.9, each tenth is 0.8 mm wide, a hole touching the ten line is 10.0.
        assertEquals(10.9, IssfTarget.RIFLE_50M.decimalScore(0.0, 5.6), 1e-9)
        assertEquals(10.9, IssfTarget.RIFLE_50M.decimalScore(0.8, 5.6), 1e-9)
        assertEquals(10.8, IssfTarget.RIFLE_50M.decimalScore(0.9, 5.6), 1e-9)
        assertEquals(10.0, IssfTarget.RIFLE_50M.decimalScore(8.0, 5.6), 1e-9)
        assertEquals(9.9, IssfTarget.RIFLE_50M.decimalScore(8.1, 5.6), 1e-9)
        assertEquals(7.0, IssfTarget.RIFLE_50M.decimalScore(32.0, 5.6), 1e-9)
        assertEquals(0.0, IssfTarget.RIFLE_50M.decimalScore(80.1, 5.6), 1e-9)
        // 10 m air rifle: 10.9 within 0.25 mm of the centre.
        assertEquals(10.9, IssfTarget.AIR_10M.decimalScore(0.25, 4.5), 1e-9)
        assertEquals(10.8, IssfTarget.AIR_10M.decimalScore(0.3, 4.5), 1e-9)
        // The whole number always matches the ring score.
        for (off in 0..900) for (t in IssfTarget.entries) {
            val d = t.decimalScore(off * t.stepMm / 80, 5.6)
            assertEquals(t.score(off * t.stepMm / 80, 5.6), d.toInt())
        }
    }

    @Test fun nearestTargetByDistance() {
        assertEquals(IssfTarget.AIR_10M, IssfTarget.nearest(10.0))
        assertEquals(IssfTarget.RIFLE_50M, IssfTarget.nearest(50.0))
        assertEquals(IssfTarget.RIFLE_50M, IssfTarget.nearest(100.0))
        assertEquals(IssfTarget.RIFLE_300M, IssfTarget.nearest(300.0))
    }

    @Test fun clicksPerRingForAOneMillimetreClick() {
        val click = 0.001 / 50
        assertEquals(8.0, clicksPerRing(IssfTarget.RIFLE_50M, click), 1e-9)
        assertEquals(50.0 / 6, clicksPerRing(IssfTarget.RIFLE_300M, click), 1e-9)
        assertEquals(12.5, clicksPerRing(IssfTarget.AIR_10M, click), 1e-9)
    }

    @Test fun aDiopterCountsInClicks() {
        val w = WeaponProfile(sightType = SightType.DIOPTER, clickValue = "1", clickAtM = "50")
        assertEquals(CLICKS, w.turretScale.label)
        // 10 mm at 50 m is 0.2 mrad: ten 1 mm clicks.
        assertEquals(10, w.elevationTurret.clicks(0.0002))
        // The same click read for 100 m moves half as much, so twice the clicks.
        assertEquals(20, w.copy(clickAtM = "100").elevationTurret.clicks(0.0002))
    }
}
