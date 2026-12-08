package pl.ballistics.app.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class PmTilesTest {
    @Test
    fun tileIdsMatchTheReferenceImplementation() {
        // Values from the Python pmtiles package (zxy_to_tileid).
        assertEquals(0L, PmTiles.tileId(0, 0, 0))
        assertEquals(4L, PmTiles.tileId(1, 1, 0))
        assertEquals(76L, PmTiles.tileId(3, 5, 2))
        assertEquals(19873354L, PmTiles.tileId(12, 2275, 1388))
        assertEquals(317973676L, PmTiles.tileId(14, 9102, 5553))
    }

    @Test
    fun readsTilesWrittenByThePackBuilder() {
        // tools/maps/packs.py: three named tiles plus 300 tiles at z14, 256 distinct.
        val file = File(javaClass.classLoader!!.getResource("sample.pmtiles").toURI())
        PmTiles(file).use { p ->
            assertEquals(14, p.maxZoom)
            assertArrayEquals("krakow".toByteArray(), p.tile(12, 2275, 1388))
            assertArrayEquals("east".toByteArray(), p.tile(12, 2276, 1388))
            assertArrayEquals("z10".toByteArray(), p.tile(10, 568, 347))
            for (i in listOf(0, 1, 255, 256, 299)) {
                assertArrayEquals(ByteArray(3) { (i % 256).toByte() }, p.tile(14, 9000 + i, 5500))
            }
            assertNull(p.tile(12, 2277, 1388))
            assertNull(p.tile(14, 9300, 5500))
        }
    }

    @Test
    fun terrariumDecodes() {
        assertEquals(0.0, Terrarium.height(128, 0, 0), 1e-9)
        assertEquals(2499.0, Terrarium.height(137, 195, 0), 1e-9)
        assertEquals(-10.5, Terrarium.height(127, 245, 128), 1e-9)
    }
}
