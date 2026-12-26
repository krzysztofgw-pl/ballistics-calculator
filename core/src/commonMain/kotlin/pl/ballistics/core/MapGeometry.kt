package pl.ballistics.core

import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** A point on the map, in WGS84 degrees. */
data class GeoPoint(val latitude: Double, val longitude: Double)

/**
 * The line from the shooter to a target picked on the map. On a sphere of the WGS84 mean radius:
 * over the few kilometres of a shot the error against the ellipsoid is a few centimetres per
 * kilometre and well under a tenth of a degree in bearing.
 */
object MapGeometry {
    private const val EARTH_RADIUS_M = 6_371_008.8

    /** Ground distance in metres (haversine). */
    fun distanceM(from: GeoPoint, to: GeoPoint): Double {
        val p1 = (from.latitude * kotlin.math.PI / 180)
        val p2 = (to.latitude * kotlin.math.PI / 180)
        val dp = p2 - p1
        val dl = ((to.longitude - from.longitude) * kotlin.math.PI / 180)
        val h = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * EARTH_RADIUS_M * atan2(sqrt(h), sqrt(1 - h))
    }

    /** Initial bearing from [from] to [to], degrees clockwise from true north, 0–360. */
    fun bearingDeg(from: GeoPoint, to: GeoPoint): Double {
        val p1 = (from.latitude * kotlin.math.PI / 180)
        val p2 = (to.latitude * kotlin.math.PI / 180)
        val dl = ((to.longitude - from.longitude) * kotlin.math.PI / 180)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (atan2(y, x) * 180 / kotlin.math.PI).mod(360.0)
    }

    /** Shot angle in degrees, up positive, from the ground [distanceM] and the height difference [riseM]. */
    fun shotAngleDeg(distanceM: Double, riseM: Double): Double = (atan(riseM / distanceM) * 180 / kotlin.math.PI)

    /** The line-of-sight distance a rangefinder would show: along the slope, not over the ground. */
    fun slantM(distanceM: Double, riseM: Double): Double = hypot(distanceM, riseM)
}
