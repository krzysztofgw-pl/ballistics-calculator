package pl.ballistics.web

import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import pl.ballistics.core.OpeningClearance
import pl.ballistics.core.TargetShape
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min

/**
 * The target tools' drawings, as on Android (Dimensioned.kt, TargetTools.drawTarget, OpeningCard.drawOpening): a target
 * or an opening to scale, dimensioned like a technical drawing (sizes left of and under it), with the spread of the
 * shots or the room the bullet has.
 */
object ToolPictures {
    private const val SHOTS = "#43A047"
    private const val ZONE = "#2E9D5B"
    private const val BULLET = "#E53935"

    private fun css(name: String): String =
        window.getComputedStyle(document.documentElement!!).getPropertyValue(name).trim().ifEmpty { "#888" }

    /** The rectangle's place on the canvas: [px] per metre, centre ([cx], [cy]). */
    private class Frame(val left: Double, val top: Double, val w: Double, val h: Double, val px: Double) {
        val cx get() = left + w / 2
        val cy get() = top + h / 2
        fun x(m: Double) = cx + m * px
        fun y(m: Double) = cy - m * px
    }

    /** A canvas of [parent]'s width with room for the dimensions; [draw] gets the rectangle placed to scale. */
    private fun drawing(parent: HTMLElement, widthM: Double, heightM: Double, draw: CanvasRenderingContext2D.(Frame) -> Unit) {
        val c = parent.el("canvas", "sight-canvas") as HTMLCanvasElement
        val width = (parent.clientWidth.takeIf { it > 0 } ?: 340).toDouble() - 20
        val height = width * 0.62
        val ratio = window.devicePixelRatio
        c.width = (width * ratio).toInt()
        c.height = (height * ratio).toInt()
        c.style.width = "${width}px"
        c.style.height = "${height}px"
        val ctx = c.getContext("2d") as CanvasRenderingContext2D
        ctx.scale(ratio, ratio)
        // Left and bottom bands for the dimensions; the rest for the rectangle, centred.
        val dim = 34.0
        val pad = 14.0
        val room = width - dim - 2 * pad
        val roomH = height - dim - 2 * pad
        val px = min(room / widthM, roomH / heightM)
        val w = widthM * px
        val h = heightM * px
        val f = Frame(dim + pad + (room - w) / 2, pad + (roomH - h) / 2, w, h, px)
        ctx.draw(f)
        ctx.dimensions(f, widthM, heightM)
    }

    /** Extension and dimension lines with end bars left of the rectangle (height) and under it (width). */
    private fun CanvasRenderingContext2D.dimensions(f: Frame, widthM: Double, heightM: Double) {
        val ink = css("--muted")
        strokeStyle = ink
        fillStyle = css("--text")
        lineWidth = 1.0
        val lx = f.left - 18
        val by = f.top + f.h + 18
        fun line(x1: Double, y1: Double, x2: Double, y2: Double) { beginPath(); moveTo(x1, y1); lineTo(x2, y2); stroke() }
        line(f.left - 4, f.top, lx - 4, f.top)
        line(f.left - 4, f.top + f.h, lx - 4, f.top + f.h)
        line(lx, f.top, lx, f.top + f.h)
        line(lx - 4, f.top, lx + 4, f.top)
        line(lx - 4, f.top + f.h, lx + 4, f.top + f.h)
        line(f.left, f.top + f.h + 4, f.left, by + 4)
        line(f.left + f.w, f.top + f.h + 4, f.left + f.w, by + 4)
        line(f.left, by, f.left + f.w, by)
        line(f.left, by - 4, f.left, by + 4)
        line(f.left + f.w, by - 4, f.left + f.w, by + 4)
        font = "12px -apple-system, sans-serif"
        textBaseline = "top".asDynamic()
        textAlign = "center".asDynamic()
        fillText("${fmtCm(widthM)} cm", f.cx, by + 4)
        save()
        translate(lx - 6, f.cy)
        rotate(-PI / 2)
        textBaseline = "bottom".asDynamic()
        fillText("${fmtCm(heightM)} cm", 0.0, 0.0)
        restore()
    }

    private fun fmtCm(m: Double) = fmt(m * 100, if ((m * 100) % 1.0 == 0.0) 0 else 1)

    private fun CanvasRenderingContext2D.outline(shape: TargetShape, f: Frame) {
        beginPath()
        when (shape) {
            TargetShape.RECTANGLE -> rect(f.left, f.top, f.w, f.h)
            TargetShape.CIRCLE -> ellipse(f.cx, f.cy, f.w / 2, f.h / 2, 0.0, 0.0, 2 * PI)
            TargetShape.DIAMOND -> {
                moveTo(f.cx, f.top); lineTo(f.left + f.w, f.cy); lineTo(f.cx, f.top + f.h); lineTo(f.left, f.cy); closePath()
            }
        }
    }

    /**
     * The target with the hold at its centre and the spread of the shots as ellipses of 1 σ (filled) and 2 σ (dashed):
     * about 39 % and 86 % of the shots land inside them. A circle's diameter is its width.
     */
    fun target(parent: HTMLElement, shape: TargetShape, widthM: Double, heightM: Double, sdRightM: Double?, sdUpM: Double?) {
        val h = if (shape == TargetShape.CIRCLE) widthM else heightM
        drawing(parent, widthM, h) { f ->
            fillStyle = css("--fill")
            outline(shape, f)
            fill()
            if (sdRightM != null && sdUpM != null) {
                save()
                beginPath(); rect(0.0, 0.0, 10000.0, 10000.0); clip()
                for (n in listOf(2.0, 1.0)) {
                    val rx = max(sdRightM * f.px * n, 0.5)
                    val ry = max(sdUpM * f.px * n, 0.5)
                    beginPath()
                    ellipse(f.cx, f.cy, rx, ry, 0.0, 0.0, 2 * PI)
                    strokeStyle = SHOTS
                    lineWidth = 1.0
                    if (n == 1.0) {
                        fillStyle = "rgba(67,160,71,0.25)"
                        fill()
                        setLineDash(arrayOf())
                    } else setLineDash(arrayOf(6.0, 4.0))
                    stroke()
                    setLineDash(arrayOf())
                    if (2 * ry > 30) {
                        fillStyle = SHOTS
                        font = "11px -apple-system, sans-serif"
                        textAlign = "center".asDynamic()
                        textBaseline = "top".asDynamic()
                        fillText(if (n == 1.0) "1σ" else "2σ", f.cx, f.cy - ry + 2)
                    }
                }
                restore()
            }
            strokeStyle = css("--muted")
            lineWidth = 2.0
            outline(shape, f)
            stroke()
            cross(f.cx, f.cy)
        }
    }

    private fun CanvasRenderingContext2D.cross(x: Double, y: Double) {
        strokeStyle = css("--text")
        lineWidth = 1.5
        beginPath(); moveTo(x - 8, y); lineTo(x + 8, y); moveTo(x, y - 8); lineTo(x, y + 8); stroke()
    }

    /**
     * The opening in its wall, the zone the hold point (aim line) may cross it in and still clear the frame, with a hold
     * in its middle and the bullet where it passes with that hold, ringed by the room it needs.
     */
    fun opening(parent: HTMLElement, widthM: Double, heightM: Double, c: OpeningClearance) {
        drawing(parent, widthM, heightM) { f ->
            fillStyle = css("--fill-strong")
            fillRect(f.left - 10, f.top - 10, f.w + 20, f.h + 20)
            fillStyle = css("--surface")
            fillRect(f.left, f.top, f.w, f.h)
            strokeStyle = css("--muted")
            lineWidth = 2.0
            strokeRect(f.left, f.top, f.w, f.h)
            val z = c.zone ?: return@drawing
            val zl = f.x(z.leftM)
            val zt = f.y(z.topM)
            val zw = f.x(z.rightM) - zl
            val zh = f.y(z.bottomM) - zt
            fillStyle = "rgba(46,157,91,0.22)"
            fillRect(zl, zt, zw, zh)
            strokeStyle = ZONE
            lineWidth = 1.5
            strokeRect(zl, zt, zw, zh)
            val cx = zl + zw / 2
            val cy = zt + zh / 2
            cross(cx, cy)
            val bx = cx + c.bulletRightM * f.px
            val by = cy - c.bulletUpM * f.px
            strokeStyle = css("--muted")
            lineWidth = 1.0
            beginPath(); moveTo(cx, cy); lineTo(bx, by); stroke()
            strokeStyle = BULLET
            fillStyle = BULLET
            beginPath(); arc(bx, by, max(2.5, c.clearRadiusM * f.px), 0.0, 2 * PI); stroke()
            beginPath(); arc(bx, by, 2.5, 0.0, 2 * PI); fill()
        }
    }
}
