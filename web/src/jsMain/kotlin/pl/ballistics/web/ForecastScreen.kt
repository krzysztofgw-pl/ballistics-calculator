package pl.ballistics.web

import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import pl.ballistics.core.*
import kotlin.js.Date
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The wind forecast, as Android's forecast window (ForecastDialog.kt): the browser's location, the hourly forecast
 * from Open-Meteo (it answers browsers directly), a chart of the coming hours to pick the shooting window on, the
 * shooting height, and Use fills the wind (and with the switch the air) into Conditions.
 */
object ForecastScreen {
    /** Hours shown on the chart at once, and how far the arrows move it. */
    private const val CHART_HOURS = 12
    private const val PAGE_HOURS = 6

    private class Ready(val hours: List<ForecastHour>, val latitude: Double, val elevationM: Double?)

    fun open() = App.openEditor(S.titleForecast) { root ->
        val box = root.el("div")
        box.card { el("p", "hint", S.forecastLoading) }
        locate(
            { lat, lon ->
                window.fetch(Forecasts.url(lat, lon)).then { r ->
                    r.text().then { body ->
                        if (!r.ok) {
                            val why = Forecasts.reason(body)
                            failed(box, if (why != null) S.forecastRefusedReason(r.status.toInt(), why) else S.forecastRefused(r.status.toInt()))
                        } else {
                            runCatching { Ready(Forecasts.parse(body), lat, Forecasts.elevation(body)) }
                                .onSuccess { show(box, it) }
                                .onFailure { failed(box, S.forecastError(it.message ?: "?")) }
                        }
                    }
                }.catch { e -> failed(box, S.forecastFailed(e.message ?: "?")) }
            },
            { failed(box, S.errorNoLocation) },
        )
    }

    private fun locate(onFix: (Double, Double) -> Unit, onFail: () -> Unit) {
        val geo = window.navigator.asDynamic().geolocation
        if (geo == null) return onFail()
        val options: dynamic = js("({})")
        options.enableHighAccuracy = false
        options.timeout = 15000
        options.maximumAge = 600000
        geo.getCurrentPosition({ pos: dynamic -> onFix(pos.coords.latitude as Double, pos.coords.longitude as Double) }, { _: dynamic -> onFail() }, options)
    }

    private fun failed(box: HTMLElement, message: String) {
        box.clear()
        box.card { el("p", "error", message) }
        box.el("div", "actions") { button(S.actionCancel, "btn tonal") { App.closeEditor() } }
    }

    private fun show(box: HTMLElement, ready: Ready) {
        val now = (Date.now() / 1000).toLong()
        val upcoming = ready.hours.filter { it.timeSec >= now - now.mod(3600L) }
        // The window, in hours from the current one: [start, end).
        var start = 0
        var end = 2
        var page = 0
        val maxPage = max(0, upcoming.size - CHART_HOURS)
        box.clear()
        if (upcoming.isEmpty()) {
            failed(box, S.forecastNoHours)
            return
        }
        val chartCard = box.card {}
        val picture = chartCard.el("div", "forecast-chart")
        val nav = chartCard.el("div", "forecast-nav")
        chartCard.el("p", "hint", S.hintForecast)
        val result = box.el("div")
        lateinit var redraw: () -> Unit
        val earlier = nav.button("‹", "btn text forecast-page") { page = max(0, page - PAGE_HOURS); redraw() }
        val windowLabel = nav.el("span", "forecast-window")
        val later = nav.button("›", "btn text forecast-page") { page = min(maxPage, page + PAGE_HOURS); redraw() }
        earlier.setAttribute("aria-label", S.forecastEarlier)
        later.setAttribute("aria-label", S.forecastLater)

        fun drawResult() {
            result.clear()
            val ui = Store.data.ui
            val c = Store.data.conditions
            val summary = Forecasts.summarize(upcoming.drop(start).take(end - start)) ?: return
            val factor = ui.forecastHeight.factor
            val azimuth = c.azimuthDeg.toNumber() ?: 0.0
            val qnh = ui.pressureSource == PressureSource.NONE
            result.card {
                select(S.labelWindHeight, WindHeight.entries.map { it to S.windHeight(it) }, ui.forecastHeight, wide = true) { h ->
                    Store.update { it.copy(ui = it.ui.copy(forecastHeight = h)) }
                    drawResult()
                }
                el("div", "forecast-result") {
                    dial(this, summary.fromDeg, azimuth, ui.forecastTrueBearing)
                    el("div", "forecast-figures") {
                        el("div", "forecast-speed", "${fmt(summary.speedMps * factor, 1)} m/s")
                        val clock = clockText((summary.fromDeg - azimuth).mod(360.0), halfHours = true)
                        val bearing = "${summary.fromDeg.roundToInt().mod(360)}° ${compassPoint(summary.fromDeg)}"
                        el("div", "forecast-from", S.forecastFrom(if (ui.forecastTrueBearing) "$bearing · $clock" else "$clock · $bearing"))
                        el("div", "hint tight", S.forecastRange(
                            fmt(summary.minSpeedMps * factor, 1), fmt(summary.maxSpeedMps * factor, 1),
                            summary.gustMps?.let { fmt(it * factor, 1) } ?: "–",
                        ))
                        if (summary.steadiness < 0.7) el("div", "error tight", "⚠ " + S.forecastUnsteadyShort).apply {
                            setAttribute("title", S.forecastUnsteady)
                            onclick = { toast(S.forecastUnsteady); null }
                        }
                    }
                }
                val values = listOfNotNull(
                    summary.temperatureC?.let { "${fmt(it, 1)} °C" },
                    summary.humidityPct?.let { "${it.roundToInt()} %" },
                    summary.pressureMslHpa?.takeIf { qnh }?.let { "${it.roundToInt()} hPa QNH" },
                ).joinToString(" · ")
                switch(S.labelForecastAtmosphere, ui.forecastFillAtmosphere) { v -> Store.update { it.copy(ui = it.ui.copy(forecastFillAtmosphere = v)) } }
                if (values.isNotEmpty()) el("p", "hint", values)
                el("p", "hint", S.forecastSource)
            }
            result.el("div", "actions") {
                button(S.actionCancel, "btn tonal") { App.closeEditor() }
                button(S.actionUse, "btn filled") {
                    val u = Store.data.ui
                    Store.updateConditions { c0 ->
                        // A pressure source set in Settings wins: the forecast's QNH does not overwrite its reading.
                        var next = c0.withForecast(summary, u.forecastHeight.factor, u.forecastFillAtmosphere, qnh = u.pressureSource == PressureSource.NONE)
                        if (u.locationSetsLatitude) next = next.copy(latitudeDeg = fmt(ready.latitude, 2))
                        // The web has no terrain map: the forecast's own terrain height stands in for it.
                        if (u.altitudeSource == AltitudeSource.TERRAIN) ready.elevationM?.let { next = next.copy(altitudeM = it.roundToInt().toString()) }
                        next
                    }
                    App.closeEditor()
                }
            }
        }

        redraw = {
            picture.clear()
            chart(picture, upcoming, page, start, end, Store.data.conditions.azimuthDeg.toNumber() ?: 0.0, Store.data.ui.forecastTrueBearing) { a, b ->
                start = a; end = b
                windowLabel.textContent = windowText(upcoming, start, end)
                drawResult()
                redraw()
            }
            earlier.disabled = page <= 0
            later.disabled = page >= maxPage
            windowLabel.textContent = windowText(upcoming, start, end)
        }
        redraw()
        drawResult()
    }

    private fun two(n: Int) = n.toString().padStart(2, '0')
    private val days = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

    private fun windowText(hours: List<ForecastHour>, start: Int, end: Int): String {
        val from = hours.getOrNull(start) ?: return ""
        val to = (hours.getOrNull(end - 1) ?: from).timeSec + 3600
        val a = Date(from.timeSec * 1000.0)
        val b = Date(to * 1000.0)
        return "${days[a.getDay()]} ${two(a.getHours())}:${two(a.getMinutes())}–${two(b.getHours())}:${two(b.getMinutes())}"
    }

    private fun css(name: String): String =
        window.getComputedStyle(document.documentElement!!).getPropertyValue(name).trim().ifEmpty { "#888" }

    /** A unit vector on screen for a bearing: 0 up, clockwise. */
    private fun ux(deg: Double) = sin(deg * PI / 180)
    private fun uy(deg: Double) = -cos(deg * PI / 180)

    private fun CanvasRenderingContext2D.arrow(fromX: Double, fromY: Double, toX: Double, toY: Double, color: String, width: Double, head: Double) {
        strokeStyle = color
        fillStyle = color
        lineWidth = width
        lineCap = "round".asDynamic()
        val dx = toX - fromX
        val dy = toY - fromY
        val len = kotlin.math.hypot(dx, dy).takeIf { it > 0 } ?: return
        val ex = dx / len
        val ey = dy / len
        beginPath(); moveTo(fromX, fromY); lineTo(toX - ex * head * 0.6, toY - ey * head * 0.6); stroke()
        beginPath()
        moveTo(toX, toY)
        lineTo(toX - ex * head - ey * head * 0.5, toY - ey * head + ex * head * 0.5)
        lineTo(toX - ex * head + ey * head * 0.5, toY - ey * head - ex * head * 0.5)
        closePath(); fill()
    }

    /**
     * Bars of the mean wind (dark) and gusts (light) for [CHART_HOURS] hours from [first], an arrow above each where the
     * wind blows (12 up is down range, or north up with [trueBearing]). The window [start, end) is shaded: a tap picks an
     * hour, a drag from it stretches the window over more hours.
     */
    private fun chart(
        parent: HTMLElement, hours: List<ForecastHour>, first: Int, start: Int, end: Int, azimuthDeg: Double, trueBearing: Boolean,
        onWindow: (Int, Int) -> Unit,
    ) {
        val c = parent.el("canvas", "chart-canvas") as HTMLCanvasElement
        // Clear of the card's rounded right edge.
        val width = (parent.clientWidth.takeIf { it > 0 } ?: 340).toDouble() - 16
        val height = 190.0
        val ratio = window.devicePixelRatio
        c.width = (width * ratio).toInt()
        c.height = (height * ratio).toInt()
        c.style.width = "${width}px"
        c.style.height = "${height}px"
        c.style.setProperty("touch-action", "pan-y")
        val ctx = c.getContext("2d") as CanvasRenderingContext2D
        ctx.scale(ratio, ratio)
        val tint = css("--tint")
        val soft = css("--tint-soft")
        val muted = css("--muted")
        val grid = css("--line")
        val shown = hours.drop(first).take(CHART_HOURS)
        val top = shown.maxOfOrNull { it.gustMps ?: it.speedMps } ?: 0.0
        val yMax = max(5.0, ceil(top / 5) * 5)
        val axis = 26.0
        val arrowRow = 24.0
        val bottom = height - 18
        val bar = (width - axis) / CHART_HOURS
        fun y(v: Double) = bottom - (bottom - arrowRow - 4) * (v / yMax)

        ctx.font = "10px -apple-system, sans-serif"
        ctx.textAlign = "right".asDynamic()
        ctx.textBaseline = "middle".asDynamic()
        for (v in listOf(0.0, yMax / 2, yMax)) {
            ctx.strokeStyle = grid
            ctx.lineWidth = 1.0
            ctx.beginPath(); ctx.moveTo(axis, y(v)); ctx.lineTo(width, y(v)); ctx.stroke()
            ctx.fillStyle = muted
            ctx.fillText(fmt(v, 1).removeSuffix(".0"), axis - 6, y(v))
        }
        // What the arrows are drawn against: north or the line of fire.
        ctx.textAlign = "left".asDynamic()
        ctx.font = "bold 10px -apple-system, sans-serif"
        ctx.fillStyle = if (trueBearing) "#E53935" else muted
        ctx.fillText(if (trueBearing) "N↑" else "12↑", 0.0, arrowRow / 2)

        val a = (start - first).coerceIn(0, CHART_HOURS)
        val b = (end - first).coerceIn(0, CHART_HOURS)
        if (b > a) {
            ctx.fillStyle = soft
            ctx.fillRect(axis + a * bar, 0.0, (b - a) * bar, bottom)
        }
        ctx.font = "10px -apple-system, sans-serif"
        ctx.textAlign = "center".asDynamic()
        ctx.textBaseline = "top".asDynamic()
        shown.forEachIndexed { i, h ->
            val hour = first + i
            val inWindow = hour in start until end
            val x = axis + i * bar + bar * 0.2
            val w = bar * 0.6
            h.gustMps?.takeIf { it > h.speedMps }?.let { g ->
                ctx.globalAlpha = 0.35
                ctx.fillStyle = if (inWindow) tint else muted
                ctx.fillRect(x, y(g), w, y(h.speedMps) - y(g))
                ctx.globalAlpha = 1.0
            }
            ctx.fillStyle = if (inWindow) tint else muted
            ctx.fillRect(x, y(h.speedMps), w, bottom - y(h.speedMps))
            // Arrow from where the wind comes to where it goes.
            val dir = if (trueBearing) h.fromDeg else h.fromDeg - azimuthDeg
            val cx = x + w / 2
            val cy = arrowRow / 2
            val half = min(bar * 0.42, 9.0)
            ctx.arrow(cx + ux(dir) * half, cy + uy(dir) * half, cx - ux(dir) * half, cy - uy(dir) * half, if (inWindow) tint else muted, 2.0, 6.0)
            if (hour % 2 == 0) {
                ctx.fillStyle = muted
                ctx.fillText(two(Date(h.timeSec * 1000.0).getHours()), cx, bottom + 3)
            }
        }

        // A tap picks one hour; a drag from it stretches the window either way.
        var anchor: Int? = null
        fun hourAt(clientX: Double): Int {
            val r = c.getBoundingClientRect()
            return (first + ((clientX - r.left - axis) / bar).toInt()).coerceIn(0, hours.size - 1)
        }
        var pending: Pair<Int, Int>? = null
        c.addEventListener("pointerdown", { e: Event ->
            val h = hourAt((e.asDynamic().clientX as Number).toDouble())
            anchor = h
            pending = h to h + 1
            c.setPointerCapture(e.asDynamic().pointerId)
        })
        c.addEventListener("pointermove", { e: Event ->
            val from = anchor ?: return@addEventListener
            val h = hourAt((e.asDynamic().clientX as Number).toDouble())
            pending = min(from, h) to max(from, h) + 1
        })
        c.addEventListener("pointerup", { _: Event ->
            anchor = null
            pending?.let { (s, t) -> onWindow(s, t) }
            pending = null
        })
        c.addEventListener("pointercancel", { _: Event -> anchor = null; pending = null })
    }

    /** A small dial of the suggested wind: as a clock, the line of fire up and a red N where north is; or north up. */
    private fun dial(parent: HTMLElement, fromDeg: Double, azimuthDeg: Double, trueBearing: Boolean) {
        val c = parent.el("canvas", "forecast-dial") as HTMLCanvasElement
        val size = 84.0
        val ratio = window.devicePixelRatio
        c.width = (size * ratio).toInt()
        c.height = (size * ratio).toInt()
        c.style.width = "${size}px"
        c.style.height = "${size}px"
        val ctx = c.getContext("2d") as CanvasRenderingContext2D
        ctx.scale(ratio, ratio)
        val cx = size / 2
        val cy = size / 2
        val r = size / 2 - 1
        val fire = if (trueBearing) azimuthDeg else 0.0
        val north = if (trueBearing) 0.0 else -azimuthDeg
        val wind = if (trueBearing) fromDeg else fromDeg - azimuthDeg
        ctx.fillStyle = css("--surface")
        ctx.beginPath(); ctx.arc(cx, cy, r, 0.0, 2 * PI); ctx.fill()
        ctx.strokeStyle = css("--line")
        ctx.lineWidth = 1.0
        ctx.stroke()
        ctx.strokeStyle = css("--muted")
        for (d in 0 until 360 step 30) {
            val len = if (d % 90 == 0) 6.0 else 3.0
            ctx.lineWidth = 1.2
            ctx.beginPath()
            ctx.moveTo(cx + ux(d.toDouble()) * r, cy + uy(d.toDouble()) * r)
            ctx.lineTo(cx + ux(d.toDouble()) * (r - len), cy + uy(d.toDouble()) * (r - len))
            ctx.stroke()
        }
        ctx.setLineDash(arrayOf(4.0, 3.0))
        ctx.lineWidth = 2.0
        ctx.beginPath(); ctx.moveTo(cx, cy); ctx.lineTo(cx + ux(fire) * (r - 8), cy + uy(fire) * (r - 8)); ctx.stroke()
        ctx.setLineDash(arrayOf())
        // North: a red wedge on the rim and an N inside it.
        val red = "#E53935"
        val nx = ux(north)
        val ny = uy(north)
        ctx.fillStyle = red
        ctx.beginPath()
        ctx.moveTo(cx + nx * (r + 1), cy + ny * (r + 1))
        ctx.lineTo(cx + nx * (r - 8) - ny * 5, cy + ny * (r - 8) + nx * 5)
        ctx.lineTo(cx + nx * (r - 8) + ny * 5, cy + ny * (r - 8) - nx * 5)
        ctx.closePath(); ctx.fill()
        ctx.font = "800 13px -apple-system, sans-serif"
        ctx.textAlign = "center".asDynamic()
        ctx.textBaseline = "middle".asDynamic()
        ctx.fillText("N", cx + nx * (r - 18), cy + ny * (r - 18))
        ctx.arrow(cx + ux(wind) * (r - 3), cy + uy(wind) * (r - 3), cx + ux(wind) * 5, cy + uy(wind) * 5, css("--tint"), 4.5, 12.0)
    }
}
