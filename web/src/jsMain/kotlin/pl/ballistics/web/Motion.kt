package pl.ballistics.web

import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import kotlin.js.json
import kotlin.math.abs

/**
 * Smooth changes of height, so a section that opens, closes or gets new content moves what is below it instead of
 * making it jump (as Android's tool cards unroll from the top).
 */
object Motion {
    private const val DURATION = 250
    private const val EASING = "cubic-bezier(0.2, 0, 0, 1)"

    private val reduced: Boolean
        get() = window.matchMedia("(prefers-reduced-motion: reduce)").matches

    private fun HTMLElement.height(): Double = getBoundingClientRect().height

    private fun HTMLElement.stop() {
        val self = asDynamic()
        if (self.getAnimations != undefined) (self.getAnimations() as Array<dynamic>).forEach { it.cancel() }
    }

    /** Runs [change] on [el] and animates its height from what it was to what the change left. */
    fun resize(el: HTMLElement, change: () -> Unit) {
        val from = el.height()
        el.stop()
        change()
        val to = el.height()
        if (reduced || abs(from - to) < 1 || el.style.display == "none") return
        animate(el, from, to, fade = false) {}
    }

    /**
     * Shows [el] unrolled from the top: height from 0 to full, fading in. [fill] runs once it is laid out (so content
     * that measures its width, such as a chart, sees the real one) and before the first frame is painted.
     */
    fun open(el: HTMLElement, fill: () -> Unit = {}) {
        val from = if (el.style.display == "none") 0.0 else el.height()
        el.style.display = ""
        fill()
        el.stop()
        if (reduced) return
        animate(el, from, el.height(), fade = from == 0.0) {}
    }

    /** Rolls [el] up to the top and hides it. */
    fun close(el: HTMLElement) {
        if (el.style.display == "none") return
        val from = el.height()
        el.stop()
        if (reduced) { el.style.display = "none"; return }
        animate(el, from, 0.0, fade = true) { el.style.display = "none" }
    }

    private fun animate(el: HTMLElement, from: Double, to: Double, fade: Boolean, done: () -> Unit) {
        val overflow = el.style.getPropertyValue("overflow")
        el.style.setProperty("overflow", "hidden")
        val start = json("height" to "${from}px")
        val end = json("height" to "${to}px")
        if (fade) {
            start["opacity"] = if (from < to) 0 else 1
            end["opacity"] = if (from < to) 1 else 0
        }
        val anim = el.asDynamic().animate(arrayOf(start, end), json("duration" to DURATION, "easing" to EASING))
        anim.onfinish = { el.style.setProperty("overflow", overflow); done() }
        anim.oncancel = { el.style.setProperty("overflow", overflow) }
    }
}
