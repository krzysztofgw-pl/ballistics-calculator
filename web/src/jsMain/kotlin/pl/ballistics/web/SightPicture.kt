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

/**
 * The Target tab's sight pictures on a canvas, drawn from the same shared geometry as the Android app's
 * (TargetFace.kt, TargetScreen.kt): the view through a diopter, and a red dot's or holographic sight's window.
 */
object SightPicture {

    /** The Android app's scope colours (ScopeColors.kt), light and dim at night. */
    private class Colors(
        val lensCenter: String, val lensEdge: String, val rim: String, val lit: String, val paper: String,
        val screen: String, val black: String, val tunnel: String, val hold: String, val pole: String, val ink: String,
    )

    private val light = Colors(
        lensCenter = "#F4F6F2", lensEdge = "#C9D2C9", rim = "#263238", lit = "#FF1F1F", paper = "#FFFFFF",
        screen = "#C9CCC6", black = "#151515", tunnel = "#3A4046", hold = "#1E88E5", pole = "#37474F", ink = "#111111",
    )
    private val dark = Colors(
        lensCenter = "#2A2F2B", lensEdge = "#141715", rim = "#050606", lit = "#D93B30", paper = "#8C8A82",
        screen = "#4C504B", black = "#0E0F0E", tunnel = "#050606", hold = "#4F9BE8", pole = "#7D8A86", ink = "#9AA49C",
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
    fun diopter(parent: HTMLElement, target: IssfTarget, g: DiopterGeometry, distanceM: Double, shot: FaceShot?, inPeep: Boolean) =
        canvas(parent, 1.0) { w, h ->
            val k = colors()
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
        }

    /** The share of a holographic sight's window height to its width (a 4:3 window); a red dot's is round. */
    const val HOLO_WINDOW_ASPECT = 0.75

    /**
     * A red dot's or holographic sight's window at [magnification] (a magnifier behind it): the lit [reticle] in red,
     * and the hold for the distance as a blue ring [holdX] right and [holdY] up from the dot, in the reticle's unit.
     * Returns whether the hold falls outside the window.
     */
    fun collimator(parent: HTMLElement, reticle: Reticle, magnification: Double, holdX: Double?, holdY: Double?, label: String?): Boolean {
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
            fillStyle = k.rim
            roundRect(0.0, 0.0, w, h, 14.0)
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
            restore()
        }
        return outside
    }

    /** The grey screen behind the card, about 1.6 times its side (Krzysiek's picture of a match range). */
    private const val SCREEN_TO_CARD = 1.6
}
