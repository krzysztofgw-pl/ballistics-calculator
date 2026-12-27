package pl.ballistics.web

import pl.ballistics.core.*
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLElement

fun main() {
    window.onload = { App.start(); null }
}

private enum class Tab(val title: () -> String, val icon: String) {
    PROFILES({ S.tabProfiles }, Icons.RIFLE),
    CONDITIONS({ S.tabConditions }, Icons.PLACE),
    TARGET({ S.tabTarget }, Icons.TARGET),
    TABLE({ S.tabTable }, Icons.LIST),
}

/**
 * The shell, laid out like an iOS app: round glass buttons at the top over a large title, the open screen, and a
 * floating glass tab bar at the bottom within reach of the thumb. Editors get a back button and a small title instead.
 */
object App {
    private lateinit var leading: HTMLElement
    private lateinit var barTitle: HTMLElement
    private lateinit var actionBar: HTMLElement
    private lateinit var content: HTMLElement
    private lateinit var tabs: HTMLElement
    private var tab = Tab.TABLE

    fun start() {
        val root = document.getElementById("app") as HTMLElement
        root.clear()
        root.el("header", "top-bar") {
            leading = el("div", "bar-side")
            barTitle = el("div", "bar-title")
            actionBar = el("div", "bar-side")
        }
        content = root.el("main", "content")
        tabs = root.el("nav", "tabs glass")
        applyTheme()
        BulletLibrary.start()
        showTab(tab)
        Cloud.start()
        registerServiceWorker()
    }

    fun applyTheme() {
        val theme = when (Store.data.ui.theme) {
            ThemeMode.SYSTEM -> null
            ThemeMode.LIGHT -> "light"
            ThemeMode.DARK -> "dark"
        }
        if (theme == null) document.documentElement!!.removeAttribute("data-theme")
        else document.documentElement!!.setAttribute("data-theme", theme)
    }

    private fun showTab(t: Tab) {
        tab = t
        open(t.title(), back = null) { container ->
            when (t) {
                Tab.PROFILES -> ProfilesScreen.render(container)
                Tab.CONDITIONS -> ConditionsScreen.render(container)
                Tab.TABLE -> TableScreen.render(container)
                Tab.TARGET -> TargetScreen.render(container)
            }
        }
    }

    private var editorOpen = false

    /** Shows a newer cloud copy: the open tab is drawn again, an open editor is left alone. */
    fun refresh() {
        applyTheme()
        if (!editorOpen) showTab(tab)
    }

    /** Back to the tab that was open before an editor or the settings. */
    fun closeEditor() = showTab(tab)

    /** Opens a full-screen editor over the tabs; its back button returns to the tab, or does [back]. */
    fun openEditor(name: String, back: () -> Unit = { closeEditor() }, render: (HTMLElement) -> Unit) = open(name, back = back, render = render)

    private fun open(name: String, back: (() -> Unit)?, render: (HTMLElement) -> Unit) {
        Store.clearListeners()
        editorOpen = back != null
        leading.clear()
        if (back != null) {
            leading.el("button", "icon-btn glass") {
                setAttribute("type", "button")
                setAttribute("aria-label", S.actionBack)
                innerHTML = Icons.BACK
                onclick = { back(); null }
            }
        }
        barTitle.textContent = if (back != null) name else ""
        actionBar.clear()
        if (back == null) {
            actionBar.el("button", "icon-btn glass") {
                setAttribute("type", "button")
                setAttribute("aria-label", S.titleSettings)
                innerHTML = Icons.SETTINGS
                onclick = { openEditor(S.titleSettings) { SettingsScreen.render(it) }; null }
            }
        }
        tabs.clear()
        tabs.style.display = if (back == null) "" else "none"
        if (back == null) {
            Tab.entries.forEach { t ->
                tabs.el("button", if (t == tab) "tab active" else "tab") {
                    setAttribute("type", "button")
                    el("span", "tab-icon") { innerHTML = t.icon }
                    el("span", "tab-label", t.title())
                    onclick = { showTab(t); null }
                }
            }
        }
        content.clear()
        content.scrollTop = 0.0
        window.scrollTo(0.0, 0.0)
        if (back == null) content.el("h1", "large-title", name)
        render(content)
    }

    private fun registerServiceWorker() {
        val sw = window.navigator.asDynamic().serviceWorker ?: return
        // Offline use after the first visit; failing to register only loses that.
        runCatching { sw.register("sw.js") }
    }
}

/** Material icons, as inline SVG so they work offline and follow the text colour. */
object Icons {
    private fun svg(path: String) = """<svg viewBox="0 0 24 24" width="24" height="24" aria-hidden="true"><path fill="currentColor" d="$path"/></svg>"""

    val EYE = svg("M12 4.5C7 4.5 2.73 7.61 1 12c1.73 4.39 6 7.5 11 7.5s9.27-3.11 11-7.5c-1.73-4.39-6-7.5-11-7.5zM12 17c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5zm0-8c-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3-1.34-3-3-3z")
    val EYE_OFF = svg("M12 7c2.76 0 5 2.24 5 5 0 .65-.13 1.26-.36 1.83l2.92 2.92c1.51-1.26 2.7-2.89 3.43-4.75-1.73-4.39-6-7.5-11-7.5-1.4 0-2.74.25-3.98.7l2.16 2.16C10.74 7.13 11.35 7 12 7zM2 4.27l2.28 2.28.46.46C3.08 8.3 1.78 10.02 1 12c1.73 4.39 6 7.5 11 7.5 1.55 0 3.03-.3 4.38-.84l.42.42L19.73 22 21 20.73 3.27 3 2 4.27zM7.53 9.8l1.55 1.55c-.05.21-.08.43-.08.65 0 1.66 1.34 3 3 3 .22 0 .44-.03.65-.08l1.55 1.55c-.67.33-1.41.53-2.2.53-2.76 0-5-2.24-5-5 0-.79.2-1.53.53-2.2zm4.31-.78l3.15 3.15.02-.16c0-1.66-1.34-3-3-3l-.17.01z")
    val PERSON = svg("M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z")
    val PLACE = svg("M12 2C8.13 2 5 5.13 5 9c0 5.25 7 13 7 13s7-7.75 7-13c0-3.87-3.13-7-7-7zm0 9.5c-1.38 0-2.5-1.12-2.5-2.5s1.12-2.5 2.5-2.5 2.5 1.12 2.5 2.5-1.12 2.5-2.5 2.5z")
    val LIST = svg("M3 13h2v-2H3v2zm0 4h2v-2H3v2zm0-8h2V7H3v2zm4 4h14v-2H7v2zm0 4h14v-2H7v2zM7 7v2h14V7H7z")
    val TARGET = svg("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zm1 17.93V17h-2v2.93A8 8 0 0 1 4.07 13H7v-2H4.07A8 8 0 0 1 11 4.07V7h2V4.07A8 8 0 0 1 19.93 11H17v2h2.93A8 8 0 0 1 13 19.93zM12 10.5a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3z")
    val SETTINGS = svg("M19.14 12.94c.04-.3.06-.61.06-.94 0-.32-.02-.64-.07-.94l2.03-1.58a.49.49 0 0 0 .12-.61l-1.92-3.32a.49.49 0 0 0-.59-.22l-2.39.96c-.5-.38-1.03-.7-1.62-.94l-.36-2.54a.48.48 0 0 0-.48-.41h-3.84c-.24 0-.43.17-.47.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96a.49.49 0 0 0-.59.22L2.74 8.87a.48.48 0 0 0 .12.61l2.03 1.58c-.05.3-.09.63-.09.94s.02.64.07.94l-2.03 1.58a.49.49 0 0 0-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32a.48.48 0 0 0-.12-.61l-2.01-1.58zM12 15.6A3.6 3.6 0 1 1 12 8.4a3.6 3.6 0 0 1 0 7.2z")
    /** iOS chevron, drawn with a stroke like SF Symbols. */
    val BACK = """<svg viewBox="0 0 24 24" width="24" height="24" aria-hidden="true"><path d="M15 4.5 7.5 12l7.5 7.5" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"/></svg>"""
    val CHECK = """<svg viewBox="0 0 24 24" width="24" height="24" aria-hidden="true"><path d="M4.5 12.5 9.5 17.5 19.5 6.5" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/></svg>"""
    val CAMERA = svg("M12 15.2a3.2 3.2 0 1 0 0-6.4 3.2 3.2 0 0 0 0 6.4zM9 2 7.17 4H4a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V6a2 2 0 0 0-2-2h-3.17L15 2H9z")
    /** A disclosure chevron, pointing right; turned down when its row is open. */
    val CHEVRON = svg("M10 6 8.59 7.41 13.17 12l-4.58 4.59L10 18l6-6z")
    val LOCK = svg("M18 8h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zm-6 9c-1.1 0-2-.9-2-2s.9-2 2-2 2 .9 2 2-.9 2-2 2zm3.1-9H8.9V6c0-1.71 1.39-3.1 3.1-3.1 1.71 0 3.1 1.39 3.1 3.1v2z")
    val LOCK_OPEN = svg("M12 17c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm6-9h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6h1.9c0-1.71 1.39-3.1 3.1-3.1 1.71 0 3.1 1.39 3.1 3.1v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zm0 12H6V10h12v10z")
    /** Google's "G", in its colours (Android uses the same logo-only button). */
    val GOOGLE = """<svg viewBox="0 0 48 48" width="24" height="24" aria-hidden="true"><path fill="#EA4335" d="M24 9.5c3.54 0 6.71 1.22 9.21 3.6l6.85-6.85C35.9 2.38 30.47 0 24 0 14.62 0 6.51 5.38 2.56 13.22l7.98 6.19C12.43 13.72 17.74 9.5 24 9.5z"/><path fill="#4285F4" d="M46.98 24.55c0-1.57-.15-3.09-.38-4.55H24v9.02h12.94c-.58 2.96-2.26 5.48-4.78 7.18l7.73 6c4.51-4.18 7.09-10.36 7.09-17.65z"/><path fill="#FBBC05" d="M10.53 28.59c-.48-1.45-.76-2.99-.76-4.59s.27-3.14.76-4.59l-7.98-6.19C.92 16.46 0 20.12 0 24c0 3.88.92 7.54 2.56 10.78l7.97-6.19z"/><path fill="#34A853" d="M24 48c6.48 0 11.93-2.13 15.89-5.81l-7.73-6c-2.15 1.45-4.92 2.3-8.16 2.3-6.26 0-11.57-4.22-13.47-9.91l-7.98 6.19C6.51 42.62 14.62 48 24 48z"/></svg>"""
    val WARNING = svg("M1 21h22L12 2 1 21zm12-3h-2v-2h2v2zm0-4h-2v-4h2v4z")

    /** The app's own rifle silhouette, the same drawing as the Android Rifle tab (traced in image pixels, scaled into 24 units). */
    val RIFLE = """<svg viewBox="0 0 24 24" width="24" height="24" aria-hidden="true"><g transform="translate(-0.0634,3.1734) scale(0.01878)">""" +
        """<path fill="currentColor" d="M36,464L76,462L250,463L285,474L322,468L350,440L915,434L919,446L912,478L440,498L352,492L330,540L312,575L285,577L275,555L255,532L80,590L75,598L40,602ZM915,431H1238V433H1250V445H1238V447H915ZM330,368H345V407H330A6,6 0 0 1 324,401V374A6,6 0 0 1 330,368ZM345,377H630V398H345ZM620,377L678,362H708A5,5 0 0 1 713,367V411A5,5 0 0 1 708,416H678L620,398ZM483,352H501V378H483ZM428,372H448V433H428ZM556,372H576V433H556ZM364,446L376,446L392,478A10,10 0 1 1 378,484Z"/>""" +
        """<path fill="none" stroke="currentColor" stroke-width="14" stroke-linecap="round" d="M356,492C358,530 372,537 400,537C424,537 433,528 434,500M388,495Q383,510 386,525"/></g></svg>"""
}
