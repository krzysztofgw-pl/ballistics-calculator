package pl.ballistics.app.ui

import java.util.Locale
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.assertEquals

class LengthTextTest {
    private val saved = Locale.getDefault()

    @Before fun english() { Locale.setDefault(Locale.US) }
    @After fun restore() { Locale.setDefault(saved) }

    @Test fun millimetresUnderOneCentimetre() {
        assertEquals("1.2 mm", lengthText(0.0012))
        assertEquals("0.0 mm", lengthText(0.0))
        assertEquals("9.9 mm", lengthText(0.0099))
    }

    @Test fun centimetresWithADecimalUnderTen() {
        assertEquals("1.0 cm", lengthText(0.00996))
        assertEquals("4.3 cm", lengthText(0.043))
        assertEquals("9.9 cm", lengthText(0.0994))
    }

    @Test fun wholeCentimetresFromTen() {
        assertEquals("10 cm", lengthText(0.0996))
        assertEquals("37 cm", lengthText(0.372))
    }

    @Test fun signKept() { assertEquals("-4.3 cm", lengthText(-0.043)) }

    @Test fun polishComma() {
        Locale.setDefault(Locale.forLanguageTag("pl-PL"))
        assertEquals("1,2 mm", lengthText(0.0012))
    }
}
