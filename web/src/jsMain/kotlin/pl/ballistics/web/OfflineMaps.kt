package pl.ballistics.web

import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLInputElement
import kotlin.math.roundToInt

/**
 * Offline map packs on the web: the same region packs as Android's (release "maps", one .pmtiles file per region and
 * layer), but a browser may not download release files itself. So they are downloaded by hand (a link opens the file
 * in Safari, which saves it to Files) and imported here; the files are kept in the site's own storage (IndexedDB),
 * which a Home Screen web app keeps for good, and read in place by PMTiles. Terrain packs are not used on the web.
 */
object OfflineMaps {
    private const val DB = "ballistics-maps"
    private const val STORE = "packs"

    /** Pack files as the release names them: `<region>-<layer>.pmtiles`. */
    private val NAME = Regex("^([a-z]{2}-[a-z0-9]+)-(map|photo)\\.pmtiles$")

    enum class Layer(val key: String) { MAP("map"), PHOTO("photo") }

    /** An imported pack: its file (named as the release names it) and when it was imported. */
    class Pack(val file: dynamic, val regionId: String, val layer: Layer, val bytes: Double, val importedMs: Double) {
        val name: String get() = file.name as String
    }

    /** A region of the release index (map-regions.json, copied beside the app when the site is built). */
    class Region(val id: String, val country: String, val name: String, val urls: Map<Layer, String>, val sizes: Map<Layer, Double>)

    fun parse(fileName: String): Pair<String, Layer>? = NAME.find(fileName)?.let { m ->
        m.groupValues[1] to (if (m.groupValues[2] == "map") Layer.MAP else Layer.PHOTO)
    }

    /** Opens the packs' database, then runs [block] on its store; [failed] when the browser has none. */
    private fun store(write: Boolean, failed: () -> Unit, block: (dynamic) -> Unit) {
        val idb = window.asDynamic().indexedDB
        if (idb == null) return failed()
        val open = idb.open(DB, 1)
        open.onupgradeneeded = { _: dynamic -> open.result.createObjectStore(STORE, js("({ keyPath: 'name' })")) }
        open.onsuccess = { _: dynamic ->
            block(open.result.transaction(STORE, if (write) "readwrite" else "readonly").objectStore(STORE))
        }
        open.onerror = { _: dynamic -> failed() }
    }

    private fun done(request: dynamic, ok: (dynamic) -> Unit, failed: () -> Unit) {
        request.onsuccess = { _: dynamic -> ok(request.result) }
        request.onerror = { _: dynamic -> failed() }
    }

    /** The imported packs. */
    fun list(result: (List<Pack>) -> Unit) = store(false, { result(emptyList()) }) { s ->
        done(s.getAll(), { rows ->
            result((rows as Array<dynamic>).mapNotNull { r ->
                val parsed = parse(r.file.name as String) ?: return@mapNotNull null
                Pack(r.file, parsed.first, parsed.second, (r.file.size as Number).toDouble(), (r.added as Number).toDouble())
            }.sortedBy { it.name })
        }, { result(emptyList()) })
    }

    /** Keeps [file] (a pack downloaded from the release); a newer copy of the same pack replaces the old one. */
    fun import(file: dynamic, ok: () -> Unit, failed: () -> Unit) {
        // Ask the browser to keep the site's storage; a Home Screen web app has it kept anyway.
        runCatching { window.navigator.asDynamic().storage?.persist() }
        store(true, failed) { s ->
            val row: dynamic = js("({})")
            row.name = file.name
            row.file = file
            row.added = kotlin.js.Date.now()
            done(s.put(row), { ok() }, failed)
        }
    }

    fun delete(name: String, ok: () -> Unit) = store(true, ok) { s -> done(s.delete(name), { ok() }, ok) }

    /** The regions with their pack links, from the index beside the app; empty when it is missing. */
    fun regions(result: (List<Region>) -> Unit) {
        window.fetch("map-regions.json").then { r -> if (r.ok) r.json() else null }.then { body: dynamic ->
            val list = body?.regions as? Array<dynamic> ?: emptyArray()
            result(list.map { r ->
                val urls = mutableMapOf<Layer, String>()
                val sizes = mutableMapOf<Layer, Double>()
                Layer.entries.forEach { l ->
                    val p = if (r.layers == null) null else r.layers[l.key]
                    if (p != null) {
                        urls[l] = p.url as String
                        sizes[l] = (p.size as Number).toDouble()
                    }
                }
                Region(r.id as String, r.country as String, r.name as String, urls, sizes)
            })
        }.catch { result(emptyList()) }
    }

    private fun mb(bytes: Double) = "${(bytes / 1_000_000).roundToInt()} MB"

    /** The Offline maps page: how to get the packs, the import button, the regions with links, and what is kept. */
    fun open(back: () -> Unit): Unit = App.openEditor(S.titleOfflineMaps, back) { root ->
        root.card { el("p", "hint", S.hintOfflineMaps) }
        val status = root.el("div")
        val picker = root.el("input") as HTMLInputElement
        picker.type = "file"
        picker.multiple = true
        picker.accept = ".pmtiles"
        picker.style.display = "none"
        lateinit var redraw: () -> Unit
        picker.onchange = {
            val files = picker.files
            val all = (0 until (files?.length ?: 0)).mapNotNull { files?.item(it) }
            val good = all.filter { parse(it.name) != null }
            if (good.size < all.size) toast(S.offlineWrongFile)
            fun next(i: Int) {
                if (i == good.size) { picker.value = ""; redraw(); return }
                val f = good[i]
                import(f, { toast(S.offlineImported(f.name)); next(i + 1) }, { toast(S.offlineImportFailed); picker.value = ""; redraw() })
            }
            next(0)
            null
        }
        root.el("div", "actions start") { button(S.actionImportPack, "btn tonal") { picker.click() } }
        val kept = root.el("div")
        val list = root.el("div")
        redraw = {
            list { packs ->
                kept.clear()
                if (packs.isNotEmpty()) kept.card(S.sectionImportedPacks) {
                    packs.forEach { p ->
                        el("div", "list-item") {
                            el("div", "list-text") {
                                el("div", "list-title", p.name)
                                el("div", "list-sub", mb(p.bytes))
                            }
                            button(S.actionDelete, "btn text") {
                                if (window.confirm(S.confirmDeletePack(p.name))) OfflineMaps.delete(p.name) { redraw() }
                            }
                        }
                    }
                }
                window.navigator.asDynamic().storage?.estimate()?.then { e: dynamic ->
                    status.clear()
                    val used = (e.usage as? Number)?.toDouble()
                    val quota = (e.quota as? Number)?.toDouble()
                    if (used != null && quota != null) status.el("p", "group-foot", S.offlineStorage(mb(used), mb(quota)))
                }
                regions { regions ->
                    list.clear()
                    regions.groupBy { it.country }.entries.sortedBy { it.key }.forEach { (country, rs) ->
                        list.card(S.country(country)) {
                            rs.sortedBy { it.name }.forEach { r ->
                                el("div", "list-item region") {
                                    el("div", "list-text") { el("div", "list-title", r.name) }
                                    Layer.entries.forEach { l ->
                                        val url = r.urls[l] ?: return@forEach
                                        val have = packs.any { it.regionId == r.id && it.layer == l }
                                        el("a", if (have) "pack-link have" else "pack-link") {
                                            setAttribute("href", url)
                                            setAttribute("target", "_blank")
                                            setAttribute("rel", "noopener")
                                            textContent = (if (have) "✓ " else "") + S.offlineLayer(l) + (r.sizes[l]?.let { " · " + mb(it) } ?: "")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        redraw()
    }

    /** The PMTiles library, loaded once beside MapLibre; a pack is then a source "pmtiles://<file name>". */
    private var protocol: dynamic = null

    fun register(maplibre: dynamic, packs: List<Pack>, ready: () -> Unit) {
        fun add() {
            val lib = window.asDynamic().pmtiles
            if (protocol == null) {
                protocol = js("Reflect").construct(lib.Protocol, arrayOf<dynamic>())
                maplibre.addProtocol("pmtiles", protocol.tile)
            }
            packs.forEach { p ->
                val source = js("Reflect").construct(lib.FileSource, arrayOf(p.file))
                protocol.add(js("Reflect").construct(lib.PMTiles, arrayOf(source)))
            }
            ready()
        }
        if (window.asDynamic().pmtiles != null) return add()
        val script = document.createElement("script")
        script.setAttribute("src", "maplibre/pmtiles.js")
        script.asDynamic().onload = { add() }
        script.asDynamic().onerror = { ready() }
        document.head!!.appendChild(script)
    }

    fun url(p: Pack) = "pmtiles://${p.name}"
}

/** The packs' region ids and source URLs of one layer, for core's MapStyles. */
fun List<OfflineMaps.Pack>.sources(layer: OfflineMaps.Layer) = filter { it.layer == layer }.map { it.regionId to OfflineMaps.url(it) }
