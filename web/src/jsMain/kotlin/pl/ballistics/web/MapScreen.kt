package pl.ballistics.web

import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import pl.ballistics.core.*
import kotlin.math.PI
import kotlin.math.roundToInt

/**
 * Picks the target on a map, as Android's map screen (MapTargetScreen.kt), online only: the shooter's point (the
 * browser's location, or put down by hand with Shooter picked), then the target with a tap. Below: azimuth from true
 * north, distance along the line of sight and, when both ground heights are known (Open-Meteo's elevation), the shot
 * angle. Use fills them in. The styles are core's MapStyles, the same as Android's; MapLibre GL JS is loaded only
 * when the map opens.
 */
object MapScreen {
    private const val SHOOTER_KEY = "ballistics.mapShooter"
    private const val TARGET_KEY = "ballistics.mapTarget"
    private const val EOX_MAPS_URL = "https://maps.eox.at"

    private var library: dynamic = null

    /** Loads MapLibre GL JS once (served beside app.js), then calls [ready] with it. */
    private fun load(ready: (dynamic) -> Unit, failed: () -> Unit) {
        if (library != null) return ready(library)
        val css = document.createElement("link")
        css.setAttribute("rel", "stylesheet")
        css.setAttribute("href", "maplibre/maplibre-gl.css")
        document.head!!.appendChild(css)
        val script = document.createElement("script")
        script.setAttribute("src", "maplibre/maplibre-gl.js")
        script.asDynamic().onload = {
            library = window.asDynamic().maplibregl
            if (library == null) failed() else ready(library)
        }
        script.asDynamic().onerror = { failed() }
        document.head!!.appendChild(script)
    }

    private fun stored(key: String): GeoPoint? = localStorage.getItem(key)?.split(",")?.takeIf { it.size == 2 }?.let { (a, b) ->
        val lat = a.toDoubleOrNull()
        val lon = b.toDoubleOrNull()
        if (lat != null && lon != null) GeoPoint(lat, lon) else null
    }

    /** Where the shooter was last put on the map, if anywhere; the fallback when the browser gives no location. */
    fun shooterPoint(): GeoPoint? = stored(SHOOTER_KEY)

    private fun store(key: String, p: GeoPoint) = localStorage.setItem(key, "${p.latitude},${p.longitude}")

    /** The glyphs served beside app.js, as an absolute URL template (MapLibre fetches them itself). */
    private fun glyphs(): String {
        val base = document.baseURI.substringBefore("#").substringBefore("?").substringBeforeLast("/") + "/"
        return base + "glyphs/{fontstack}/{range}.pbf"
    }

    /** The imported offline packs (OfflineMaps.kt), read when the map opens. */
    private var packs: List<OfflineMaps.Pack> = emptyList()

    /** Core's styles, as on Android: online sources where there is a network, the imported packs where they cover. */
    private fun style(layer: MapLayer): dynamic {
        val online = window.navigator.onLine
        val photo = packs.sources(OfflineMaps.Layer.PHOTO)
        val map = packs.sources(OfflineMaps.Layer.MAP)
        return when (layer) {
            MapLayer.PHOTO -> JSON.parse(MapStyles.imagery(hybrid = false, online, photo, map, glyphs()))
            MapLayer.HYBRID -> JSON.parse(MapStyles.imagery(hybrid = true, online, photo, map, glyphs()))
            MapLayer.MAP -> if (!online && map.isNotEmpty()) JSON.parse(MapStyles.offlineMap(map, glyphs())) else MapStyles.MAP_STYLE_URL
        }
    }

    fun open(): Unit = App.openEditor(S.titleMap) { root ->
        var shooter = stored(SHOOTER_KEY)
        var target = stored(TARGET_KEY)
        var shooterFromGps = false
        var accuracy: Double? = null
        var placingShooter = shooter == null
        var rise: Double? = null
        var riseFor: Pair<GeoPoint, GeoPoint>? = null

        val layerRow = root.el("div", "map-layers")
        val frame = root.el("div", "map-frame")
        val mapBox = frame.el("div", "map-box")
        val overlay = frame.el("canvas", "map-overlay") as HTMLCanvasElement
        val gps = frame.el("button", "icon-btn glass map-gps") {
            setAttribute("type", "button")
            setAttribute("aria-label", S.mapShooterGps)
            innerHTML = Icons.PLACE
        }
        val credit = frame.el("a", "map-credit", S.mapAttributionEox) {
            setAttribute("href", EOX_MAPS_URL)
            setAttribute("target", "_blank")
            setAttribute("rel", "noopener")
        }
        val panel = root.card {}
        root.el("div", "actions start") {
            button(S.titleOfflineMaps, "btn tonal compact") { OfflineMaps.open { open() } }
        }
        val modeRow = panel.el("div")
        val pills = panel.el("div", "map-pills")
        val actions = root.el("div", "actions")
        var map: dynamic = null

        fun drawOverlay() {
            val m = map ?: return
            val w = frame.clientWidth.toDouble()
            val h = frame.clientHeight.toDouble()
            val ratio = window.devicePixelRatio
            overlay.width = (w * ratio).toInt()
            overlay.height = (h * ratio).toInt()
            overlay.style.width = "${w}px"
            overlay.style.height = "${h}px"
            val ctx = overlay.getContext("2d") as CanvasRenderingContext2D
            ctx.scale(ratio, ratio)
            fun at(p: GeoPoint): Pair<Double, Double> {
                val pt = m.project(arrayOf(p.longitude, p.latitude))
                return (pt.x as Double) to (pt.y as Double)
            }
            val s = shooter?.let(::at)
            val t = target?.let(::at)
            if (s != null && t != null) {
                ctx.lineCap = "round".asDynamic()
                ctx.strokeStyle = "rgba(0,0,0,0.5)"
                ctx.lineWidth = 5.0
                ctx.beginPath(); ctx.moveTo(s.first, s.second); ctx.lineTo(t.first, t.second); ctx.stroke()
                ctx.strokeStyle = "#FFB74D"
                ctx.lineWidth = 3.0
                ctx.setLineDash(arrayOf(8.0, 6.0))
                ctx.beginPath(); ctx.moveTo(s.first, s.second); ctx.lineTo(t.first, t.second); ctx.stroke()
                ctx.setLineDash(arrayOf())
                // Ground distance at the middle of the line.
                val text = "${MapGeometry.distanceM(shooter!!, target!!).roundToInt()} m"
                ctx.font = "bold 13px -apple-system, sans-serif"
                val tw = ctx.measureText(text).width / 2 + 8
                val mx = (s.first + t.first) / 2 + 14
                val my = (s.second + t.second) / 2
                ctx.fillStyle = "rgba(255,255,255,0.92)"
                ctx.beginPath(); ctx.asDynamic().roundRect(mx - tw, my - 12, 2 * tw, 24, 12); ctx.fill()
                ctx.fillStyle = "#000"
                ctx.textAlign = "center".asDynamic()
                ctx.textBaseline = "middle".asDynamic()
                ctx.fillText(text, mx, my + 1)
            }
            if (s != null) {
                ctx.strokeStyle = "rgba(0,0,0,0.5)"
                ctx.lineWidth = 5.0
                ctx.beginPath(); ctx.arc(s.first, s.second, 13.0, 0.0, 2 * PI); ctx.stroke()
                ctx.strokeStyle = "#fff"
                ctx.lineWidth = 3.0
                ctx.beginPath(); ctx.arc(s.first, s.second, 12.0, 0.0, 2 * PI); ctx.stroke()
                ctx.fillStyle = "#fff"
                ctx.beginPath(); ctx.arc(s.first, s.second, 3.0, 0.0, 2 * PI); ctx.fill()
            }
            if (t != null) {
                val r = 11.0
                for ((color, width) in listOf("rgba(0,0,0,0.5)" to 6.0, "#FF5252" to 4.0)) {
                    ctx.strokeStyle = color
                    ctx.lineWidth = width
                    ctx.beginPath()
                    ctx.moveTo(t.first - r, t.second - r); ctx.lineTo(t.first + r, t.second + r)
                    ctx.moveTo(t.first - r, t.second + r); ctx.lineTo(t.first + r, t.second - r)
                    ctx.stroke()
                }
            }
        }

        lateinit var drawPanel: () -> Unit

        // Ground heights of both points for the shot angle: Open-Meteo's elevation answers browsers directly.
        fun heights() {
            val s = shooter ?: return
            val t = target ?: return
            if (riseFor == s to t) return
            riseFor = s to t
            rise = null
            val url = "https://api.open-meteo.com/v1/elevation?latitude=${fmt(s.latitude, 5)},${fmt(t.latitude, 5)}" +
                "&longitude=${fmt(s.longitude, 5)},${fmt(t.longitude, 5)}"
            window.fetch(url).then { r -> if (r.ok) r.json() else null }.then { body ->
                val e = body?.asDynamic()?.elevation
                if (riseFor == s to t && e != null && (e.length as Int) == 2) {
                    rise = (e[1] as Double) - (e[0] as Double)
                    drawPanel()
                }
            }.catch { }
        }

        fun putShooter(p: GeoPoint, fromGps: Boolean) {
            shooter = p
            shooterFromGps = fromGps
            store(SHOOTER_KEY, p)
            if (target == null) placingShooter = false
            heights(); drawPanel(); drawOverlay()
        }

        fun putTarget(p: GeoPoint) {
            target = p
            store(TARGET_KEY, p)
            heights(); drawPanel(); drawOverlay()
        }

        fun locate(move: Boolean) {
            val geo = window.navigator.asDynamic().geolocation
            if (geo == null) { toast(S.mapNoGps); return }
            val options: dynamic = js("({})")
            options.enableHighAccuracy = true
            options.timeout = 15000
            geo.getCurrentPosition({ pos: dynamic ->
                accuracy = pos.coords.accuracy as? Double
                val p = GeoPoint(pos.coords.latitude as Double, pos.coords.longitude as Double)
                putShooter(p, fromGps = true)
                if (move && map != null) {
                    val fly: dynamic = js("({})")
                    fly.center = arrayOf(p.longitude, p.latitude)
                    fly.zoom = 16
                    map.flyTo(fly)
                }
            }, { e: dynamic -> toast(if (e?.code == 1) S.errorLocationDenied else S.mapNoGps) }, options)
        }
        gps.onclick = { locate(move = true); null }

        drawPanel = {
            modeRow.clear()
            modeRow.select(S.labelMapPlacing, listOf(true to S.mapShooter, false to S.mapTarget), placingShooter, wide = true) { v -> placingShooter = v; drawPanel() }
            if (shooter != null && shooterFromGps) modeRow.el("p", "hint tight-right", accuracy?.let { "GPS ±${it.roundToInt()} m" } ?: "GPS")
            val s = shooter
            val t = target
            val ground = if (s != null && t != null) MapGeometry.distanceM(s, t) else null
            val bearing = if (s != null && t != null) MapGeometry.bearingDeg(s, t) else null
            val angle = ground?.let { g -> rise?.let { MapGeometry.shotAngleDeg(g, it) } }
            val range = ground?.let { g -> rise?.let { MapGeometry.slantM(g, it) } ?: g }
            pills.clear()
            fun pill(label: String, value: String) = pills.el("div", "map-pill") {
                el("span", "map-pill-label", label)
                el("span", "map-pill-value", value)
            }
            pill(S.labelAzimuthShort, bearing?.let { "${it.roundToInt().mod(360)}°" } ?: "–")
            pill(S.mapDistance, range?.let { "${it.roundToInt()} m" } ?: "–")
            pill(S.mapShotAngle, angle?.let { (if (it >= 0) "+" else "−") + fmt(kotlin.math.abs(it), 1) + "°" } ?: "–")
            actions.clear()
            actions.button(S.actionCancel, "btn tonal") { App.closeEditor() }
            actions.button(S.mapUse, "btn filled") {
                Store.updateConditions { c ->
                    var next = c.copy(azimuthDeg = bearing!!.roundToInt().mod(360).toString(), targetRangeM = range!!.roundToInt().toString())
                    if (angle != null) next = next.copy(lookAngleDeg = fmt(angle, 1))
                    next
                }
                App.closeEditor()
            }.disabled = bearing == null || range == null
        }

        fun drawLayers() {
            layerRow.clear()
            val layer = Store.data.ui.mapLayer
            layerRow.select("", MapLayer.entries.map { it to S.mapLayer(it) }, layer, wide = true) { v ->
                Store.update { it.copy(ui = it.ui.copy(mapLayer = v)) }
                map?.setStyle(style(v))
                credit.style.display = if (v == MapLayer.MAP) "none" else ""
                drawLayers()
            }
            credit.style.display = if (layer == MapLayer.MAP) "none" else ""
        }

        drawLayers()
        drawPanel()
        fun create(lib: dynamic) {
            val start = target ?: shooter
            val options: dynamic = js("({})")
            options.container = mapBox
            options.style = style(Store.data.ui.mapLayer)
            options.center = start?.let { arrayOf(it.longitude, it.latitude) } ?: arrayOf(19.4, 52.1)
            options.zoom = if (start != null) 15 else 5
            options.attributionControl = false
            options.dragRotate = false
            options.pitchWithRotate = false
            map = js("Reflect").construct(lib.Map, arrayOf(options))
            map.touchZoomRotate.disableRotation()
            // The credits behind an (i) in the lower left, as on Android; closed until tapped.
            val attribution = js("Reflect").construct(lib.AttributionControl, arrayOf(js("({ compact: true })")))
            map.addControl(attribution, "bottom-left")
            fun closeCredits() = mapBox.querySelector(".maplibregl-ctrl-attrib")?.classList?.remove("maplibregl-compact-show")
            map.on("move") { drawOverlay() }
            map.on("resize") { drawOverlay() }
            map.on("load") { drawOverlay(); closeCredits() }
            // Also while tiles still load (offline, "load" waits for every online source to fail).
            map.on("render") { drawOverlay() }
            map.on("styledata") { closeCredits() }
            map.on("click") { e: dynamic ->
                val p = GeoPoint(e.lngLat.lat as Double, e.lngLat.lng as Double)
                if (placingShooter) putShooter(p, fromGps = false) else putTarget(p)
            }
            // No point kept from before: start from the browser's location.
            if (shooter == null) locate(move = true)
            heights()
        }
        load({ lib ->
            OfflineMaps.list { list ->
                packs = list
                OfflineMaps.register(lib, list) { create(lib) }
            }
        }, { mapBox.el("p", "error", S.mapFailed) })
    }
}
