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

    private companion object {
        const val PREFS = "local_state"
        const val LAST_TAB = "last_tab"
        const val LAST_REFRESH = "last_refresh"
    }
}
