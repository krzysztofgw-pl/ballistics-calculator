package pl.ballistics.web

import kotlinx.browser.window

/**
 * Where the shooter is, as Android's DeviceSensors.position: the browser's location or, without one,
 * the shooter's point last put on the map (MapScreen.kt).
 */
object Position {
    /**
     * Calls [onFix] with the latitude, the longitude and whether they are the map point, or [onFail] with
     * why there is no position. The browser asks for permission on the first call; once refused, or with
     * Location Services off on an iPhone, it fails at once without asking.
     */
    fun locate(highAccuracy: Boolean, onFix: (Double, Double, Boolean) -> Unit, onFail: (String) -> Unit) {
        fun fallback(why: String) {
            val p = MapScreen.shooterPoint()
            if (p != null) onFix(p.latitude, p.longitude, true) else onFail(why)
        }
        browser(highAccuracy, { lat, lon -> onFix(lat, lon, false) }, ::fallback)
    }

    /** The browser's location alone; [onFail] gets the reason for the error the browser gave. */
    fun browser(highAccuracy: Boolean, onFix: (Double, Double) -> Unit, onFail: (String) -> Unit) {
        val geo = window.navigator.asDynamic().geolocation
        if (geo == null || window.asDynamic().isSecureContext == false) return onFail(S.errorNoLocation)
        val options: dynamic = js("({})")
        options.enableHighAccuracy = highAccuracy
        options.timeout = 15000
        options.maximumAge = if (highAccuracy) 0 else 600000
        geo.getCurrentPosition(
            { pos: dynamic -> onFix(pos.coords.latitude as Double, pos.coords.longitude as Double) },
            { e: dynamic -> onFail(reason(e?.code as? Int)) },
            options,
        )
    }

    /** GeolocationPositionError codes: 1 refused, 2 no position, 3 timed out. */
    private fun reason(code: Int?): String = when (code) {
        1 -> S.errorLocationDenied
        3 -> S.errorLocationTimeout
        else -> S.errorNoLocation
    }
}
