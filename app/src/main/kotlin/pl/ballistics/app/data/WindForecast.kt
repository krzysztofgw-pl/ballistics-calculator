package pl.ballistics.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.ballistics.core.Forecasts
import java.net.HttpURLConnection
import java.net.URL

typealias ForecastHour = pl.ballistics.core.ForecastHour
typealias WindSummary = pl.ballistics.core.WindSummary

/** Hourly forecasts from Open-Meteo (free for non-commercial use, CC BY 4.0, no API key). */
object WindForecast {
    /** The hourly forecast and the terrain height (m above sea level) Open-Meteo reports for the point. */
    data class Result(val hours: List<ForecastHour>, val elevationM: Double?)

    suspend fun fetch(latitude: Double, longitude: Double): Result = withContext(Dispatchers.IO) {
        Stealth.checkNetwork()
        val connection = URL(Forecasts.url(latitude, longitude)).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        // Name the app, as public APIs ask, rather than the platform's generic Dalvik agent.
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.setRequestProperty("Accept", "application/json")
        try {
            val code = connection.responseCode
            if (code != 200) {
                val body = runCatching { connection.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull()
                throw RefusedException(code, body?.let(::reason))
            }
            val text = connection.inputStream.bufferedReader().use { it.readText() }
            Result(parse(text), elevation(text))
        } finally {
            connection.disconnect()
        }
    }

    val USER_AGENT = "KGWLabs-Ballistics/${pl.ballistics.app.BuildConfig.VERSION_NAME} (Android; +https://github.com/krzysztofgw-pl/ballistics-calculator)"

    /** The service answered, but not with a forecast: [code] is the HTTP status, [reason] what Open-Meteo says, if anything. */
    class RefusedException(val code: Int, val reason: String?) : java.io.IOException("HTTP $code" + (reason?.let { ": $it" } ?: ""))

    fun reason(body: String): String? = Forecasts.reason(body)
    fun elevation(text: String): Double? = Forecasts.elevation(text)
    fun parse(text: String): List<ForecastHour> = Forecasts.parse(text)
    fun window(hours: List<ForecastHour>, fromSec: Long, toSec: Long): List<ForecastHour> = Forecasts.window(hours, fromSec, toSec)
    fun summarize(hours: List<ForecastHour>): WindSummary? = Forecasts.summarize(hours)
}
