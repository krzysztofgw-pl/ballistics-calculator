package pl.ballistics.web

import pl.ballistics.core.*
import kotlinx.browser.document
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLSelectElement
import org.w3c.dom.HTMLTextAreaElement
import org.w3c.dom.Node

/*
 * A few helpers for building the UI straight on the DOM. Screens are rebuilt when they
 * open; an input only updates the data, and the parts that show results redraw themselves.
 */

fun Node.el(tag: String, cls: String? = null, text: String? = null, block: HTMLElement.() -> Unit = {}): HTMLElement {
    val e = document.createElement(tag) as HTMLElement
    if (cls != null) e.className = cls
    if (text != null) e.textContent = text
    appendChild(e)
    e.block()
    return e
}

fun HTMLElement.clear() {
    while (firstChild != null) removeChild(firstChild!!)
}

/** A titled group of rows (an iOS inset grouped list): the title above, the rows in a rounded card; returns the card. */
fun Node.card(title: String? = null, block: HTMLElement.() -> Unit): HTMLElement {
    lateinit var card: HTMLElement
    el("section", "group") {
        if (title != null) el("h2", "group-title", title)
        card = el("div", "card", block = block)
    }
    return card
}

/** Fields placed side by side, two to a row on a phone. */
fun Node.row(block: HTMLElement.() -> Unit): HTMLElement = el("div", "row", block = block)

private fun Node.field(label: String, kind: String? = null, block: HTMLElement.() -> Unit): HTMLElement = el("label", if (kind == null) "field" else "field $kind") {
    el("span", "field-label", label)
    block()
}

fun Node.numberField(label: String, value: String, unit: String? = null, onChange: (String) -> Unit): HTMLInputElement {
    lateinit var input: HTMLInputElement
    field(label) {
        el("div", "input-wrap") {
            input = el("input") {
                this as HTMLInputElement
                type = "text"
                setAttribute("inputmode", "decimal")
                setAttribute("autocomplete", "off")
                this.value = value
                oninput = { onChange(this.value); null }
            } as HTMLInputElement
            if (unit != null) el("span", "unit", unit)
        }
    }
    return input
}

fun Node.textField(label: String, value: String, onChange: (String) -> Unit): HTMLInputElement {
    lateinit var input: HTMLInputElement
    field(label, "text") {
        input = el("input") {
            this as HTMLInputElement
            type = "text"
            this.value = value
            oninput = { onChange(this.value); null }
        } as HTMLInputElement
    }
    return input
}

fun Node.textArea(label: String, value: String, placeholder: String = "", onChange: (String) -> Unit): HTMLTextAreaElement {
    lateinit var input: HTMLTextAreaElement
    field(label, "area") {
        input = el("textarea") {
            this as HTMLTextAreaElement
            this.value = value
            this.placeholder = placeholder
            rows = 5
            oninput = { onChange(this.value); null }
        } as HTMLTextAreaElement
    }
    return input
}

/**
 * A choice: a segmented control for two or three short options, otherwise a menu showing the value.
 * [wide] puts a segmented control of up to four options on its own full-width row, without the label.
 */
fun <T> Node.select(label: String, options: List<Pair<T, String>>, value: T, wide: Boolean = false, onChange: (T) -> Unit) {
    if (wide || options.size <= 3 && options.all { it.second.length <= 8 }) {
        // A div, not a label: a label would pass a tap on its text to the first segment.
        el("div", if (wide) "field wide" else "field") {
            if (wide) setAttribute("aria-label", label) else el("span", "field-label", label)
            el("div", "segmented") {
                setAttribute("role", "radiogroup")
                options.forEach { (v, text) ->
                    el("button", if (v == value) "segment on" else "segment", text) {
                        setAttribute("type", "button")
                        setAttribute("role", "radio")
                        setAttribute("aria-checked", (v == value).toString())
                        onclick = { e ->
                            e.preventDefault()
                            val group = parentElement!!
                            for (i in 0 until group.children.length) {
                                val b = group.children.item(i) as HTMLElement
                                b.className = if (b == this) "segment on" else "segment"
                                b.setAttribute("aria-checked", (b == this).toString())
                            }
                            onChange(v)
                            null
                        }
                    }
                }
            }
        }
        return
    }
    field(label) {
        el("select") {
            this as HTMLSelectElement
            options.forEachIndexed { i, (v, text) ->
                el("option", text = text) {
                    setAttribute("value", i.toString())
                    if (v == value) setAttribute("selected", "")
                }
            }
            onchange = { onChange(options[selectedIndex].first); null }
        }
    }
}

fun Node.switch(label: String, checked: Boolean, onChange: (Boolean) -> Unit): HTMLInputElement {
    lateinit var input: HTMLInputElement
    el("label", "switch") {
        el("span", text = label)
        input = el("input") {
            this as HTMLInputElement
            type = "checkbox"
            this.checked = checked
            onchange = { onChange(this.checked); null }
        } as HTMLInputElement
        el("span", "track")
    }
    return input
}

/** A slider over [min]…[max] in steps of [step]; [onInput] while it moves, [onDone] when the finger lifts. */
fun Node.slider(min: Double, max: Double, step: Double, value: Double, onInput: (Double) -> Unit, onDone: (Double) -> Unit = {}): HTMLInputElement =
    el("input", "slider") {
        this as HTMLInputElement
        type = "range"
        this.min = min.toString()
        this.max = max.toString()
        this.step = step.toString()
        this.value = value.toString()
        oninput = { onInput(this.value.toDouble()); null }
        onchange = { onDone(this.value.toDouble()); null }
    } as HTMLInputElement

fun Node.button(label: String, cls: String = "btn", onClick: () -> Unit): HTMLButtonElement =
    el("button", cls, label) {
        setAttribute("type", "button")
        onclick = { onClick(); null }
    } as HTMLButtonElement

/** [x] with [digits] decimals; Kotlin/JS has no String.format. */
fun fmt(x: Double, digits: Int): String {
    val text = x.asDynamic().toFixed(digits) as String
    // "-0.00" reads as a correction; show it as plain zero.
    return if (text.startsWith("-") && text.trimStart('-', '0', '.').isEmpty()) text.drop(1) else text
}

/** A short message at the bottom of the screen, like an Android toast. */
fun toast(text: String) {
    val t = document.body!!.el("div", "toast glass", text)
    kotlinx.browser.window.setTimeout({ t.remove() }, 2500)
}
