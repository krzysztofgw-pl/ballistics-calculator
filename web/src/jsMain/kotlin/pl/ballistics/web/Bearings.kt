package pl.ballistics.web

import kotlin.math.roundToInt

/**
 * A wind direction as a clock reading, the British way: 3, 3.30, 12.45 (hours and minutes, never 3.5), as on Android.
 * [halfHours] rounds to the nearest half hour.
 */
fun clockText(deg: Double, halfHours: Boolean = false): String {
    var h = deg.mod(360.0) / 30
    if (halfHours) h = (h * 2).roundToInt() / 2.0
    var hour = h.toInt()
    var minutes = ((h - hour) * 60).roundToInt()
    if (minutes == 60) { hour += 1; minutes = 0 }
    hour = hour.mod(12).let { if (it == 0) 12 else it }
    return if (minutes == 0) hour.toString() else "$hour.${minutes.toString().padStart(2, '0')}"
}

/** Compass point for a bearing: N, NNE, NE … */
fun compassPoint(deg: Double): String {
    val points = listOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
    return points[((deg.mod(360.0) / 22.5).roundToInt()) % 16]
}
