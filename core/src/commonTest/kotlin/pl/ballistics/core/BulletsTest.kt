package pl.ballistics.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BulletsTest {
    private val bundle = """
        {"format":1,"version":7,"bullets":[
          {"maker":"Hornady","id":"h-264-147","name":"ELD Match","diameter_in":0.264,"weight_gr":147,"bc":{"g1":0.697,"g7":0.351},"length_in":1.4},
          {"maker":"Old","id":"o-308-1","name":"Gone","diameter_in":0.308,"weight_gr":150,"bc":{"g1":0.4},"discontinued":true},
          {"maker":"NoBc","id":"n-1","name":"X","diameter_in":0.308,"weight_gr":150}
        ]}
    """.trimIndent()

    @Test fun parsesFormatOneAndDropsBulletsWithoutBc() {
        val b = BulletBundle.parse(bundle)!!
        assertEquals(7, b.version)
        assertEquals(2, b.bullets.size)
        assertEquals(listOf("h-264-147"), b.current.map { it.id })
        assertEquals("Hornady ELD Match .264 147 gr", b.current.single().label)
    }

    @Test fun rejectsOtherFormats() {
        assertNull(BulletBundle.parse(bundle.replace("\"format\":1", "\"format\":2")))
        assertNull(BulletBundle.parse("not json"))
    }

    @Test fun fixedDecimalsAreTheSameEverywhere() {
        assertEquals("0.243", fixed(0.2431, 3))
        assertEquals("7.82", fixed(7.8232, 2))
        assertEquals("800", fixed(799.6, 0))
        assertEquals("0.0", fixed(-0.01, 1))
        assertEquals("-1.50", fixed(-1.5, 2))
    }

    @Test fun cartridgesByAliasAndCaliberNames() {
        assertEquals(".308 Win", Cartridges.find("7.62x51")?.name)
        assertEquals("6.5 mm", Cartridges.caliberName(0.264))
        assertEquals(0.308, Cartridges.bulletDiameterIn(".308"))
    }
}
