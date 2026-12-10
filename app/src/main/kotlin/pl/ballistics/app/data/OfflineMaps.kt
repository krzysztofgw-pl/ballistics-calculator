package pl.ballistics.app.data

import android.app.DownloadManager
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/**
 * Offline map packs: one file per region and layer, built monthly by .github/workflows/maps.yml
 * and published on the GitHub release "maps". Downloading is optional; the map works online
 * without them. A downloaded pack is drawn under the online tiles, so it shows wherever those
 * are missing (no signal, stealth mode). The terrain pack also gives ground heights offline.
 *
 * Downloads go through Android's DownloadManager (background, resumes, shows a notification)
 * into the app's own external files folder, as "<pack>.part" until finished.
 */
object OfflineMaps {
    const val INDEX_URL = "https://github.com/krzysztofgw-pl/ballistics-calculator/releases/download/maps/index.json"

    enum class Layer(val key: String) { MAP("map"), PHOTO("photo"), TERRAIN("terrain") }

    @Serializable
    data class Pack(val url: String, val size: Long, val updated: String)

    @Serializable
    data class Region(
        val id: String,
        val country: String,
        val name: String,
        val areaKm2: Int,
        val bbox: List<Double>,
        /** Polygons, each a list of [lon, lat]; simplified, for the thumbnail and "is this place covered". */
        val outline: List<List<List<Double>>>,
        val layers: Map<String, Pack> = emptyMap(),
    ) {
        fun pack(layer: Layer) = layers[layer.key]

        fun contains(latitude: Double, longitude: Double): Boolean =
            latitude in bbox[1]..bbox[3] && longitude in bbox[0]..bbox[2] &&
                outline.any { inPolygon(it, longitude, latitude) }
    }

    @Serializable
    data class Index(val version: Int, val generated: String, val attribution: Map<String, String> = emptyMap(), val regions: List<Region>)

    /** A pack on the phone, or on its way. [progress] is 0..1 while downloading, null when done. */
    data class Local(val regionId: String, val layer: Layer, val bytes: Long, val downloadedMs: Long, val updated: String?, val progress: Float?, val failed: Boolean = false)

    /** Everything on the phone, refreshed by [refresh]; the screens and the map observe it. */
    data class State(val index: Index? = null, val packs: List<Local> = emptyList()) {
        fun packs(regionId: String) = packs.filter { it.regionId == regionId }
        fun installed(regionId: String, layer: Layer) = packs.any { it.regionId == regionId && it.layer == layer && it.progress == null }
        fun downloading(regionId: String) = packs.any { it.regionId == regionId && it.progress != null && !it.failed }

        /** A newer build of this pack is published than the one on the phone. */
        fun hasUpdate(regionId: String, layer: Layer): Boolean {
            val region = index?.regions?.firstOrNull { it.id == regionId } ?: return false
            val p = packs.firstOrNull { it.regionId == regionId && it.layer == layer && it.progress == null } ?: return false
            return p.updated != null && (region.pack(layer)?.updated ?: "") > p.updated
        }

        /** A newer build of one of the region's packs is published. */
        fun hasUpdate(regionId: String): Boolean = Layer.entries.any { hasUpdate(regionId, it) }
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private lateinit var app: Context

    /** Called once from MainActivity: loads the last index and lists the packs on the phone. */
    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        refresh()
    }

    fun dir(): File = (app.getExternalFilesDir("maps") ?: File(app.filesDir, "maps")).also { it.mkdirs() }

    private fun file(regionId: String, layer: Layer) = File(dir(), "$regionId-${layer.key}.pmtiles")
    private fun prefs() = app.getSharedPreferences("offline_maps", Context.MODE_PRIVATE)
    private fun indexFile() = File(app.filesDir, "maps-index.json")

    /** Installed packs of one layer, with their region, for the map styles. */
    fun installed(layer: Layer): List<Pair<String, File>> =
        state.value.packs.filter { it.layer == layer && it.progress == null }.map { it.regionId to file(it.regionId, it.layer) }

    /** Downloads the list of regions; the last one is kept for offline use. */
    suspend fun fetchIndex(): Index = withContext(Dispatchers.IO) {
        Stealth.checkNetwork()
        val connection = URL(INDEX_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 20_000
        connection.setRequestProperty("User-Agent", WindForecast.USER_AGENT)
        val text = try {
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
        val index = json.decodeFromString(Index.serializer(), text)
        indexFile().writeText(text)
        refresh()
        index
    }

    /** Starts downloading [layers] of [region], replacing older copies when they finish. */
    fun download(region: Region, layers: Set<Layer>, title: (Layer) -> String) {
        Stealth.checkNetwork()
        val dm = app.getSystemService(DownloadManager::class.java)
        val p = prefs().edit()
        for (layer in layers) {
            val pack = region.pack(layer) ?: continue
            val name = file(region.id, layer).name
            prefs().getLong("dl:$name", -1).takeIf { it >= 0 }?.let { dm.remove(it) }
            File(dir(), "$name.part").delete()
            val request = DownloadManager.Request(Uri.parse(pack.url))
                .setTitle(title(layer))
                .setDestinationInExternalFilesDir(app, "maps", "$name.part")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            p.putLong("dl:$name", dm.enqueue(request)).putString("pending:$name", pack.updated)
        }
        p.apply()
        refresh()
    }

    /** Stops the region's downloads and deletes what they wrote. */
    fun cancel(regionId: String) {
        val dm = app.getSystemService(DownloadManager::class.java)
        val p = prefs().edit()
        for (layer in Layer.entries) {
            val name = file(regionId, layer).name
            prefs().getLong("dl:$name", -1).takeIf { it >= 0 }?.let { dm.remove(it) }
            File(dir(), "$name.part").delete()
            p.remove("dl:$name").remove("pending:$name")
        }
        p.apply()
        refresh()
    }

    /** Stealth mode: no network for the app, so no downloads either. */
    fun cancelAll() {
        if (!::app.isInitialized) return
        state.value.packs.filter { it.progress != null }.map { it.regionId }.distinct().forEach { cancel(it) }
    }

    fun delete(regionId: String) {
        cancel(regionId)
        Layer.entries.forEach { file(regionId, it).delete() }
        prefs().edit().remove("used:$regionId").apply()
        OfflineTerrain.forget()
        refresh()
    }

    /** Removes some layers of a region and keeps the rest; removing every layer is [delete]. */
    fun delete(regionId: String, layers: Set<Layer>) {
        if (layers.isEmpty()) return
        if (Layer.entries.all { it in layers || !file(regionId, it).exists() }) return delete(regionId)
        val p = prefs().edit()
        for (layer in layers) {
            val f = file(regionId, layer)
            f.delete()
            p.remove("updated:${f.name}")
        }
        p.apply()
        if (Layer.TERRAIN in layers) OfflineTerrain.forget()
        refresh()
    }

    /** The map was shown over this region: its "used" date. */
    fun markUsed(latitude: Double, longitude: Double) {
        val s = state.value
        val region = s.index?.regions?.firstOrNull { it.contains(latitude, longitude) && s.packs(it.id).isNotEmpty() } ?: return
        prefs().edit().putLong("used:${region.id}", System.currentTimeMillis()).apply()
    }

    fun usedMs(regionId: String): Long = prefs().getLong("used:$regionId", 0)

    /** The region of the index covering a point, if any. */
    fun regionAt(latitude: Double, longitude: Double): Region? =
        state.value.index?.regions?.firstOrNull { it.contains(latitude, longitude) }

    /** True when a downloaded pack of any layer covers the point: the map's offline icon is filled. */
    fun covered(latitude: Double, longitude: Double): Boolean {
        val r = regionAt(latitude, longitude) ?: return false
        return state.value.packs(r.id).any { it.progress == null }
    }

    /**
     * Re-reads the folder and the running downloads: finished ones are moved into place,
     * failed ones are dropped (and shown as failed until the next try).
     */
    fun refresh() {
        if (!::app.isInitialized) return
        val index = runCatching { json.decodeFromString(Index.serializer(), indexFile().readText()) }.getOrNull()
        val dm = app.getSystemService(DownloadManager::class.java)
        val prefs = prefs()
        val edit = prefs.edit()
        val packs = mutableListOf<Local>()
        val regionIds = (index?.regions?.map { it.id } ?: emptyList()).toMutableSet()
        dir().listFiles()?.forEach { f -> f.name.substringBefore('.').substringBeforeLast('-').takeIf { it.isNotEmpty() }?.let(regionIds::add) }
        for (id in regionIds) for (layer in Layer.entries) {
            val f = file(id, layer)
            val name = f.name
            val downloadId = prefs.getLong("dl:$name", -1)
            var progress: Float? = null
            var failed = false
            if (downloadId >= 0) {
                dm.query(DownloadManager.Query().setFilterById(downloadId))?.use { c ->
                    if (!c.moveToFirst()) {
                        edit.remove("dl:$name")
                    } else {
                        val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                        val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                        val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                        when (status) {
                            DownloadManager.STATUS_SUCCESSFUL -> {
                                val part = File(dir(), "$name.part")
                                if (part.exists()) {
                                    f.delete()
                                    part.renameTo(f)
                                    edit.putString("updated:$name", prefs.getString("pending:$name", null))
                                    if (layer == Layer.TERRAIN) OfflineTerrain.forget()
                                }
                                edit.remove("dl:$name").remove("pending:$name")
                            }
                            DownloadManager.STATUS_FAILED -> {
                                failed = true
                                progress = 0f
                                dm.remove(downloadId)
                                edit.remove("dl:$name").remove("pending:$name")
                            }
                            else -> progress = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
                        }
                    }
                }
            }
            if (progress != null) {
                packs += Local(id, layer, index?.regions?.firstOrNull { it.id == id }?.pack(layer)?.size ?: 0, 0, null, progress, failed)
            } else if (f.exists()) {
                packs += Local(id, layer, f.length(), f.lastModified(), prefs.getString("updated:$name", null), null)
            }
        }
        edit.apply()
        _state.value = State(index, packs)
    }

    /** Ray casting on [lon, lat] rings. */
    fun inPolygon(ring: List<List<Double>>, x: Double, y: Double): Boolean {
        var inside = false
        var j = ring.size - 1
        for (i in ring.indices) {
            val xi = ring[i][0]; val yi = ring[i][1]
            val xj = ring[j][0]; val yj = ring[j][1]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }
}

/** Terrarium encoding of the terrain packs: height = R * 256 + G + B / 256 - 32768 metres. */
object Terrarium {
    fun height(r: Int, g: Int, b: Int): Double = r * 256.0 + g + b / 256.0 - 32768.0
}

/** Ground heights from the downloaded terrain packs (Copernicus DEM, 30 m), without a network. */
object OfflineTerrain {
    private val open = HashMap<String, PmTiles>()
    private var cachedKey: String? = null
    private var cachedPixels: IntArray? = null

    @Synchronized
    fun forget() {
        open.values.forEach { runCatching { it.close() } }
        open.clear()
        cachedKey = null
        cachedPixels = null
    }

    /** Height in metres above sea level, or null where no terrain pack covers the point. */
    @Synchronized
    fun height(latitude: Double, longitude: Double): Double? {
        for ((regionId, file) in OfflineMaps.installed(OfflineMaps.Layer.TERRAIN)) {
            val region = OfflineMaps.state.value.index?.regions?.firstOrNull { it.id == regionId }
            if (region != null && !region.contains(latitude, longitude)) continue
            val archive = open[regionId] ?: runCatching { PmTiles(file) }.getOrNull()?.also { open[regionId] = it } ?: continue
            sample(archive, regionId, latitude, longitude)?.let { return it }
        }
        return null
    }

    /** Bilinear between the four pixels around the point, in the pack's most detailed zoom. */
    private fun sample(archive: PmTiles, regionId: String, latitude: Double, longitude: Double): Double? {
        val z = archive.maxZoom
        val n = 1 shl z
        val fx = (longitude + 180.0) / 360.0 * n
        val latRad = latitude * PI / 180.0
        val fy = (1.0 - ln(tan(latRad) + 1.0 / kotlin.math.cos(latRad)) / PI) / 2.0 * n
        val tx = floor(fx).toInt()
        val ty = floor(fy).toInt()
        val key = "$regionId/$z/$tx/$ty"
        val pixels = if (key == cachedKey) cachedPixels else null
        val px = pixels ?: run {
            val bytes = archive.tile(z, tx, ty) ?: return null
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            val a = IntArray(bmp.width * bmp.height)
            bmp.getPixels(a, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            bmp.recycle()
            cachedKey = key
            cachedPixels = a
            a
        }
        val size = kotlin.math.sqrt(px.size.toDouble()).toInt()
        val x = ((fx - tx) * size - 0.5).coerceIn(0.0, size - 1.0)
        val y = ((fy - ty) * size - 0.5).coerceIn(0.0, size - 1.0)
        val x0 = floor(x).toInt(); val y0 = floor(y).toInt()
        val x1 = minOf(x0 + 1, size - 1); val y1 = minOf(y0 + 1, size - 1)
        fun h(i: Int, j: Int): Double {
            val c = px[j * size + i]
            return Terrarium.height((c shr 16) and 0xff, (c shr 8) and 0xff, c and 0xff)
        }
        val dx = x - x0; val dy = y - y0
        val top = h(x0, y0) * (1 - dx) + h(x1, y0) * dx
        val bottom = h(x0, y1) * (1 - dx) + h(x1, y1) * dx
        return top * (1 - dy) + bottom * dy
    }
}
