package pl.ballistics.web

import pl.ballistics.core.*
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.files.FileReader
import org.w3c.files.get
import pl.ballistics.core.SightType

object SettingsScreen {

    fun render(root: HTMLElement) {
        val ui = Store.data.ui
        if (!isStandalone()) root.card(S.sectionInstall) { el("p", "hint", S.hintInstall) }
        root.card(S.sectionAppearance) {
            select(S.labelTheme, listOf(ThemeMode.SYSTEM to S.themeSystem, ThemeMode.LIGHT to S.themeLight, ThemeMode.DARK to S.themeDark), ui.theme) { t ->
                Store.update { it.copy(ui = it.ui.copy(theme = t)) }
                App.applyTheme()
            }
        }
        val c = Store.data.conditions
        root.card(S.sectionBallisticModel) {
            switch(S.labelSpinDrift, c.spinDrift) { v -> Store.updateConditions { it.copy(spinDrift = v) } }
            switch(S.labelAeroJump, c.aerodynamicJump) { v -> Store.updateConditions { it.copy(aerodynamicJump = v) } }
            switch(S.labelCoriolis, c.coriolis) { v -> Store.updateConditions { it.copy(coriolis = v) } }
        }
        // Dial or hold is a scope's choice: a diopter always dials both axes, a red dot or holo always holds.
        Store.data.activeWeapon?.takeIf { it.sightType == SightType.SCOPE }?.let { w ->
            root.card(S.sectionCorrections) {
                el("p", "hint", w.name)
                val key = TargetScreen.correctionKey(w)
                val now = ui.correction(key)
                val dialOrHold = listOf(true to S.optionDial, false to S.optionHold)
                select(S.labelElevationCorrection, dialOrHold, now.dialElevation) { v -> setCorrection(key) { it.copy(dialElevation = v) } }
                select(S.labelWindageCorrection, dialOrHold, now.dialWindage) { v -> setCorrection(key) { it.copy(dialWindage = v) } }
            }
        }
        root.card(S.sectionCharts) {
            val kinds = el("div")
            fun list() {
                kinds.clear()
                val now = Store.data.ui
                if (now.showCharts) ChartKind.entries.forEach { k ->
                    kinds.switch(S.chartKind(k), k !in now.hiddenCharts) { v ->
                        Store.update { it.copy(ui = it.ui.copy(hiddenCharts = if (v) it.ui.hiddenCharts - k else it.ui.hiddenCharts + k)) }
                    }
                }
            }
            switch(S.labelShowCharts, ui.showCharts) { v -> Store.update { it.copy(ui = it.ui.copy(showCharts = v)) }; list() }
            appendChild(kinds)
            list()
        }
        syncCard(root)
        root.card(S.sectionBackup) {
            el("p", "hint", S.hintBackup)
            el("div", "actions start") {
                button(S.actionExport, "btn tonal") { export() }
                button(S.actionImport, "btn tonal") { import() }
            }
        }
        root.card(S.sectionAbout) {
            el("p", "hint", S.aboutWeb)
            // A voluntary tip that unlocks nothing.
            el("div", "actions start") {
                el("a", "btn tonal", S.actionSupportKofi) {
                    setAttribute("href", TIP_URL)
                    setAttribute("target", "_blank")
                    setAttribute("rel", "noopener")
                }
            }
        }
    }

    /** The same file as the Android app's Export, so it imports there (or in another browser). */
    private fun export() {
        val text = Store.encode(Store.data)
        val blob = org.w3c.files.Blob(arrayOf(text), org.w3c.files.BlobPropertyBag(type = "application/json"))
        val url = org.w3c.dom.url.URL.createObjectURL(blob)
        val a = document.createElement("a") as org.w3c.dom.HTMLAnchorElement
        a.href = url
        a.download = "ballistics-${kotlin.js.Date().toISOString().take(10)}.json"
        document.body!!.appendChild(a)
        a.click()
        a.remove()
        window.setTimeout({ org.w3c.dom.url.URL.revokeObjectURL(url) }, 10_000)
    }

    private fun setCorrection(reticleId: String, change: (Correction) -> Correction) = Store.update {
        it.copy(ui = it.ui.copy(corrections = it.ui.corrections + (reticleId to change(it.ui.correction(reticleId)))))
    }

    /** Sign-in and sync: a logo-only Google button, as on Android; signed in, a tap on it offers to sign out. */
    private fun syncCard(root: HTMLElement) {
        val card = root.card(S.sectionSync) {}
        fun draw() {
            card.clear()
            when (val s = Cloud.state) {
                Cloud.State.Unavailable -> card.el("p", "hint", S.syncNotConfigured)
                Cloud.State.SignedOut -> {
                    card.el("p", "hint", S.hintSync)
                    card.el("div", "actions start") { googleButton(S.actionSignInGoogle, null) { Cloud.signIn() } }
                }
                is Cloud.State.SignedIn -> {
                    card.el("p", "hint", S.hintSync)
                    card.el("div", "actions start") {
                        googleButton(S.actionSignOut, S.syncSignedIn) {
                            if (window.confirm(S.confirmSignOut(s.email.orEmpty()))) Cloud.signOut()
                        }
                    }
                    s.error?.let { card.el("p", "error", it) }
                }
            }
        }
        draw()
        Cloud.onStateChange = ::draw
    }

    private fun HTMLElement.googleButton(label: String, caption: String?, onClick: () -> Unit) {
        el("button", "icon-btn google glass") {
            setAttribute("type", "button")
            setAttribute("aria-label", label)
            innerHTML = Icons.GOOGLE
            onclick = { onClick(); null }
        }
        if (caption != null) el("span", "hint", caption)
    }

    /** Opened from the home screen icon rather than in a Safari tab. */
    private fun isStandalone(): Boolean =
        window.matchMedia("(display-mode: standalone)").matches || window.navigator.asDynamic().standalone == true

    private fun import() {
        val input = document.createElement("input") as HTMLInputElement
        input.type = "file"
        input.accept = "application/json,.json,text/plain"
        input.onchange = {
            input.files?.get(0)?.let { file ->
                val reader = FileReader()
                reader.onload = {
                    val text = reader.result as String
                    val data = Store.decode(text)
                    if (data == null) {
                        toast(S.errorImport)
                    } else if (window.confirm(S.confirmImport)) {
                        Store.replace(data, Store.parseObject(text))
                        App.applyTheme()
                        toast(S.imported(data.weapons.size, data.ammo.size))
                        App.closeEditor()
                    }
                    null
                }
                reader.readAsText(file)
            }
            null
        }
        input.click()
    }
}

private const val TIP_URL = "https://ko-fi.com/kgwlabs"
