package pl.ballistics.app.data

import pl.ballistics.app.data.ConditionsRefresh.Item
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConditionsRefreshTest {
    private val wind = WindSummary(
        speedMps = 4.0, fromDeg = 270.0, minSpeedMps = 3.0, maxSpeedMps = 5.0, gustMps = 7.0, steadiness = 0.9,
        temperatureC = -0.8, humidityPct = 73.0, pressureMslHpa = 1030.2,
    )
    private val start = Conditions(azimuthDeg = "180", pressureHpa = "990.0", pressureIsQnh = false, altitudeM = "0")

    private fun reading(pressure: Double? = null) =
        ConditionsRefresh.Reading(wind, latitude = 51.11, altitudeM = 118.4, stationPressureHpa = pressure, expected = Item.entries.toSet())

    @Test
    fun forecastWindIsRelativeToTheLineOfFire() {
        val ui = UiSettings(forecastHeight = WindHeight.FORECAST)
        val (c, filled) = ConditionsRefresh.apply(start, reading(), ui)
        // From the west, firing south: from the right, at 3 o'clock.
        assertEquals("90", c.windFromDeg)
        assertEquals("4.0", c.windSpeed)
        assertEquals("7.0", c.windMaxMps)
        assertEquals("118", c.altitudeM)
        assertEquals("51.11", c.latitudeDeg)
        assertEquals(setOf(Item.WIND, Item.ALTITUDE, Item.LATITUDE), filled)
    }

    @Test
    fun sensorPressureWinsOverForecastQnh() {
        val ui = UiSettings(forecastFillAtmosphere = true, pressureSource = PressureSource.GARMIN)
        val (c, filled) = ConditionsRefresh.apply(start, reading(pressure = 1015.04), ui)
        assertEquals("1015.0", c.pressureHpa)
        assertFalse(c.pressureIsQnh)
        assertEquals("-0.8", c.temperatureC)
        assertTrue(Item.PRESSURE in filled)
    }

    @Test
    fun sensorThatDidNotAnswerKeepsThePressure() {
        val ui = UiSettings(forecastFillAtmosphere = true, pressureSource = PressureSource.GARMIN)
        val (c, filled) = ConditionsRefresh.apply(start, reading(pressure = null), ui)
        assertEquals("990.0", c.pressureHpa)
        assertFalse(Item.PRESSURE in filled)
    }

    @Test
    fun withoutASensorTheForecastGivesQnh() {
        val ui = UiSettings(forecastFillAtmosphere = true)
        val (c, _) = ConditionsRefresh.apply(start, reading(), ui)
        assertEquals("1030.2", c.pressureHpa)
        assertTrue(c.pressureIsQnh)
    }

    @Test
    fun undoPutsBackOnlyWhatWasFilled() {
        val ui = UiSettings(forecastFillAtmosphere = true)
        val (after, filled) = ConditionsRefresh.apply(start, reading(), ui)
        val edited = after.copy(targetRangeM = "600", cantDeg = "2")
        val undone = ConditionsRefresh.restore(edited, start, filled)
        assertEquals(start.copy(targetRangeM = "600", cantDeg = "2"), undone)
    }
}
