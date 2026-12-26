package pl.ballistics.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * The map styles of the target picker, for MapLibre. No keys and no accounts:
 * - imagery: GUGiK's orthophoto (Geoportal WMS) in Poland, over EOX's Sentinel-2 cloudless mosaic,
 *   which covers the rest of the world at 10 m;
 * - hybrid: the imagery with OpenStreetMap roads, tracks, buildings and names on top (OpenFreeMap's
 *   vector tiles, OpenMapTiles schema);
 * - map: OpenFreeMap's full OSM style.
 * Each source carries its attribution (HTML), which the app's own (i) in the corner lists.
 *
 * Downloaded region packs ([OfflineMaps]) join in: photo packs lie under the online imagery, so they
 * show where it does not load; map packs replace OpenFreeMap's tiles when there is no network.
 * Labels of our own styles use glyphs bundled with the app ([glyphs]: Android's assets, the web's own copy), so they
 * work offline. A pack is given as a MapLibre source URL (pmtiles://...).
 */
object MapStyles {
    const val MAP_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
    private const val OPENFREEMAP_TILES = "https://tiles.openfreemap.org/planet"
    /** Android's bundled glyphs; the web passes its own URL. */
    const val ANDROID_GLYPHS = "asset://glyphs/{fontstack}/{range}.pbf"
    private const val FONT = "NotoSans"

    /** Version 1.1.1 so the bbox is plain x,y; 512 px tiles halve the requests. Transparent outside the data. */
    private const val GEOPORTAL_ORTHO = "https://mapy.geoportal.gov.pl/wss/service/PZGIK/ORTO/WMS/StandardResolution" +
        "?SERVICE=WMS&REQUEST=GetMap&VERSION=1.1.1&LAYERS=Raster&STYLES=&FORMAT=image/png&TRANSPARENT=TRUE" +
        "&SRS=EPSG:3857&WIDTH=512&HEIGHT=512&BBOX={bbox-epsg-3857}"
    private const val SENTINEL = "https://tiles.maps.eox.at/wmts/1.0.0/s2cloudless-2025_3857/default/g/{z}/{y}/{x}.jpg"

    // Attributions are HTML: the links open from the app's own attribution dialog (MapAttribution).
    private const val ATTR_GEOPORTAL = "Ortofotomapa © <a href=\"https://www.geoportal.gov.pl\">GUGiK (geoportal.gov.pl)</a>"
    private const val ATTR_SENTINEL = "<a href=\"https://s2maps.eu\">Sentinel-2 cloudless 2025 by EOX IT Services GmbH</a>, " +
        "contains modified Copernicus Sentinel data 2025"
    private const val ATTR_OSM = "<a href=\"https://www.openstreetmap.org/copyright\">© OpenStreetMap contributors</a> · " +
        "<a href=\"https://openfreemap.org\">OpenFreeMap</a> · <a href=\"https://www.openmaptiles.org\">© OpenMapTiles</a>"

    /** Poland's extent, where the orthophoto is asked for at all. */
    private val POLAND = listOf(14.07, 48.99, 24.16, 54.84)

    private const val ATTR_OFFLINE_PHOTO = "Offline: <a href=\"https://s2maps.eu\">Sentinel-2 cloudless by EOX IT Services GmbH</a>, " +
        "contains modified Copernicus Sentinel data, <a href=\"https://creativecommons.org/licenses/by-nc-sa/4.0/\">CC BY-NC-SA 4.0</a>"
    private const val ATTR_OFFLINE_MAP = "Offline: <a href=\"https://www.openstreetmap.org/copyright\">© OpenStreetMap contributors (ODbL)</a> · " +
        "<a href=\"https://www.openmaptiles.org\">© OpenMapTiles</a>"

    /** What the map tab shows when a style's sources carry no attribution of their own yet. */
    val FALLBACK_ATTRIBUTION = listOf(ATTR_OSM)

    /**
     * Imagery alone, or with the OSM overlay when [hybrid]. [photoPacks] and [mapPacks] are the
     * downloaded packs (region id to file); [online] picks OpenFreeMap over the map packs.
     */
    fun imagery(
        hybrid: Boolean,
        online: Boolean = true,
        photoPacks: List<Pair<String, String>> = emptyList(),
        mapPacks: List<Pair<String, String>> = emptyList(),
        glyphs: String = ANDROID_GLYPHS,
    ): String = buildJsonObject {
        // The overlay's vector sources: OpenFreeMap online, otherwise each downloaded map pack.
        val vectors = when {
            !hybrid -> emptyList()
            online || mapPacks.isEmpty() -> listOf("osm" to null)
            else -> mapPacks.map { (id, f) -> "map-$id" to f }
        }
        put("version", 8)
        if (hybrid) put("glyphs", glyphs)
        putJsonObject("sources") {
            photoPacks.forEach { (id, f) ->
                putJsonObject("photo-$id") {
                    put("type", "raster")
                    put("url", f)
                    put("tileSize", 256)
                    put("attribution", ATTR_OFFLINE_PHOTO)
                }
            }
            putJsonObject("sentinel") {
                put("type", "raster")
                putJsonArray("tiles") { add(JsonPrimitive(SENTINEL)) }
                put("tileSize", 256)
                put("maxzoom", 15)
                put("attribution", ATTR_SENTINEL)
            }
            putJsonObject("ortho") {
                put("type", "raster")
                putJsonArray("tiles") { add(JsonPrimitive(GEOPORTAL_ORTHO)) }
                put("tileSize", 512)
                put("minzoom", 10)
                put("maxzoom", 20)
                put("bounds", JsonArray(POLAND.map { JsonPrimitive(it) }))
                put("attribution", ATTR_GEOPORTAL)
            }
            vectors.forEach { (source, f) ->
                putJsonObject(source) {
                    put("type", "vector")
                    put("url", f ?: OPENFREEMAP_TILES)
                    put("attribution", if (f == null) ATTR_OSM else ATTR_OFFLINE_MAP)
                }
            }
        }
        putJsonArray("layers") {
            add(layer("background", "background") { put("paint", obj("background-color" to JsonPrimitive("#1a1b20"))) })
            photoPacks.forEach { (id, _) -> add(layer("photo-$id", "raster") { put("source", "photo-$id") }) }
            add(layer("sentinel", "raster") { put("source", "sentinel") })
            add(layer("ortho", "raster") { put("source", "ortho") })
            // Layer by layer, each in every source, so roads of one region never cover names of another.
            overlay().forEach { l -> vectors.forEach { (source, _) -> add(inSource(l, source)) } }
        }
    }.toString()

    /**
     * The full map from downloaded packs, for when there is no network: a plain OpenMapTiles style
     * of our own (OpenFreeMap's style itself comes from the network).
     */
    fun offlineMap(mapPacks: List<Pair<String, String>>, glyphs: String = ANDROID_GLYPHS): String = buildJsonObject {
        put("version", 8)
        put("glyphs", glyphs)
        putJsonObject("sources") {
            mapPacks.forEach { (id, f) ->
                putJsonObject("map-$id") {
                    put("type", "vector")
                    put("url", f)
                    put("attribution", ATTR_OFFLINE_MAP)
                }
            }
        }
        putJsonArray("layers") {
            add(layer("background", "background") { put("paint", obj("background-color" to JsonPrimitive("#f2efe9"))) })
            map().forEach { l -> mapPacks.forEach { (id, _) -> add(inSource(l, "map-$id")) } }
        }
    }.toString()

    /** The layer for one of several sources of the same schema: its own id and source. */
    private fun inSource(l: JsonObject, source: String): JsonObject {
        if (l["source"] == null) return l
        val m = LinkedHashMap<String, JsonElement>(l)
        m["id"] = JsonPrimitive("${(l["id"] as JsonPrimitive).content}@$source")
        m["source"] = JsonPrimitive(source)
        return JsonObject(m)
    }

    /** A plain topographic map in the OpenMapTiles schema, for the offline packs. */
    private fun map(): List<JsonObject> {
        val name = JsonArray(listOf(JsonPrimitive("coalesce"), get("name:latin"), get("name")))
        val roadWidth = interpolate(10 to 0.6, 14 to 2.0, 18 to 10.0)
        fun fill(color: String, opacity: Double = 1.0) = obj("fill-color" to JsonPrimitive(color), "fill-opacity" to JsonPrimitive(opacity))
        fun line(color: String, width: JsonElement, dash: List<Int>? = null) = obj(
            *listOfNotNull(
                "line-color" to JsonPrimitive(color),
                "line-width" to width,
                dash?.let { "line-dasharray" to JsonArray(it.map { d -> JsonPrimitive(d) }) },
            ).toTypedArray(),
        )
        return listOf(
            vector("wood", "fill", "landcover", filter = match("class", "wood", "forest")) { put("paint", fill("#cfe3c0")) },
            vector("grass", "fill", "landcover", filter = match("class", "grass", "farmland", "wetland")) { put("paint", fill("#e6efd8", 0.7)) },
            vector("residential", "fill", "landuse", filter = match("class", "residential", "suburb", "neighbourhood")) { put("paint", fill("#e6e0d8")) },
            vector("park", "fill", "park") { put("paint", fill("#d4e6c3", 0.8)) },
            vector("water", "fill", "water") { put("paint", fill("#a8c8e6")) },
            vector("waterway", "line", "waterway") { put("paint", line("#a8c8e6", interpolate(8 to 0.5, 14 to 2.0, 18 to 6.0))) },
            vector("contour-boundary", "line", "boundary", filter = buildJsonArray {
                add(JsonPrimitive("<=")); add(get("admin_level")); add(JsonPrimitive(4))
            }) { put("paint", line("#8d8aa0", JsonPrimitive(1.2), listOf(4, 2))) },
            vector("building", "fill", "building", minzoom = 13) { put("paint", fill("#d6cbc1")) },
            vector("track", "line", "transportation", minzoom = 12, filter = match("class", "track", "path")) {
                put("paint", line("#9a7b4f", JsonPrimitive(1.0), listOf(3, 2)))
            },
            vector("rail", "line", "transportation", filter = match("class", "rail", "transit")) {
                put("paint", line("#9b9b9b", JsonPrimitive(1.2), listOf(4, 3)))
            },
            vector("minor-road", "line", "transportation", minzoom = 11, filter = match("class", "minor", "service")) {
                put("paint", line("#ffffff", roadWidth))
            },
            vector("road", "line", "transportation", filter = match("class", "secondary", "tertiary")) { put("paint", line("#fde9a8", roadWidth)) },
            vector("main-road", "line", "transportation", filter = match("class", "motorway", "trunk", "primary")) { put("paint", line("#f6b26b", roadWidth)) },
            vector("road-name", "symbol", "transportation_name", minzoom = 13) {
                put("layout", obj(
                    "symbol-placement" to JsonPrimitive("line"),
                    "text-field" to name,
                    "text-font" to JsonArray(listOf(JsonPrimitive(FONT))),
                    "text-size" to JsonPrimitive(11),
                ))
                put("paint", obj("text-color" to JsonPrimitive("#444444"), "text-halo-color" to JsonPrimitive("#ffffff"), "text-halo-width" to JsonPrimitive(1.2)))
            },
            vector("place", "symbol", "place") {
                put("layout", obj(
                    "text-field" to name,
                    "text-font" to JsonArray(listOf(JsonPrimitive(FONT))),
                    "text-size" to interpolate(6 to 11.0, 12 to 14.0, 15 to 16.0),
                ))
                put("paint", obj("text-color" to JsonPrimitive("#222222"), "text-halo-color" to JsonPrimitive("#ffffff"), "text-halo-width" to JsonPrimitive(1.4)))
            },
        )
    }

    /** The OSM layers drawn over the imagery: what helps to find a range and a target, kept thin. */
    private fun overlay(): List<JsonObject> {
        val name = JsonArray(listOf(JsonPrimitive("coalesce"), get("name:latin"), get("name")))
        val roadWidth = interpolate(12 to 0.8, 16 to 3.0, 19 to 8.0)
        return listOf(
            vector("buildings", "line", "building", minzoom = 14) {
                put("paint", obj("line-color" to JsonPrimitive("#ffd180"), "line-width" to JsonPrimitive(1), "line-opacity" to JsonPrimitive(0.8)))
            },
            vector("tracks", "line", "transportation", minzoom = 12, filter = match("class", "track", "path")) {
                put("paint", obj("line-color" to JsonPrimitive("#ffe082"), "line-width" to JsonPrimitive(1.2), "line-dasharray" to JsonArray(listOf(JsonPrimitive(3), JsonPrimitive(2)))))
            },
            vector("minor-roads", "line", "transportation", minzoom = 11, filter = match("class", "minor", "service")) {
                put("paint", obj("line-color" to JsonPrimitive("#ffffff"), "line-width" to roadWidth, "line-opacity" to JsonPrimitive(0.85)))
            },
            vector("roads", "line", "transportation", filter = match("class", "motorway", "trunk", "primary", "secondary", "tertiary")) {
                put("paint", obj("line-color" to JsonPrimitive("#ffca28"), "line-width" to roadWidth))
            },
            vector("road-names", "symbol", "transportation_name", minzoom = 13) {
                put("layout", obj(
                    "symbol-placement" to JsonPrimitive("line"),
                    "text-field" to name,
                    "text-font" to JsonArray(listOf(JsonPrimitive(FONT))),
                    "text-size" to JsonPrimitive(12),
                ))
                put("paint", halo())
            },
            vector("places", "symbol", "place") {
                put("layout", obj(
                    "text-field" to name,
                    "text-font" to JsonArray(listOf(JsonPrimitive(FONT))),
                    "text-size" to interpolate(6 to 11.0, 12 to 14.0, 15 to 16.0),
                ))
                put("paint", halo())
            },
        )
    }

    private fun halo() = obj(
        "text-color" to JsonPrimitive("#ffffff"),
        "text-halo-color" to JsonPrimitive("#000000"),
        "text-halo-width" to JsonPrimitive(1.4),
    )

    private fun layer(id: String, type: String, extra: MutableMap<String, JsonElement>.() -> Unit): JsonObject {
        val m = linkedMapOf<String, JsonElement>("id" to JsonPrimitive(id), "type" to JsonPrimitive(type))
        m.extra()
        return JsonObject(m)
    }

    private fun vector(
        id: String,
        type: String,
        sourceLayer: String,
        minzoom: Int? = null,
        filter: JsonElement? = null,
        extra: MutableMap<String, JsonElement>.() -> Unit,
    ) = layer(id, type) {
        put("source", JsonPrimitive("osm"))
        put("source-layer", JsonPrimitive(sourceLayer))
        minzoom?.let { put("minzoom", JsonPrimitive(it)) }
        filter?.let { put("filter", it) }
        extra()
    }

    private fun MutableMap<String, JsonElement>.put(key: String, value: String) = put(key, JsonPrimitive(value))

    private fun obj(vararg pairs: Pair<String, JsonElement>) = JsonObject(linkedMapOf(*pairs))

    private fun get(key: String) = JsonArray(listOf(JsonPrimitive("get"), JsonPrimitive(key)))

    /** True when the feature's [key] is one of [values]. */
    private fun match(key: String, vararg values: String) = buildJsonArray {
        add(JsonPrimitive("match"))
        add(get(key))
        add(JsonArray(values.map { JsonPrimitive(it) }))
        add(JsonPrimitive(true))
        add(JsonPrimitive(false))
    }

    private fun interpolate(vararg stops: Pair<Int, Double>) = buildJsonArray {
        add(JsonPrimitive("interpolate"))
        add(JsonArray(listOf(JsonPrimitive("linear"))))
        add(JsonArray(listOf(JsonPrimitive("zoom"))))
        stops.forEach { (z, v) -> add(JsonPrimitive(z)); add(JsonPrimitive(v)) }
    }
}
