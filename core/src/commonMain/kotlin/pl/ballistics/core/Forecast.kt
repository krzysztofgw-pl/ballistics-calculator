package pl.ballistics.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** One forecast hour; wind at 10 m above ground, direction the wind blows from (true). */
data class ForecastHour(
    val timeSec: Long,
    val speedMps: Double,
    val fromDeg: Double,
    val gustMps: Double?,
    val temperatureC: Double?,
    val humidityPct: Double?,
    val pressureMslHpa: Double?,
)

data class WindSummary(
    /** Mean of the hourly speeds: what a crosswind correction needs, whatever the direction does. */
    val speedMps: Double,
    /** Direction of the mean wind vector, so a 350°/10° pair averages to 0°, not 180°. */
    val fromDeg: Double,
    val minSpeedMps: Double,
    val maxSpeedMps: Double,
    /** How far the hourly directions swing each side of [fromDeg]: the most counter-clockwise (negative) and clockwise, in degrees. */
    val fromSpreadDeg: ClosedFloatingPointRange<Double> = 0.0..0.0,
    val gustMps: Double?,
    /** Length of the mean vector over the mean speed: 1 = steady direction, near 0 = swirling. */
    val steadiness: Double,
    val temperatureC: Double?,
    val humidityPct: Double?,
    val pressureMslHpa: Double?,
)


/**
 * Hourly forecasts from Open-Meteo (free for non-commercial use, CC BY 4.0, no API key): the request, the answer read
 * into hours and the mean wind over a window, shared by Android and the web (each fetches it its own way).
 */
object Forecasts {
    /** The request for the coming two days at a point. */
    fun url(latitude: Double, longitude: Double): String =
        "https://api.open-meteo.com/v1/forecast?latitude=${fixed4(latitude)}&longitude=${fixed4(longitude)}" +
            "&hourly=wind_speed_10m,wind_direction_10m,wind_gusts_10m,temperature_2m,relative_humidity_2m,pressure_msl" +
            "&wind_speed_unit=ms&timeformat=unixtime&forecast_days=2"

    private fun fixed4(v: Double): String {
        val n = (v * 10000).roundToInt()
        val sign = if (n < 0) "-" else ""
        val a = kotlin.math.abs(n)
        return sign + (a / 10000) + "." + (a % 10000).toString().padStart(4, '0')
    }

    /** Open-Meteo explains errors as {"error": true, "reason": "..."}. */
    fun reason(body: String): String? =
        runCatching { Json.parseToJsonElement(body).jsonObject["reason"]?.jsonPrimitive?.content }.getOrNull()?.takeIf { it.isNotBlank() }

    fun elevation(text: String): Double? =
        runCatching { Json.parseToJsonElement(text).jsonObject["elevation"]?.jsonPrimitive?.doubleOrNull }.getOrNull()

    fun parse(text: String): List<ForecastHour> {
        val hourly = Json.parseToJsonElement(text).jsonObject["hourly"]?.jsonObject ?: return emptyList()
        fun column(name: String): List<Double?> =
            (hourly[name] as? JsonArray)?.map { it.jsonPrimitive.doubleOrNull } ?: emptyList()
        val times = hourly["time"]?.jsonArray?.map { it.jsonPrimitive.longOrNull } ?: return emptyList()
        val speed = column("wind_speed_10m")
        val direction = column("wind_direction_10m")
        val gust = column("wind_gusts_10m")
        val temperature = column("temperature_2m")
        val humidity = column("relative_humidity_2m")
        val pressure = column("pressure_msl")
        return times.indices.mapNotNull { i ->
            val t = times[i] ?: return@mapNotNull null
            val s = speed.getOrNull(i) ?: return@mapNotNull null
            val d = direction.getOrNull(i) ?: return@mapNotNull null
            ForecastHour(t, s, d, gust.getOrNull(i), temperature.getOrNull(i), humidity.getOrNull(i), pressure.getOrNull(i))
        }
    }

    /** Hours from the one containing [fromSec] up to and including the one containing [toSec]. */
    fun window(hours: List<ForecastHour>, fromSec: Long, toSec: Long): List<ForecastHour> {
        val start = fromSec - fromSec.mod(3600L)
        return hours.filter { it.timeSec in start..toSec }
    }

    fun summarize(hours: List<ForecastHour>): WindSummary? {
        if (hours.isEmpty()) return null
        // Vector of where the wind blows to: east and north components.
        var east = 0.0
        var north = 0.0
        for (h in hours) {
            val a = h.fromDeg * PI / 180
            east -= h.speedMps * sin(a)
            north -= h.speedMps * cos(a)
        }
        east /= hours.size
        north /= hours.size
        val mean = hours.sumOf { it.speedMps } / hours.size
        val vector = hypot(east, north)
        val from = (atan2(-east, -north) * 180 / PI).mod(360.0)
        val swings = hours.filter { it.speedMps > 0 }.map { ((it.fromDeg - from + 540.0).mod(360.0)) - 180.0 }
        return WindSummary(
            speedMps = mean,
            fromDeg = from,
            fromSpreadDeg = (swings.minOrNull() ?: 0.0)..(swings.maxOrNull() ?: 0.0),
            minSpeedMps = hours.minOf { it.speedMps },
            maxSpeedMps = hours.maxOf { it.speedMps },
            gustMps = hours.mapNotNull { it.gustMps }.maxOrNull(),
            steadiness = if (mean > 0) vector / mean else 1.0,
            temperatureC = hours.mapNotNull { it.temperatureC }.averageOrNull(),
            humidityPct = hours.mapNotNull { it.humidityPct }.averageOrNull(),
            pressureMslHpa = hours.mapNotNull { it.pressureMslHpa }.averageOrNull(),
        )
    }

    private fun List<Double>.averageOrNull(): Double? = if (isEmpty()) null else average()
}

private fun one(v: Double): String {
    val n = (v * 10).roundToInt()
    val sign = if (n < 0) "-" else ""
    val a = kotlin.math.abs(n)
    return sign + (a / 10) + "." + (a % 10)
}

/**
 * [c] with the forecast's mean wind ([factor] for the height above ground) turned to the line of fire, its range for
 * the wind bracket, and with [atmosphere] the air too ([qnh]: the pressure as well, read as QNH).
 */
fun Conditions.withForecast(s: WindSummary, factor: Double, atmosphere: Boolean, qnh: Boolean): Conditions {
    val az = azimuthDeg.toNumber() ?: 0.0
    fun rel(deg: Double) = (deg - az).mod(360.0).roundToInt().mod(360).toString()
    var next = copy(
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
