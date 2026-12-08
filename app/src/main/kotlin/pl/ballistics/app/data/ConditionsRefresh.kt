package pl.ballistics.app.data

import android.content.Context
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import pl.ballistics.app.toNumber
import pl.ballistics.app.ui.DeviceSensors
import java.util.Locale
import kotlin.math.roundToInt

/**
 * One tap fills the conditions from every source set in Settings at once: the forecast (wind for the
 * coming two hours, and the atmosphere if asked for), the altitude (terrain map or GPS), the latitude
 * and the station pressure (Garmin watch or phone). A pressure source always wins over the forecast's QNH.
 */
object ConditionsRefresh {
    /** What a refresh can fill; Undo puts back only these. */
    enum class Item { WIND, TEMPERATURE, HUMIDITY, PRESSURE, ALTITUDE, LATITUDE }

    /** Forecast hours used for the wind: the one under way and the next. */
    private const val WINDOW_HOURS = 2

    /** How long GPS may take for the altitude; the forecast and the watch take about as long. */
    private const val GPS_TIMEOUT_MS = 30_000L

    /** What the sources gave; null where one gave nothing. [expected] are the items that were asked for. */
    data class Reading(
        val wind: WindSummary?,
        val latitude: Double?,
        val altitudeM: Double?,
        val stationPressureHpa: Double?,
        val expected: Set<Item>,
    )

    /** What a finished refresh did: when, what it filled, what it could not, and the conditions before it. */
    data class Outcome(val timeMs: Long, val filled: Set<Item>, val failed: Set<Item>, val before: Conditions)

    /** Reads every source in parallel; [onWatchPrompt] is called when the watch asks to open its app. */
    suspend fun read(context: Context, ui: UiSettings, onWatchPrompt: () -> Unit): Reading = coroutineScope {
        val location = DeviceSensors.location(context)
        val online = !Stealth.blocksNetwork
        val forecast = async {
            if (location == null || !online) null
            else runCatching { WindForecast.fetch(location.latitude, location.longitude) }.getOrNull()
        }
        val altitude = async {
            when {
                ui.altitudeSource == AltitudeSource.TERRAIN && location != null && TerrainHeight.available(location.latitude, location.longitude) -> location.let {
                    runCatching { TerrainHeight.lookup(it.latitude, it.longitude).heightM }.getOrNull()
                        ?: forecast.await()?.elevationM
                }
                // GPS by choice, or because stealth mode blocks the terrain map.
                Stealth.blocksLocation -> null
                else -> DeviceSensors.gpsAltitude(context, timeoutMs = GPS_TIMEOUT_MS)?.metres
            }
        }
        val pressure = async {
            when (ui.pressureSource) {
                PressureSource.GARMIN -> (GarminPressure.read(context, onPrompt = onWatchPrompt) as? GarminPressure.Result.Pressure)?.hPa
                PressureSource.PHONE -> DeviceSensors.barometerHpa(context)
                PressureSource.NONE -> null
            }
        }
        val wind = forecast.await()?.let { f ->
            val now = System.currentTimeMillis() / 1000
            WindForecast.summarize(f.hours.filter { it.timeSec >= now - now.mod(3600L) }.take(WINDOW_HOURS))
        }
        val expected = buildSet {
            add(Item.WIND)
            add(Item.ALTITUDE)
            if (ui.locationSetsLatitude) add(Item.LATITUDE)
            if (ui.pressureSource != PressureSource.NONE || ui.forecastFillAtmosphere) add(Item.PRESSURE)
            if (ui.forecastFillAtmosphere) {
                add(Item.TEMPERATURE)
                add(Item.HUMIDITY)
            }
        }
        Reading(wind, location?.latitude, altitude.await(), pressure.await(), expected)
    }

    /** The conditions with [r] filled in, and the items it filled. */
    fun apply(c: Conditions, r: Reading, ui: UiSettings): Pair<Conditions, Set<Item>> {
        var next = c
        val filled = mutableSetOf<Item>()
        r.wind?.let { s ->
            val sensor = ui.pressureSource != PressureSource.NONE
            next = withForecast(next, s, ui.forecastHeight.factor, ui.forecastFillAtmosphere, qnh = !sensor)
            filled += Item.WIND
            if (ui.forecastFillAtmosphere) {
                if (s.temperatureC != null) filled += Item.TEMPERATURE
                if (s.humidityPct != null) filled += Item.HUMIDITY
                if (!sensor && s.pressureMslHpa != null) filled += Item.PRESSURE
            }
        }
        r.altitudeM?.let {
            next = next.copy(altitudeM = it.roundToInt().toString())
            filled += Item.ALTITUDE
        }
        if (ui.locationSetsLatitude) r.latitude?.let {
            next = next.copy(latitudeDeg = String.format(Locale.US, "%.2f", it))
            filled += Item.LATITUDE
        }
        r.stationPressureHpa?.let {
            next = next.copy(pressureHpa = one(it), pressureIsQnh = false)
            filled += Item.PRESSURE
        }
        return next to filled
    }

    /**
     * The forecast's wind (brought down to the line of fire by [factor]) as relative directions, and with
     * [atmosphere] its temperature, humidity and, if [qnh], its sea-level pressure.
     */
    fun withForecast(c: Conditions, s: WindSummary, factor: Double, atmosphere: Boolean, qnh: Boolean): Conditions {
        val az = c.azimuthDeg.toNumber() ?: 0.0
        fun rel(deg: Double) = (deg - az).mod(360.0).roundToInt().mod(360).toString()
        var next = c.copy(
            windSpeed = one(s.speedMps * factor),
            windMinMps = one(s.minSpeedMps * factor),
            // Gusts count for the bracket: the strongest wind is the higher of the hourly speeds and gusts.
            windMaxMps = one(maxOf(s.maxSpeedMps, s.gustMps ?: 0.0) * factor),
            windFromDeg = rel(s.fromDeg),
            windFromMinDeg = rel(s.fromDeg + s.fromSpreadDeg.start),
            windFromMaxDeg = rel(s.fromDeg + s.fromSpreadDeg.endInclusive),
        )
        if (atmosphere) {
            s.temperatureC?.let { next = next.copy(temperatureC = one(it)) }
            s.humidityPct?.let { next = next.copy(humidityPct = it.roundToInt().toString()) }
            if (qnh) s.pressureMslHpa?.let { next = next.copy(pressureHpa = one(it), pressureIsQnh = true) }
        }
        return next
    }

    /** [now] with the [items] a refresh filled put back as they were in [before]; other edits stay. */
    fun restore(now: Conditions, before: Conditions, items: Set<Item>): Conditions = items.fold(now) { c, item ->
        when (item) {
            Item.WIND -> c.copy(
                windSpeed = before.windSpeed, windFromDeg = before.windFromDeg,
                windMinMps = before.windMinMps, windMaxMps = before.windMaxMps,
                windFromMinDeg = before.windFromMinDeg, windFromMaxDeg = before.windFromMaxDeg,
            )
            Item.TEMPERATURE -> c.copy(temperatureC = before.temperatureC)
            Item.HUMIDITY -> c.copy(humidityPct = before.humidityPct)
            Item.PRESSURE -> c.copy(pressureHpa = before.pressureHpa, pressureIsQnh = before.pressureIsQnh)
            Item.ALTITUDE -> c.copy(altitudeM = before.altitudeM)
            Item.LATITUDE -> c.copy(latitudeDeg = before.latitudeDeg)
        }
    }

    private fun one(v: Double) = String.format(Locale.US, "%.1f", v)
}
