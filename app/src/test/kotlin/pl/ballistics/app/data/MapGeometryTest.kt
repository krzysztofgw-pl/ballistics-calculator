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
        assertTrue("roads@osm" in ids && "places@osm" in ids)
    }

    @Test
    fun offlinePacksJoinTheStyles() {
        val packs = listOf("pl-ma" to java.io.File("/data/maps/pl-ma-map.pmtiles"), "ua-23" to java.io.File("/data/maps/ua-23-map.pmtiles"))
        val photos = listOf("pl-ma" to java.io.File("/data/maps/pl-ma-photo.pmtiles"))
        // Without a network the overlay comes from the packs, the photo pack lies under the online imagery.
        val hybrid = Json.parseToJsonElement(MapStyles.imagery(hybrid = true, online = false, photoPacks = photos, mapPacks = packs)).jsonObject
        val sources = hybrid["sources"]!!.jsonObject
        assertFalse("osm" in sources)
        assertEquals("pmtiles://file:///data/maps/ua-23-map.pmtiles", sources["map-ua-23"]!!.jsonObject["url"]!!.jsonPrimitive.content)
        val ids = hybrid["layers"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content }
        assertEquals(listOf("background", "photo-pl-ma", "sentinel", "ortho"), ids.take(4))
        // Layer by layer across the packs, so names stay above every region's roads.
        assertTrue(ids.indexOf("roads@map-ua-23") < ids.indexOf("places@map-pl-ma"))
        // Online, OpenFreeMap as before.
        val onlineHybrid = Json.parseToJsonElement(MapStyles.imagery(hybrid = true, online = true, mapPacks = packs)).jsonObject
        assertTrue("osm" in onlineHybrid["sources"]!!.jsonObject)
        val map = Json.parseToJsonElement(MapStyles.offlineMap(packs)).jsonObject
        assertTrue(map["layers"]!!.jsonArray.size > 20)
        assertEquals("asset://glyphs/{fontstack}/{range}.pbf", map["glyphs"]!!.jsonPrimitive.content)
    }
}
