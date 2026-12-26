package pl.ballistics.app.ui

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A correction or gap on the Target tab, with its unit: under 1 cm in mm, under 10 cm in cm, both with one decimal
 * ("1,2 mm", "4,3 cm"), from 10 cm whole centimetres (Krzysiek, 2026-12-26). Decimals follow the phone's locale.
 */
internal fun lengthText(m: Double): String {
    val mm = abs(m) * 1000
    val sign = if (m < 0) "-" else ""
    return when {
        // Judged on the rounded figure, so 9.96 mm reads "1.0 cm", not "10.0 mm".
        (mm * 10).roundToInt() < 100 -> sign + "%.1f".format(mm) + " mm"
        mm.roundToInt() < 100 -> sign + "%.1f".format(mm / 10) + " cm"
        else -> sign + (mm / 10).roundToInt() + " cm"
    }
}
