package pl.ballistics.web

import pl.ballistics.core.*
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import pl.ballistics.core.DiopterGeometry
import pl.ballistics.core.FaceShot
import pl.ballistics.core.IssfTarget
import pl.ballistics.core.Mark
import pl.ballistics.core.Reticle
import pl.ballistics.core.SightType
import pl.ballistics.core.Weight
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The Target tab's sight pictures on a canvas, drawn from the same shared geometry as the Android app's
 * (TargetFace.kt, TargetScreen.kt): the view through a diopter, and a red dot's or holographic sight's window.
 */
object SightPicture {

    /** The Android app's scope colours (ScopeColors.kt), light and dim at night. */
    private class Colors(
        val lensCenter: String, val lensEdge: String, val rim: String, val lit: String, val paper: String,
        val screen: String, val black: String, val tunnel: String, val hold: String, val pole: String, val ink: String,
        /** A scope's trajectory dots, and the moving target's lead dot with its text and plate. */
        val trace: String, val moving: String, val movingText: String, val plate: String, val flag: String,
    )

    private val light = Colors(
        lensCenter = "#F4F6F2", lensEdge = "#C9D2C9", rim = "#263238", lit = "#FF1F1F", paper = "#FFFFFF",
        screen = "#C9CCC6", black = "#151515", tunnel = "#3A4046", hold = "#1E88E5", pole = "#37474F", ink = "#111111",
        trace = "#E53935", moving = "#1E88E5", movingText = "#1565C0", plate = "rgba(255,255,255,0.6)", flag = "#2E7D32",
    )
    private val dark = Colors(
        lensCenter = "#2A2F2B", lensEdge = "#141715", rim = "#050606", lit = "#D93B30", paper = "#8C8A82",
        screen = "#4C504B", black = "#0E0F0E", tunnel = "#050606", hold = "#4F9BE8", pole = "#7D8A86", ink = "#9AA49C",
        trace = "#E5534B", moving = "#4F9BE8", movingText = "#86BDF2", plate = "rgba(0,0,0,0.5)", flag = "#5AAE62",
    )

    private fun colors(): Colors {
        val theme = document.documentElement?.getAttribute("data-theme")
        val night = theme == "dark" || theme == null && window.matchMedia("(prefers-color-scheme: dark)").matches
        return if (night) dark else light
    }

    /** A canvas [aspect] (height / width) of [parent]'s width, sharp on the screen; [draw] gets its size in CSS pixels. */
    private fun canvas(parent: HTMLElement, aspect: Double, draw: CanvasRenderingContext2D.(Double, Double) -> Unit): HTMLCanvasElement {
        val c = parent.el("canvas", "sight-canvas") as HTMLCanvasElement
        val width = (parent.clientWidth.takeIf { it > 0 } ?: 340).toDouble() - 20
        val height = width * aspect
        val ratio = window.devicePixelRatio
        c.width = (width * ratio).toInt()
        c.height = (height * ratio).toInt()
        c.style.width = "${width}px"
        c.style.height = "${height}px"
        val ctx = c.getContext("2d") as CanvasRenderingContext2D
        ctx.scale(ratio, ratio)
        ctx.draw(width, height)
        return c
    }

    private fun CanvasRenderingContext2D.circle(x: Double, y: Double, r: Double) {
        beginPath()
        arc(x, y, max(r, 0.0), 0.0, 2 * PI)
    }

    private fun CanvasRenderingContext2D.roundRect(x: Double, y: Double, w: Double, h: Double, r: Double) {
        beginPath()
        moveTo(x + r, y)
        arcTo(x + w, y, x + w, y + h, r)
        arcTo(x + w, y + h, x, y + h, r)
        arcTo(x, y + h, x, y, r)
        arcTo(x, y, x + w, y, r)
        closePath()
    }

    /**
     * What the shooter sees through a diopter, to true angular scale from [g] (as on Android): the rear sight's square
     * body, the rear aperture's bright field with a thin smoky rim, the front tunnel, through its bore the grey screen,
     * the white card and the aiming black of [target] at [distanceM], and the ring insert over them.
     * [shot] is where the shot lands with the black centred in the ring and the diopter set as it is (mm on the target).
     * The whole target (screen, card and black) is drawn that far off centre in the ring, which is where to hold it;
     * with [inPeep] the ring stays on the black and the whole front sight sits that far off centre in the rear aperture.
     */
    fun diopter(parent: HTMLElement, target: IssfTarget, g: DiopterGeometry, distanceM: Double, shot: FaceShot?, inPeep: Boolean, flag: WindFlag? = null) =
        canvas(parent, 1.0) { w, h ->
            val k = light // The light theme's colours in the dark theme too (Krzysiek).
            val radius = min(w, h) / 2
            val vx = w / 2
            val vy = h / 2
            val lensR = radius * 0.97
            // Angles to pixels: the rear aperture's field takes the middle of the body with a wide margin round it.
            val px = radius * 0.78 / g.fieldEdgeRad
            val mmRad = 1.0 / (max(distanceM, 1.0) * 1000)
            fun offX(mm: Double) = mm * mmRad * px
            val cx = if (inPeep && shot != null) vx + offX(shot.rightMm) else vx
            val cy = if (inPeep && shot != null) vy - offX(shot.upMm) else vy

            // The body: sharp outer edge; only the round window in it is soft.
            fillStyle = k.rim
            roundRect(0.0, 0.0, w, h, 12.0)
            fill()
            save()
            circle(vx, vy, lensR)
            clip()
            fillStyle = k.tunnel
            fillRect(0.0, 0.0, w, h)
            val edge = g.fieldEdgeRad * px
            val field = createRadialGradient(vx, vy, 0.0, vx, vy, edge)
            field.addColorStop(0.0, k.lensCenter)
            field.addColorStop(0.85, k.lensCenter)
            field.addColorStop(0.95, k.lensEdge)
            field.addColorStop(1.0, k.tunnel)
            fillStyle = field
            circle(vx, vy, edge)
            fill()

            // The tunnel with a black outline, and through its clear bore the target.
            val wall = g.tunnelWallRad * px
            val bore = g.tunnelBoreRad * px
            fillStyle = k.tunnel
            circle(cx, cy, wall)
            fill()
            strokeStyle = k.black
            lineWidth = 1.5
            circle(cx, cy, wall - 0.75)
            stroke()
            save()
            circle(cx, cy, bore)
            clip()
            fillStyle = k.lensCenter
            fillRect(0.0, 0.0, w, h)
            val bx = if (inPeep || shot == null) cx else cx + offX(shot.rightMm)
            val by = if (inPeep || shot == null) cy else cy - offX(shot.upMm)
            val card = target.cardMm * mmRad * px
            val screen = card * SCREEN_TO_CARD
            fillStyle = k.screen
            fillRect(bx - screen / 2, by - screen / 2, screen, screen)
            fillStyle = k.paper
            fillRect(bx - card / 2, by - card / 2, card, card)
            fillStyle = k.black
            circle(bx, by, max(target.blackMm / 2 * mmRad * px, 1.0))
            fill()
            restore()
            // The ring insert, centred in the tunnel.
            val inner = g.ringInnerRad * px
            val outer = g.ringOuterRad * px
            val ring = max(outer - inner, 1.0)
            strokeStyle = k.pole
            lineWidth = ring
            circle(cx, cy, inner + ring / 2)
            stroke()
            restore()

            // The round window is out of focus: a soft blend from the body into the dark.
            val blur = 6.0
            val soft = createRadialGradient(vx, vy, 0.0, vx, vy, lensR + blur)
            soft.addColorStop(0.0, "rgba(0,0,0,0)")
            soft.addColorStop((lensR - blur) / (lensR + blur), "rgba(0,0,0,0)")
            soft.addColorStop(lensR / (lensR + blur), k.rim)
            soft.addColorStop(1.0, "rgba(0,0,0,0)")
            fillStyle = soft
            circle(vx, vy, lensR + blur)
            fill()
            // The flag at 9 o'clock, close beside the tunnel with a steady gap to it, its figures included (Android).
            if (flag != null) {
                save()
                circle(vx, vy, lensR)
                clip()
                windFlag(flag, vx - g.tunnelWallRad * px - 12 - flagReach(flag), vy - 38, k)
                restore()
            }
        }

    /** The share of a holographic sight's window height to its width (a 4:3 window); a red dot's is round. */
    const val HOLO_WINDOW_ASPECT = 0.75

    /**
     * A red dot's or holographic sight's window at [magnification] (a magnifier behind it): the lit [reticle] in red,
     * and the hold for the distance as a blue ring [holdX] right and [holdY] up from the dot, in the reticle's unit.
     * Returns whether the hold falls outside the window.
     */
    fun collimator(parent: HTMLElement, reticle: Reticle, magnification: Double, holdX: Double?, holdY: Double?, label: String?, flag: WindFlag? = null): Boolean {
        val holo = reticle.sight == SightType.HOLOGRAPHIC
        val aspect = if (holo) HOLO_WINDOW_ASPECT else 1.0
        val field = reticle.extent / magnification
        var outside = false
        canvas(parent, aspect) { w, h ->
            val k = colors()
            val vx = w / 2
            val vy = h / 2
            // The window fills the full width (no turrets on a collimator, as on Android).
            val half = w / 2 * 0.96
            val px = half / field
            // The sight's body round the window: a round tube for a red dot, a box for a holo.
            fillStyle = k.rim
            if (holo) roundRect(0.0, 0.0, w, h, 14.0) else circle(vx, vy, w / 2)
            fill()
            save()
            if (holo) roundRect(vx - half, vy - half * aspect, 2 * half, 2 * half * aspect, 18.0) else circle(vx, vy, half)
            clip()
            fillStyle = k.lensCenter
            fillRect(0.0, 0.0, w, h)
            // The hold first, so the lit mark stays on top of it.
            if (holdX != null && holdY != null) {
                val hx = vx + holdX * px
                val hy = vy - holdY * px
                outside = abs(holdX) > field || abs(holdY) > field * aspect
                strokeStyle = k.hold
                lineWidth = 2.0
                circle(hx, hy, 7.0)
                stroke()
                if (label != null) {
                    fillStyle = k.hold
                    font = "600 13px -apple-system, sans-serif"
                    fillText(label, hx + 11, hy + 4)
                }
            }
            strokeStyle = k.lit
            fillStyle = k.lit
            lineCap = "round".asDynamic()
            val minLine = 1.0
            for (m in reticle.marks) when (m) {
                is Mark.Line -> {
                    lineWidth = m.width?.let { max(it * px, minLine) } ?: when (m.weight) {
                        Weight.FINE -> 1.0
                        Weight.MEDIUM -> 2.0
                        Weight.HEAVY -> 4.0
                    }
                    beginPath()
                    moveTo(vx + m.x1 * px, vy - m.y1 * px)
                    lineTo(vx + m.x2 * px, vy - m.y2 * px)
                    stroke()
                }
                is Mark.Dot -> {
                    circle(vx + m.x * px, vy - m.y * px, max(m.r * px, minLine))
                    fill()
                }
                is Mark.Ring -> {
                    lineWidth = max(m.width * px, minLine)
                    circle(vx + m.x * px, vy - m.y * px, m.r * px)
                    stroke()
                }
                is Mark.Label -> {
                    font = "12px -apple-system, sans-serif"
                    fillText(m.text, vx + m.x * px - 4, vy - m.y * px + 4)
                }
            }
            // The flag in the upper left of the window, as in a scope (Android's ReticleView).
            if (flag != null) windFlag(flag, vx - half * 0.70, vy - half * 0.56, k)
            restore()
        }
        return outside
    }

    /** A trajectory dot on a scope's reticle, [x] right and [y] up in the reticle's unit; [rangeM] labels it. */
    class Hold(val rangeM: Double, val x: Double, val y: Double)

    /**
     * A scope's view at true scale, as on Android (TargetScreen.ReticleView): the round lens [field] wide each side of
     * the centre (in the reticle's unit, so it follows the magnification), the [reticle] in ink with its crosshair arms
     * run on to the edge, a red dot per table distance where the bullet goes ([holds], every 100 m labelled), the
     * [aim] ringed, and a moving target's [lead] in blue with its [leadText] on a plate beside it.
     */
    /** The wind for the flag: [fromRad] as in core Wind (0 from the target, π/2 from the right); [range] the forecast's. */
    class WindFlag(val speedMps: Double, val fromRad: Double, val label: String, val range: String?)

    fun scope(parent: HTMLElement, reticle: Reticle, field: Double, holds: List<Hold>, aim: Hold?, lead: Hold?, leadText: String?, flag: WindFlag?) {
        canvas(parent, 1.0) { w, h ->
            val k = colors()
            val r = min(w, h) / 2 - 3
            val cx = w / 2
            val cy = h / 2
            val px = r / field
            fun x(v: Double) = cx + v * px
            fun y(v: Double) = cy - v * px
            save()
            circle(cx, cy, r)
            clip()
            val g = createRadialGradient(cx, cy, 0.0, cx, cy, r)
            g.addColorStop(0.0, k.lensCenter)
            g.addColorStop(1.0, k.lensEdge)
            fillStyle = g
            fillRect(0.0, 0.0, w, h)
            // Crosshair arms drawn to the reticle's outer part run on to the edge of the field, as in the scope.
            val edge = max(field, reticle.extent) * 1.5
            fun reach(v: Double) = if (abs(v) >= reticle.extent * 0.8) (if (v < 0) -1 else 1) * max(abs(v), edge) else v
            strokeStyle = k.ink
            fillStyle = k.ink
            for (m in reticle.marks) when (m) {
                is Mark.Line -> {
                    val l = when {
                        m.x1 == 0.0 && m.x2 == 0.0 -> m.copy(y1 = reach(m.y1), y2 = reach(m.y2))
                        m.y1 == 0.0 && m.y2 == 0.0 -> m.copy(x1 = reach(m.x1), x2 = reach(m.x2))
                        else -> m
                    }
                    lineWidth = m.width?.let { max(it * px, 2.0) } ?: when (m.weight) {
                        Weight.FINE -> 1.2
                        Weight.MEDIUM -> 2.0
                        Weight.HEAVY -> 5.0
                    }
                    lineCap = (if (m.width != null) "round" else "butt").asDynamic()
                    beginPath()
                    moveTo(x(l.x1), y(l.y1))
                    lineTo(x(l.x2), y(l.y2))
                    stroke()
                }
                is Mark.Dot -> {
                    circle(x(m.x), y(m.y), max(m.r * px, 1.5))
                    fill()
                }
                is Mark.Ring -> {
                    lineWidth = max(m.width * px, 2.0)
                    circle(x(m.x), y(m.y), m.r * px)
                    stroke()
                }
                is Mark.Label -> {
                    font = "10px -apple-system, sans-serif"
                    textAlign = "center".asDynamic()
                    textBaseline = "middle".asDynamic()
                    fillText(m.text, x(m.x), y(m.y))
                }
            }
            // The table's distances: where each one's bullet goes; the figures sit away from the vertical line.
            font = "10px -apple-system, sans-serif"
            textBaseline = "middle".asDynamic()
            for (d in holds) {
                val isAim = d === aim
                fillStyle = k.trace
                circle(x(d.x), y(d.y), if (isAim) 5.0 else 3.0)
                fill()
                if (isAim) {
                    strokeStyle = k.trace
                    lineWidth = 1.5
                    circle(x(d.x), y(d.y), 9.0)
                    stroke()
                } else if (d.rangeM.roundToInt() % 100 == 0) {
                    val t = "${d.rangeM.roundToInt()}"
                    textAlign = (if (d.x < 0) "right".asDynamic() else "left".asDynamic())
                    fillText(t, x(d.x) + if (d.x < 0) -6.0 else 6.0, y(d.y))
                }
            }
            if (lead != null) {
                fillStyle = k.moving
                strokeStyle = k.moving
                circle(x(lead.x), y(lead.y), 5.0)
                fill()
                lineWidth = 1.5
                circle(x(lead.x), y(lead.y), 9.0)
                stroke()
                if (leadText != null) {
                    font = "11px -apple-system, sans-serif"
                    val pad = 4.0
                    val pw = measureText(leadText).width + 2 * pad
                    val ph = 13.0 + 2 * pad
                    val p = Box(x(lead.x), y(lead.y), 0.0, 0.0)
                    // As on Android: right above or below the dot, slid sideways only as far as it takes to stay inside
                    // the lens and clear of the trajectory dots, their figures, the reticle's figures, the wind flag and
                    // the crosshair; of those spots the one nearest the dot.
                    font = "10px -apple-system, sans-serif"
                    val obstacles = holds.flatMap { d ->
                        val dx = x(d.x)
                        val dy = y(d.y)
                        val dot = Box(dx - 5, dy - 5, 10.0, 10.0)
                        if (d === aim || d.rangeM.roundToInt() % 100 != 0) listOf(dot) else {
                            val fw = measureText("${d.rangeM.roundToInt()}").width
                            val fx = if (d.x < 0) dx - 6 - fw else dx + 6
                            listOf(dot, Box(fx, dy - 7, fw, 14.0))
                        }
                    } + Box(p.x - 11, p.y - 11, 22.0, 22.0) +
                        reticle.marks.filterIsInstance<Mark.Label>().map { m ->
                            val lw = measureText(m.text).width
                            Box(x(m.x) - lw / 2, y(m.y) - 7, lw, 14.0)
                        } +
                        listOfNotNull(flag?.let { Box(cx - r * 0.82, cy - r * 0.60, r * 0.67, r * 0.48) }) +
                        Box(cx - 4, cy - r, 8.0, 2 * r) + Box(cx - r, cy - 4, 2 * r, 8.0)
                    val rim = r - 6
                    val gap = 14.0
                    val candidates = listOf(p.y + gap, p.y - gap - ph).flatMap { top ->
                        generateSequence(p.x - pw) { it + 2 }.takeWhile { it <= p.x }.map { left -> Box(left, top, pw, ph) }
                    }.filter { b -> b.corners().all { (qx, qy) -> kotlin.math.hypot(qx - cx, qy - cy) <= rim } }
                    val best = candidates.minByOrNull { b ->
                        val grown = Box(b.x - 2, b.y - 2, b.w + 4, b.h + 4)
                        obstacles.count { it.overlaps(grown) } * 10_000.0 + kotlin.math.hypot(b.x + pw / 2 - p.x, b.y + ph / 2 - p.y)
                    } ?: Box((p.x - pw / 2).coerceIn(cx - rim, cx + rim - pw), p.y + gap, pw, ph)
                    fillStyle = k.plate
                    roundRect(best.x, best.y, pw, ph, 4.0)
                    fill()
                    font = "11px -apple-system, sans-serif"
                    fillStyle = k.movingText
                    textAlign = "left".asDynamic()
                    fillText(leadText, best.x + pad, best.y + ph / 2)
                }
            }
            // Upper left of the lens, clear of most reticle marks (Settings on Android can hide it).
            if (flag != null) windFlag(flag, cx - r * 0.70, cy - r * 0.56, k)
            restore()
            strokeStyle = k.rim
            lineWidth = 4.0
            circle(cx, cy, r)
            stroke()
        }
    }

    private class Box(val x: Double, val y: Double, val w: Double, val h: Double) {
        fun overlaps(o: Box) = x < o.x + o.w && o.x < x + w && y < o.y + o.h && o.y < y + h
        fun corners() = listOf(x to y, x + w to y, x to y + h, x + w to y + h)
    }

    /** How far a flag stands out from the pole, degrees from hanging, by Beaufort force (0–6), as on Android. */
    private fun flagAngle(mps: Double): Double = when {
        mps < 0.3 -> 0.0
        mps < 1.6 -> 10.0
        mps < 3.4 -> 30.0
        mps < 5.5 -> 45.0
        mps < 8.0 -> 60.0
        mps < 10.8 -> 80.0
        else -> 90.0
    }

    /**
     * Android's wind flag (TargetScreen.windFlag): a green flag on a pole whose top is at ([tx], [ty]), flying downwind
     * at the Beaufort angle (shorter in a head or tail wind, fluttering past force 6), the speed and the forecast's
     * range right of the pole, and a small dial seen from above with the shooter at the bottom.
     */
    /** How far [windFlag] reaches right of its pole: the cloth if it flies right, then the figures or the dial (Android). */
    private fun CanvasRenderingContext2D.flagReach(f: WindFlag): Double {
        val a = max(flagAngle(f.speedMps), 8.0) * PI / 180
        val side = -kotlin.math.sign(kotlin.math.sin(f.fromRad)).let { if (it == 0.0) -1.0 else it }
        val cross = max(abs(kotlin.math.sin(f.fromRad)), 0.25)
        val dx = side * kotlin.math.sin(a) * cross * 38.0 * 0.7
        font = "bold 11px -apple-system, sans-serif"
        val big = measureText(f.label).width
        font = "10px -apple-system, sans-serif"
        val small = f.range?.let { measureText(it).width } ?: 0.0
        val dial = if (f.speedMps >= 0.3) 22.0 else 0.0
        return 5 + max(dx, 0.0) + maxOf(big, small, dial)
    }

    private fun CanvasRenderingContext2D.windFlag(f: WindFlag, tx: Double, ty: Double, k: Colors) {
        val pole = 46.0
        val h = 22.0 * 0.7
        val len = 38.0 * 0.7
        val a = max(flagAngle(f.speedMps), 8.0) * PI / 180
        val side = -kotlin.math.sign(kotlin.math.sin(f.fromRad)).let { if (it == 0.0) -1.0 else it }
        val cross = max(abs(kotlin.math.sin(f.fromRad)), 0.25)
        val dx = side * kotlin.math.sin(a) * cross * len
        val dy = kotlin.math.cos(a) * len
        val wave = if (flagAngle(f.speedMps) >= 30) 2.0 else 0.0
        strokeStyle = k.pole
        lineWidth = 2.0
        beginPath(); moveTo(tx, ty); lineTo(tx, ty + pole); stroke()
        fillStyle = k.flag
        beginPath()
        moveTo(tx, ty)
        lineTo(tx + dx / 2, ty + dy / 2 - wave)
        lineTo(tx + dx, ty + dy)
        lineTo(tx + dx, ty + h + dy)
        lineTo(tx + dx / 2, ty + h + dy / 2 - wave)
        lineTo(tx, ty + h)
        closePath()
        fill()
        strokeStyle = k.flag
        if (flagAngle(f.speedMps) >= 90) {
            lineWidth = 1.5
            val ex = tx + dx + side * 5
            val ey = ty + h / 2
            beginPath(); moveTo(ex, ey - 4); lineTo(ex, ey + 4); stroke()
            beginPath(); moveTo(ex + side * 4, ey - 6); lineTo(ex + side * 4, ey + 6); stroke()
        }
        val left = tx + 5 + max(dx, 0.0)
        textAlign = "left".asDynamic()
        textBaseline = "top".asDynamic()
        font = "bold 11px -apple-system, sans-serif"
        fillText(f.label, left, ty + h)
        var below = ty + h + 14
        if (f.range != null) {
            font = "10px -apple-system, sans-serif"
            fillText(f.range, left, below)
            below += 13
        }
        if (f.speedMps >= 0.3) {
            val rr = 11.0
            val ccx = left + rr
            val ccy = below + 4 + rr
            lineWidth = 1.2
            circle(ccx, ccy, rr)
            stroke()
            fillStyle = k.pole
            beginPath(); moveTo(ccx - 3, ccy + rr); lineTo(ccx + 3, ccy + rr); lineTo(ccx, ccy + rr - 5); closePath(); fill()
            val to = f.fromRad + PI
            val bx = kotlin.math.sin(to) * rr * 0.8
            val by = -kotlin.math.cos(to) * rr * 0.8
            lineWidth = 2.0
            beginPath(); moveTo(ccx - bx, ccy - by); lineTo(ccx + bx, ccy + by); stroke()
            val ang = kotlin.math.atan2(2 * by, 2 * bx)
            for (da in listOf(2.6, -2.6)) {
                beginPath(); moveTo(ccx + bx, ccy + by)
                lineTo(ccx + bx + kotlin.math.cos(ang + da) * 5, ccy + by + kotlin.math.sin(ang + da) * 5); stroke()
            }
        }
        textBaseline = "middle".asDynamic()
    }

    /** The grey screen behind the card, about 1.6 times its side (Krzysiek's picture of a match range). */
    /** One wind hold on a bracket picture: its place ([x]), its label and whether it is the strong wind's. */
    class BracketHold(val x: Double, val hold: String, val strong: Boolean)

    private const val BRACKET_LIGHT = "#1E88E5"
    private const val BRACKET_STRONG = "#E53935"
    private const val BRACKET_SPREAD = "rgba(240,138,36,0.3)"

    /** A canvas of [parent]'s width and [height] CSS pixels. */
    private fun strip(parent: HTMLElement, height: Double, draw: CanvasRenderingContext2D.(Double, Double) -> Unit) {
        val c = parent.el("canvas", "sight-canvas") as HTMLCanvasElement
        val width = (parent.clientWidth.takeIf { it > 0 } ?: 340).toDouble() - 20
        val ratio = window.devicePixelRatio
        c.width = (width * ratio).toInt()
        c.height = (height * ratio).toInt()
        c.style.width = "${width}px"
        c.style.height = "${height}px"
        val ctx = c.getContext("2d") as CanvasRenderingContext2D
        ctx.scale(ratio, ratio)
        ctx.draw(width, height)
    }

    /** Hold labels above a bracket picture at [top]: the left one ends at its mark, the right one starts there. */
    private fun CanvasRenderingContext2D.holdLabels(holds: List<BracketHold>, at: (Double) -> Double, w: Double, top: Double) {
        val sorted = holds.sortedBy { it.x }
        font = "bold 15px -apple-system, sans-serif"
        textAlign = "left".asDynamic()
        textBaseline = "bottom".asDynamic()
        sorted.forEachIndexed { i, h ->
            val x = at(h.x)
            val tw = measureText(h.hold).width
            val left = when {
                sorted.size == 1 -> x - tw / 2
                i == 0 -> x - tw - 2
                else -> x + 2
            }.coerceIn(0.0, max(0.0, w - tw))
            fillStyle = if (h.strong) BRACKET_STRONG else BRACKET_LIGHT
            fillText(h.hold, left, top - 4)
        }
    }

    /**
     * The wind bracket as a zoomed horizontal slice of [reticle] (Android's WindBracketView): the holds for the lightest
     * and the strongest wind on the horizontal stem, in reticle units, with the spread between them shaded. With no
     * windage marks (a diopter's clicks, a red dot or holo) a fine line marks the centre instead. At least [minWidth]
     * units across (1.5 mrad when null).
     */
    fun bracket(parent: HTMLElement, reticle: Reticle?, holds: List<BracketHold>, minWidth: Double? = null) =
        strip(parent, 144.0) { w, h ->
            val k = colors()
            val top = 24.0
            val stripH = h - top
            val pad = 12.0
            val mrad = if (reticle != null) 0.001 / reticle.unit.radians else 1.0
            var a = min(holds.minOfOrNull { it.x } ?: 0.0, 0.0)
            var b = max(holds.maxOfOrNull { it.x } ?: 0.0, 0.0)
            val margin = max((b - a) * 0.2, if (minWidth != null) minWidth / 5 else 0.3 * mrad)
            a -= margin; b += margin
            val least = minWidth ?: (1.5 * mrad)
            if (b - a < least) { val grow = (least - (b - a)) / 2; a -= grow; b += grow }
            val px = (w - 2 * pad) / (b - a)
            fun sx(v: Double) = pad + (v - a) * px
            val cy = top + stripH * 0.45
            fun sy(v: Double) = cy - v * px

            fillStyle = k.lensCenter
            roundRect(0.0, top, w, stripH, 14.0)
            fill()
            save()
            roundRect(0.0, top, w, stripH, 14.0)
            clip()
            if (holds.size == 2) {
                val l = sx(min(holds[0].x, holds[1].x))
                val r = sx(max(holds[0].x, holds[1].x))
                fillStyle = BRACKET_SPREAD
                fillRect(l, cy - 28, r - l, 56.0)
            }
            val marks = if (reticle == null || reticle.sight.collimator) emptyList() else reticle.marks
            strokeStyle = k.ink
            fillStyle = k.ink
            if (marks.isEmpty()) {
                lineWidth = 1.5
                beginPath(); moveTo(sx(0.0), top); lineTo(sx(0.0), h - 26); stroke()
            }
            for (m in marks) when (m) {
                is Mark.Line -> {
                    lineWidth = when (m.weight) {
                        Weight.FINE -> 1.5
                        Weight.MEDIUM -> 2.5
                        Weight.HEAVY -> 6.0
                    }
                    lineCap = "butt".asDynamic()
                    beginPath(); moveTo(sx(m.x1), sy(m.y1)); lineTo(sx(m.x2), sy(m.y2)); stroke()
                }
                is Mark.Dot -> { circle(sx(m.x), sy(m.y), max(m.r * px, 2.0)); fill() }
                is Mark.Ring -> { lineWidth = max(m.width * px, 1.5); circle(sx(m.x), sy(m.y), m.r * px); stroke() }
                is Mark.Label -> {
                    font = "11px -apple-system, sans-serif"
                    textAlign = "center".asDynamic()
                    textBaseline = "middle".asDynamic()
                    fillText(m.text, sx(m.x), sy(m.y))
                }
            }
            // Scale numbers along the bottom, so the zoom reads on any reticle.
            val step = listOf(0.1, 0.2, 0.25, 0.5, 1.0, 2.0, 2.5, 5.0, 10.0, 20.0, 50.0).firstOrNull { (b - a) / it <= 6 } ?: 100.0
            font = "11px -apple-system, sans-serif"
            textAlign = "center".asDynamic()
            textBaseline = "middle".asDynamic()
            globalAlpha = 0.7
            var v = kotlin.math.ceil(a / step) * step
            while (v <= b + 1e-9) {
                if (abs(v) > 1e-9) fillText(number(abs(v)), sx(v), h - 12)
                v += step
            }
            globalAlpha = 1.0
            for (hd in holds) {
                val c = if (hd.strong) BRACKET_STRONG else BRACKET_LIGHT
                strokeStyle = c
                fillStyle = c
                lineWidth = 2.5
                beginPath(); moveTo(sx(hd.x), cy - 28); lineTo(sx(hd.x), cy + 28); stroke()
                circle(sx(hd.x), cy, 5.0); fill()
            }
            restore()
            holdLabels(holds, ::sx, w, top)
        }

    private fun number(v: Double): String {
        val d = (0..2).firstOrNull { d -> val k = 10.0.pow(d); abs(v * k - kotlin.math.round(v * k)) < 1e-6 } ?: 2
        return fmt(v, d)
    }

    /**
     * The wind bracket through a diopter (Android's DiopterBracketView): the whole front tunnel across the width, and
     * the black where it is held in the ring for each wind ([holds] in radians, right positive) as a coloured outline;
     * [showBlack] adds the black centred. The view zooms out when a held black would fall past the tunnel. When only
     * one is shown it is drawn as the solid black.
     */
    fun diopterBracket(parent: HTMLElement, target: IssfTarget, g: DiopterGeometry, distanceM: Double, holds: List<BracketHold>, showBlack: Boolean){
        strip(parent, ((parent.clientWidth.takeIf { it > 0 } ?: 340) - 20) / 0.92) { w, h ->
            val k = light
            val half = w / 2
            val top = h - w
            val vx = half
            val vy = top + half
            val blackRad = target.blackMm / 2 / (max(distanceM, 1.0) * 1000)
            val reach = holds.maxOfOrNull { abs(it.x) + blackRad } ?: 0.0
            val px = min(half / g.tunnelWallRad, (half - 4) / max(reach, 1e-9))
            val r = g.tunnelWallRad * px
                        fun at(x: Double) = vx + x * px
            val mmRad = 1.0 / (max(distanceM, 1.0) * 1000)
            val count = (if (showBlack) 1 else 0) + holds.size
            if (r < half - 1) {
                fillStyle = k.lensCenter
                roundRect(0.0, top, w, w, 14.0)
                fill()
            }
            fillStyle = k.tunnel
            circle(vx, vy, r); fill()
            strokeStyle = k.black
            lineWidth = 1.5
            circle(vx, vy, r - 0.75); stroke()
            save()
            circle(vx, vy, g.tunnelBoreRad * px)
            clip()
            fillStyle = k.lensCenter
            fillRect(0.0, 0.0, w, h)
            val screen = target.cardMm * SCREEN_TO_CARD * mmRad * px
            val card = target.cardMm * mmRad * px
            fillStyle = k.screen
            fillRect(vx - screen / 2, vy - screen / 2, screen, screen)
            fillStyle = k.paper
            fillRect(vx - card / 2, vy - card / 2, card, card)
            fillStyle = k.black
            if (showBlack) { circle(vx, vy, blackRad * px); fill() }
            if (count == 1) holds.forEach { circle(at(it.x), vy, blackRad * px); fill() }
            val inner = g.ringInnerRad * px
            val outer = g.ringOuterRad * px
            strokeStyle = k.pole
            lineWidth = max(outer - inner, 1.0)
            circle(vx, vy, (inner + outer) / 2); stroke()
            restore()
            // Outlines over everything, even past the bore, so the aim point never hides.
            if (count > 1) holds.forEach { hd ->
                val c = if (hd.strong) BRACKET_STRONG else BRACKET_LIGHT
                strokeStyle = c
                fillStyle = c
                lineWidth = 2.5
                circle(at(hd.x), vy, blackRad * px); stroke()
                circle(at(hd.x), vy, 3.0); fill()
            }
            holdLabels(holds, ::at, w, top)
        }
    }

    private const val SCREEN_TO_CARD = 1.6
}
