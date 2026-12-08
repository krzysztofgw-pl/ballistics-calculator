package pl.ballistics.app.data

import android.content.Context

/** What belongs to this phone only and is never synced: the tab last open and when the conditions were last refreshed. */
class LocalState(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var lastTab: Int
        get() = prefs.getInt(LAST_TAB, -1)
        set(value) = prefs.edit().putInt(LAST_TAB, value).apply()

    /** Wall-clock time of the last refresh that filled anything; 0 if never. */
    var lastRefreshMs: Long
        get() = prefs.getLong(LAST_REFRESH, 0)
        set(value) = prefs.edit().putLong(LAST_REFRESH, value).apply()

    /** Where the shooter and the target were last put on the target map; private, so never synced. */
    var mapShooter: GeoPoint?
        get() = point(MAP_SHOOTER)
        set(value) = setPoint(MAP_SHOOTER, value)

    var mapTarget: GeoPoint?
        get() = point(MAP_TARGET)
        set(value) = setPoint(MAP_TARGET, value)

    private fun point(key: String): GeoPoint? {
        val parts = prefs.getString(key, null)?.split(',') ?: return null
        val lat = parts.getOrNull(0)?.toDoubleOrNull() ?: return null
        val lon = parts.getOrNull(1)?.toDoubleOrNull() ?: return null
        return GeoPoint(lat, lon)
    }

    private fun setPoint(key: String, value: GeoPoint?) =
        prefs.edit().apply { if (value == null) remove(key) else putString(key, "${value.latitude},${value.longitude}") }.apply()

    private companion object {
        const val PREFS = "local_state"
        const val LAST_TAB = "last_tab"
        const val LAST_REFRESH = "last_refresh"
        const val MAP_SHOOTER = "map_shooter"
        const val MAP_TARGET = "map_target"
    }
}
