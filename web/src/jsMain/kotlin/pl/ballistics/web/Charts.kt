package pl.ballistics.web

import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * A marked point on a chart. The first points with a [title] get callouts: the bold title (in coloured pieces) over a
 * smaller [subtitle].
 */
class ChartPoint(val x: Double, val y: Double, val color: String, val title: List<Pair<String, String>>? = null, val subtitle: String? = null) {
    constructor(x: Double, y: Double, color: String, title: String, subtitle: String? = null) : this(x, y, color, listOf(title to color), subtitle)
}

class ChartSeries(val label: String, val color: String, val points: List<Pair<Double, Double>>)

/** Distinct line colours that read on both light and dark backgrounds, as on Android. */
val chartColors = listOf("#E53935", "#1E88E5", "#43A047", "#FB8C00", "#8E24AA", "#00897B")

/** The y value at [x], interpolated between points sorted by x; null outside them. */
fun List<Pair<Double, Double>>.valueAt(x: Double): Double? {
    if (isEmpty() || x < first().first - 1e-9 || x > last().first + 1e-9) return null
    val i = indexOfFirst { it.first >= x }.takeIf { it >= 0 } ?: return last().second
    if (i == 0) return first().second
    val (x0, y0) = this[i - 1]
    val (x1, y1) = this[i]
    return if (x1 == x0) y1 else y0 + (x - x0) / (x1 - x0) * (y1 - y0)
}

/** Round tick values covering [min]..[max], about five of them. */
fun niceTicks(min: Double, max: Double): List<Double> {
    val span = (max - min).takeIf { it > 1e-9 } ?: 1.0
    val raw = span / 5
    val magnitude = 10.0.pow(floor(log10(raw)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * magnitude >= raw } * magnitude
    val start = floor(min / step) * step
    val end = maxOf(ceil(max / step) * step, start + step)
    val count = ((end - start) / step).roundToInt()
    return (0..count).map { start + it * step }.map { if (abs(it) < step * 1e-6) 0.0 else it }
}

/**
 * A plain line chart, as on Android (Charts.kt LineChart): a zero line, an optional dashed marker and a legend.
 * A finger (or the mouse) reads the chart where it is dragged or taps; the reading stays until a tap clears it.
 * Holding still on a reading for half a second calls [onPick] with its x (use that distance), when given.
 */
object Charts {
    private fun css(name: String): String =
        window.getComputedStyle(document.documentElement!!).getPropertyValue(name).trim().ifEmpty { "#888" }

    fun line(
        parent: HTMLElement,
        title: String,
        series: List<ChartSeries>,
        xTicks: List<Double>,
        xLabel: (Double) -> String,
        yLabel: (Double) -> String,
        markerX: Double? = null,
        points: List<ChartPoint> = emptyList(),
        fillBetween: String? = null,
        xBands: List<ClosedFloatingPointRange<Double>> = emptyList(),
        xBandLabel: String? = null,
        yBand: ClosedFloatingPointRange<Double>? = null,
        readout: ((Double) -> List<ChartPoint>)? = null,
        markAllSeries: Boolean = false,
        xValue: ((Double) -> String)? = null,
        onPick: ((Double) -> Unit)? = null,
    ) {
        val all = series.flatMap { it.points }
        if (all.isEmpty()) return
        val box = parent.el("div", "chart")
        box.el("div", "chart-title", title)
        val canvas = box.el("canvas", "chart-canvas") as HTMLCanvasElement
        val xMin = minOf(all.minOf { it.first }, xTicks.minOrNull() ?: Double.MAX_VALUE)
        val xMax = maxOf(all.maxOf { it.first }, xTicks.maxOrNull() ?: -Double.MAX_VALUE).let { if (it > xMin) it else xMin + 1 }
        val yTicks = niceTicks(
            minOf(0.0, all.minOf { it.second }, yBand?.start ?: 0.0),
            maxOf(0.0, all.maxOf { it.second }, yBand?.endInclusive ?: 0.0),
        )
        val yMin = yTicks.first()
        val yMax = yTicks.last()
        var reading: Double? = null
        val plot = DoubleArray(2)

        fun draw() {
            val width = (box.clientWidth.takeIf { it > 0 } ?: 340).toDouble()
            val height = width / 1.6
            val ratio = window.devicePixelRatio
            canvas.width = (width * ratio).toInt()
            canvas.height = (height * ratio).toInt()
            canvas.style.width = "${width}px"
            canvas.style.height = "${height}px"
            val ctx = canvas.getContext("2d") as CanvasRenderingContext2D
            ctx.scale(ratio, ratio)
            val ink = css("--text")
            val muted = css("--muted")
            val grid = css("--line")
            val shade = css("--fill-strong")
            val plate = css("--surface")
            val labelFont = "10px -apple-system, sans-serif"
            ctx.font = labelFont
            val left = yTicks.maxOf { ctx.measureText(yLabel(it)).width } + 8
            val top = 6.0
            val bottom = if (xValue != null) 22.0 else 16.0
            val right = 12.0
            val w = width - left - right
            val h = height - top - bottom
            plot[0] = left; plot[1] = w
            fun x(v: Double) = left + (v - xMin) / (xMax - xMin) * w
            fun y(v: Double) = top + (yMax - v) / (yMax - yMin) * h
            fun clampY(v: Double) = v.coerceIn(yMin, yMax)
            val fingerX = reading

            ctx.fillStyle = shade
            xBands.forEach { b ->
                val l = x(b.start.coerceIn(xMin, xMax))
                val r = x(b.endInclusive.coerceIn(xMin, xMax))
                if (r > l) ctx.fillRect(l, top, r - l, h)
            }
            yBand?.let { b -> ctx.fillRect(left, y(b.endInclusive), w, y(b.start) - y(b.endInclusive)) }
            ctx.textBaseline = "middle".asDynamic()
            ctx.textAlign = "right".asDynamic()
            yTicks.forEach { t ->
                ctx.strokeStyle = if (t == 0.0) ink else grid
                ctx.lineWidth = if (t == 0.0) 1.5 else 1.0
                ctx.beginPath(); ctx.moveTo(left, y(t)); ctx.lineTo(left + w, y(t)); ctx.stroke()
                ctx.fillStyle = muted
                ctx.fillText(yLabel(t), left - 4, y(t))
            }
            ctx.textBaseline = "top".asDynamic()
            ctx.textAlign = "center".asDynamic()
            xTicks.forEach { t ->
                ctx.strokeStyle = grid
                ctx.lineWidth = 1.0
                ctx.beginPath(); ctx.moveTo(x(t), top); ctx.lineTo(x(t), top + h); ctx.stroke()
                ctx.fillStyle = muted
                ctx.fillText(xLabel(t), x(t), top + h + 3)
            }
            if (fillBetween != null && series.size >= 2 && series[0].points.isNotEmpty() && series[1].points.isNotEmpty()) {
                ctx.beginPath()
                series[1].points.forEachIndexed { i, (px, py) -> if (i == 0) ctx.moveTo(x(px), y(py)) else ctx.lineTo(x(px), y(py)) }
                series[0].points.asReversed().forEach { (px, py) -> ctx.lineTo(x(px), y(py)) }
                ctx.closePath()
                ctx.globalAlpha = 0.3
                ctx.fillStyle = fillBetween
                ctx.fill()
                ctx.globalAlpha = 1.0
            }
            listOfNotNull(markerX, fingerX).filter { it in xMin..xMax }.forEach { m ->
                ctx.globalAlpha = if (fingerX != null && m != fingerX) 0.35 else 1.0
                ctx.strokeStyle = ink
                ctx.lineWidth = 1.5
                ctx.setLineDash(arrayOf(5.0, 4.0))
                ctx.beginPath(); ctx.moveTo(x(m), top); ctx.lineTo(x(m), top + h); ctx.stroke()
                ctx.setLineDash(arrayOf())
                ctx.globalAlpha = 1.0
            }
            // The x being read (or the marker's) on a chip over the axis labels, right under its line.
            if (xValue != null) (fingerX ?: markerX)?.takeIf { it in xMin..xMax }?.let { m ->
                ctx.font = "bold 11px -apple-system, sans-serif"
                val text = xValue(m)
                val cw = ctx.measureText(text).width + 12
                val ch = 17.0
                val cl = (x(m) - cw / 2).coerceIn(0.0, max(0.0, width - cw))
                val ct = top + h + 2
                ctx.fillStyle = ink
                ctx.beginPath(); roundRect(ctx, cl, ct, cw, ch, ch / 2); ctx.fill()
                ctx.fillStyle = plate
                ctx.textBaseline = "middle".asDynamic()
                ctx.fillText(text, cl + cw / 2, ct + ch / 2 + 0.5)
            }
            ctx.lineWidth = 2.0
            ctx.lineJoin = "round".asDynamic()
            series.forEach { s ->
                ctx.strokeStyle = s.color
                ctx.beginPath()
                s.points.forEachIndexed { i, (px, py) -> if (i == 0) ctx.moveTo(x(px), y(py)) else ctx.lineTo(x(px), y(py)) }
                ctx.stroke()
            }
            val read = fingerX?.let { fx ->
                readout?.invoke(fx) ?: series.mapIndexedNotNull { i, s ->
                    s.points.valueAt(fx)?.let { v ->
                        ChartPoint(
                            fx, v, s.color,
                            if (i == 0 || markAllSeries) listOf(yLabel(v) to s.color) else null,
                            if (i == 0 && !markAllSeries) xLabel(fx) else null,
                        )
                    }
                }
            }
            val marked = if (markAllSeries && markerX != null) series.mapNotNull { s ->
                s.points.valueAt(markerX)?.let { v -> ChartPoint(markerX, v, s.color, yLabel(v)) }
            } else emptyList()
            val fixed = (points + marked).filter { it.x in xMin..xMax && it.y.isFinite() }
            val shown = read ?: fixed
            if (read != null) fixed.forEach { p ->
                ctx.globalAlpha = 0.35
                ctx.fillStyle = p.color
                ctx.beginPath(); ctx.arc(x(p.x), y(clampY(p.y)), 5.0, 0.0, 2 * PI); ctx.fill()
                ctx.globalAlpha = 1.0
            }
            shown.forEach { p ->
                ctx.fillStyle = plate
                ctx.beginPath(); ctx.arc(x(p.x), y(clampY(p.y)), 7.0, 0.0, 2 * PI); ctx.fill()
                ctx.fillStyle = p.color
                ctx.beginPath(); ctx.arc(x(p.x), y(clampY(p.y)), 5.0, 0.0, 2 * PI); ctx.fill()
            }
            callouts(ctx, shown.filter { it.title != null }, ::x, { y(clampY(it)) }, left, top, w, h, ink, plate)
        }

        // Reading: drag or tap reads; a tap on a shown reading clears it; holding still on it picks its x.
        var downX = 0.0
        var downY = 0.0
        var moved = false
        var shownAtDown: Double? = null
        var hold: Int? = null
        var down = false
        fun xAt(clientX: Double): Double {
            val r = canvas.getBoundingClientRect()
            return xMin + ((clientX - r.left - plot[0]) / plot[1]).coerceIn(0.0, 1.0) * (xMax - xMin)
        }
        canvas.addEventListener("pointerdown", { e: Event ->
            val ev = e.asDynamic()
            down = true
            downX = (ev.clientX as Number).toDouble()
            downY = (ev.clientY as Number).toDouble()
            moved = false
            shownAtDown = reading
            hold?.let { window.clearTimeout(it) }
            if (onPick != null) hold = window.setTimeout({
                hold = null
                if (!moved && down) {
                    val at = reading?.takeIf { abs(xAt(downX) - it) <= (xMax - xMin) * 0.06 }
                    if (at != null) { reading = null; draw(); onPick(at) } else { reading = xAt(downX); draw() }
                    down = false
                }
            }, 500)
        })
        canvas.addEventListener("pointermove", { e: Event ->
            if (!down) return@addEventListener
            val ev = e.asDynamic()
            val dx = (ev.clientX as Number).toDouble() - downX
            val dy = (ev.clientY as Number).toDouble() - downY
            if (!moved && (abs(dx) > 6 || abs(dy) > 6)) {
                // A mostly vertical move scrolls the page instead.
                if (abs(dy) > abs(dx)) { down = false; hold?.let { window.clearTimeout(it) }; return@addEventListener }
                moved = true
                hold?.let { window.clearTimeout(it) }
                canvas.setPointerCapture(ev.pointerId)
            }
            if (moved) { reading = xAt((ev.clientX as Number).toDouble()); draw() }
        })
        canvas.addEventListener("pointerup", { _: Event ->
            hold?.let { window.clearTimeout(it) }
            if (down && !moved) { reading = if (shownAtDown != null) null else xAt(downX); draw() }
            down = false
        })
        canvas.addEventListener("pointercancel", { _: Event -> down = false; hold?.let { window.clearTimeout(it) } })
        // Horizontal drags read the chart; vertical ones still scroll the page.
        canvas.style.setProperty("touch-action", "pan-y")
        draw()

        val named = series.filter { it.label.isNotEmpty() }
        if (named.isNotEmpty() || (xBandLabel != null && xBands.isNotEmpty())) box.el("div", "chart-legend") {
            named.forEach { s ->
                el("span", "chart-key") {
                    el("span", "chart-dot").style.background = s.color
                    el("span", null, s.label)
                }
            }
            if (xBandLabel != null && xBands.isNotEmpty()) el("span", "chart-key") {
                el("span", "chart-dot band")
                el("span", null, xBandLabel)
            }
        }
    }

    private fun roundRect(ctx: CanvasRenderingContext2D, x: Double, y: Double, w: Double, h: Double, r: Double) {
        ctx.moveTo(x + r, y)
        ctx.arcTo(x + w, y, x + w, y + h, r)
        ctx.arcTo(x + w, y + h, x, y + h, r)
        ctx.arcTo(x, y + h, x, y, r)
        ctx.arcTo(x, y, x + w, y, r)
        ctx.closePath()
    }

    /**
     * Callouts as on Android: one beside its point toward the roomier side, above it when there is space; several
     * level with their points on either side of the line like a checkerboard, moved down only when both are taken.
     */
    private fun callouts(
        ctx: CanvasRenderingContext2D, titled: List<ChartPoint>, x: (Double) -> Double, y: (Double) -> Double,
        left: Double, top: Double, w: Double, h: Double, ink: String, plate: String,
    ) {
        if (titled.isEmpty()) return
        val pad = 6.0
        val gap = 12.0
        val space = 3.0
        val titleFont = "bold 13px -apple-system, sans-serif"
        val subFont = "11px -apple-system, sans-serif"
        class Box(val p: ChartPoint) {
            val cx = x(p.x)
            val cy = y(p.y)
            val tw = run { ctx.font = titleFont; p.title!!.sumOf { ctx.measureText(it.first).width } }
            val sw = p.subtitle?.let { ctx.font = subFont; ctx.measureText(it).width } ?: 0.0
            val bw = max(tw, sw) + 2 * pad
            val bh = 16.0 + (if (p.subtitle != null) 14.0 else 0.0) + pad
            var top = 0.0
            var x = 0.0
        }
        val boxes = titled.map { Box(it) }.sortedBy { it.cy }
        val bw = boxes.maxOf { it.bw }
        val cx = boxes.first().cx
        val right = cx + gap
        val leftSide = cx - gap - bw
        val rightFits = right + bw <= left + w
        val leftFits = leftSide >= left
        if (boxes.size == 1) {
            val b = boxes.first()
            b.x = (if (rightFits) right else leftSide).coerceIn(left, max(left, left + w - b.bw))
            b.top = (if (b.cy - gap - b.bh >= top) b.cy - gap - b.bh else b.cy + gap).coerceIn(top, max(top, top + h - b.bh))
        } else {
            val sides = listOfNotNull(right.takeIf { rightFits }, leftSide.takeIf { leftFits }).ifEmpty { listOf(left) }
            val bottom = DoubleArray(sides.size) { top - space }
            boxes.forEach { b ->
                val want = (b.cy - b.bh / 2).coerceIn(top, max(top, top + h - b.bh))
                val free = sides.indices.firstOrNull { bottom[it] + space <= want }
                val i = free ?: sides.indices.minBy { bottom[it] }
                b.x = sides[i]
                b.top = max(want, bottom[i] + space)
                bottom[i] = b.top + b.bh
            }
            sides.forEach { sx ->
                val col = boxes.filter { it.x == sx }
                val over = (col.maxOfOrNull { it.top + it.bh } ?: 0.0) - (top + h)
                if (over > 0) col.forEach { it.top = max(top, it.top - over) }
            }
        }
        boxes.forEach { b ->
            val w0 = if (boxes.size == 1) b.bw else bw
            ctx.fillStyle = plate
            ctx.beginPath(); roundRect(ctx, b.x, b.top, w0, b.bh, 7.0); ctx.fill()
            ctx.strokeStyle = b.p.color
            ctx.lineWidth = 1.0
            ctx.beginPath(); roundRect(ctx, b.x, b.top, w0, b.bh, 7.0); ctx.stroke()
            ctx.textBaseline = "top".asDynamic()
            ctx.textAlign = "left".asDynamic()
            ctx.font = titleFont
            var tx = b.x + (w0 - b.tw) / 2
            b.p.title!!.forEach { (t, c) ->
                ctx.fillStyle = c
                ctx.fillText(t, tx, b.top + pad / 2 + 1)
                tx += ctx.measureText(t).width
            }
            b.p.subtitle?.let {
                ctx.font = subFont
                ctx.fillStyle = ink
                ctx.textAlign = "center".asDynamic()
                ctx.fillText(it, b.x + w0 / 2, b.top + pad / 2 + 17)
            }
        }
    }
}
