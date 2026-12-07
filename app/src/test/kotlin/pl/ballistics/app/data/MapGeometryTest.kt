package pl.ballistics.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapGeometryTest {
    private val shooter = GeoPoint(50.0, 19.0)

    @Test
    fun oneKilometreNorth() {
        // 1 km north is 1000 / 111_195 degrees of latitude on the mean sphere.
        val target = GeoPoint(50.0 + 1000.0 / 111_194.9, 19.0)
        assertEquals(1000.0, MapGeometry.distanceM(shooter, target), 0.5)
        assertEquals(0.0, MapGeometry.bearingDeg(shooter, target), 0.01)
    }

    @Test
    fun eastAndSouthWest() {
        val east = GeoPoint(50.0, 19.01)
        assertEquals(90.0, MapGeometry.bearingDeg(shooter, east), 0.01)
        assertEquals(714.7, MapGeometry.distanceM(shooter, east), 1.0)
        val southWest = GeoPoint(49.995, 18.993)
        assertEquals(222.0, MapGeometry.bearingDeg(shooter, southWest), 1.0)
    }

    @Test
    fun slopeGivesAngleAndLineOfSight() {
        assertEquals(5.71, MapGeometry.shotAngleDeg(500.0, 50.0), 0.01)
        assertEquals(-5.71, MapGeometry.shotAngleDeg(500.0, -50.0), 0.01)
        assertEquals(502.49, MapGeometry.slantM(500.0, 50.0), 0.01)
    }

    @Test
    fun stylesAreValidJson() {
        val photo = Json.parseToJsonElement(MapStyles.imagery(hybrid = false)).jsonObject
        val hybrid = Json.parseToJsonElement(MapStyles.imagery(hybrid = true)).jsonObject
        assertEquals(8, photo["version"]!!.jsonPrimitive.content.toInt())
        assertFalse("osm" in photo["sources"]!!.jsonObject)
        assertTrue("osm" in hybrid["sources"]!!.jsonObject)
        assertTrue("glyphs" in hybrid)
        val ids = hybrid["layers"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content }
        // Imagery first, the OSM overlay on top.
        assertEquals(listOf("background", "sentinel", "ortho"), ids.take(3))
        assertTrue("roads" in ids && "places" in ids)
    }
}
