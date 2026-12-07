package pl.ballistics.app.ui

import android.content.Context
import android.widget.Toast
import pl.ballistics.app.R
import pl.ballistics.app.data.GarminPressure

/** The Garmin watch compass, read through Station Pressure: the watch shows its heading and sends it on START. */
object WatchCompass {
    /** A heading in degrees from north (0–359) and the station pressure sent with it, or why there is none. */
    sealed interface Reading {
        data class Heading(val degrees: Double, val hPa: Double) : Reading
        data class Failed(val message: String) : Reading
    }

    /** Asks the watch for its heading; tells the user to aim and press START. Up to a minute and a half. */
    suspend fun read(context: Context): Reading {
        Toast.makeText(context, context.getString(R.string.watch_compass_aim), Toast.LENGTH_LONG).show()
        val result = GarminPressure.read(context, timeoutMs = 90_000, heading = true) {
            Toast.makeText(context, context.getString(R.string.watch_pressure_confirm), Toast.LENGTH_SHORT).show()
        }
        return when (result) {
            is GarminPressure.Result.Pressure -> result.headingDeg?.let { Reading.Heading(it, result.hPa) }
                ?: Reading.Failed(context.getString(R.string.watch_compass_none))
            GarminPressure.Result.NoGarminConnect -> Reading.Failed(context.getString(R.string.watch_pressure_no_connect))
            GarminPressure.Result.NoWatch -> Reading.Failed(context.getString(R.string.watch_pressure_no_watch))
            GarminPressure.Result.Blocked -> Reading.Failed(context.getString(R.string.stealth_watch_blocked))
            GarminPressure.Result.AppNotInstalled -> Reading.Failed(context.getString(R.string.watch_pressure_not_installed))
            GarminPressure.Result.NoHeading -> Reading.Failed(context.getString(R.string.watch_compass_old_app))
            is GarminPressure.Result.NoAnswer -> Reading.Failed(context.getString(R.string.watch_pressure_no_answer, result.details))
        }
    }
}
