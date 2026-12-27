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
                el("a", "btn kofi") {
                    innerHTML = KOFI_SYMBOL
                    el("span", text = S.actionSupportKofi)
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

/** Ko-fi's cup symbol from their brand assets (kofi_symbol.svg), unchanged. */
private const val KOFI_SYMBOL = """<svg width="25" height="20" viewBox="0 0 241 194" fill="none" xmlns="http://www.w3.org/2000/svg" aria-hidden="true"><path d="M96.1344 193.911C61.1312 193.911 32.6597 178.256 15.9721 149.829C1.19788 124.912 -0.00585938 97.9229 -0.00585938 67.7662C-0.00585938 49.8876 5.37293 34.3215 15.5413 22.7466C24.8861 12.1157 38.1271 5.22907 52.8317 3.35378C70.2858 1.14271 91.9848 0.958984 114.545 0.958984C151.259 0.958984 161.63 1.4088 176.075 2.85328C195.29 4.76026 211.458 11.932 222.824 23.5955C234.368 35.4428 240.469 51.2624 240.469 69.3627V72.9994C240.469 103.885 219.821 129.733 191.046 136.759C188.898 141.827 186.237 146.871 183.089 151.837L183.006 151.964C172.869 167.632 149.042 193.918 103.401 193.918H96.1281L96.1344 193.911Z" fill="white"/><path d="M174.568 17.9772C160.927 16.6151 151.38 16.1589 114.552 16.1589C90.908 16.1589 70.9008 16.387 54.7644 18.4334C33.3949 21.164 15.2058 37.5285 15.2058 67.7674C15.2058 98.0066 16.796 121.422 29.0741 142.107C42.9425 165.751 66.1302 178.707 96.1412 178.707H103.414C140.242 178.707 160.25 159.156 170.253 143.698C174.574 136.874 177.754 130.058 179.801 123.234C205.947 120.96 225.27 99.3624 225.27 72.9941V69.3577C225.27 40.9432 206.631 21.164 174.574 17.9772H174.568Z" fill="white"/><path d="M15.1975 67.7674C15.1975 37.5285 33.3866 21.164 54.7559 18.4334C70.8987 16.387 90.906 16.1589 114.544 16.1589C151.372 16.1589 160.919 16.6151 174.559 17.9772C206.617 21.1576 225.255 40.937 225.255 69.3577V72.9941C225.255 99.3687 205.932 120.966 179.786 123.234C177.74 130.058 174.559 136.874 170.238 143.698C160.235 159.156 140.228 178.707 103.4 178.707H96.1264C66.1155 178.707 42.9277 165.751 29.0595 142.107C16.7814 121.422 15.1912 98.4563 15.1912 67.7674" fill="#202020"/><path d="M32.2469 67.9899C32.2469 97.3168 34.0654 116.184 43.6127 133.689C54.5225 153.924 74.3018 161.653 96.8117 161.653H103.857C133.411 161.653 147.736 147.329 155.693 134.829C159.558 128.462 162.966 121.417 164.784 112.547L166.147 106.864H174.332C192.521 106.864 208.208 92.09 208.208 73.2166V69.8082C208.208 48.6669 195.024 37.5228 172.058 34.7987C159.102 33.6646 151.372 33.2084 114.538 33.2084C89.7602 33.2084 72.0272 33.4364 58.6152 35.4828C39.7483 38.2134 32.2407 48.8951 32.2407 67.9899" fill="white"/><path d="M166.158 83.6801C166.158 86.4107 168.204 88.4572 171.841 88.4572C183.435 88.4572 189.802 81.8619 189.802 70.9523C189.802 60.0427 183.435 53.2195 171.841 53.2195C168.204 53.2195 166.158 55.2657 166.158 57.9963V83.6866V83.6801Z" fill="#202020"/><path d="M54.5321 82.3198C54.5321 95.732 62.0332 107.326 71.5807 116.424C77.9478 122.562 87.9515 128.93 94.7685 133.022C96.8147 134.157 98.8611 134.841 101.136 134.841C103.866 134.841 106.134 134.157 107.959 133.022C114.782 128.93 124.779 122.562 130.919 116.424C140.694 107.332 148.195 95.7383 148.195 82.3198C148.195 67.7673 137.286 54.8115 121.599 54.8115C112.28 54.8115 105.912 59.5882 101.136 66.1772C96.8147 59.582 90.2259 54.8115 80.9001 54.8115C64.9855 54.8115 54.5256 67.7673 54.5256 82.3198" fill="#FF5A16"/></svg>"""
