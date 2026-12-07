package pl.ballistics.app.data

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
 * Each source carries its attribution, which MapLibre shows behind the (i) in the corner.
 */
object MapStyles {
    const val MAP_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
    private const val OPENFREEMAP_TILES = "https://tiles.openfreemap.org/planet"
    private const val OPENFREEMAP_GLYPHS = "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf"

    /** Version 1.1.1 so the bbox is plain x,y; 512 px tiles halve the requests. Transparent outside the data. */
    private const val GEOPORTAL_ORTHO = "https://mapy.geoportal.gov.pl/wss/service/PZGIK/ORTO/WMS/StandardResolution" +
        "?SERVICE=WMS&REQUEST=GetMap&VERSION=1.1.1&LAYERS=Raster&STYLES=&FORMAT=image/png&TRANSPARENT=TRUE" +
        "&SRS=EPSG:3857&WIDTH=512&HEIGHT=512&BBOX={bbox-epsg-3857}"
    private const val SENTINEL = "https://tiles.maps.eox.at/wmts/1.0.0/s2cloudless-2024_3857/default/g/{z}/{y}/{x}.jpg"

    private const val ATTR_GEOPORTAL = "Ortofotomapa © GUGiK (geoportal.gov.pl)"
    private const val ATTR_SENTINEL = "Sentinel-2 cloudless 2024 by EOX IT Services GmbH (s2maps.eu), contains modified Copernicus Sentinel data 2024"
    private const val ATTR_OSM = "© OpenStreetMap contributors · OpenFreeMap · OpenMapTiles"

    /** Poland's extent, where the orthophoto is asked for at all. */
    private val POLAND = listOf(14.07, 48.99, 24.16, 54.84)

    /** Imagery alone, or with the OSM overlay when [hybrid]. */
    fun imagery(hybrid: Boolean): String = buildJsonObject {
        put("version", 8)
        if (hybrid) put("glyphs", OPENFREEMAP_GLYPHS)
        putJsonObject("sources") {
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
            if (hybrid) {
                putJsonObject("osm") {
                    put("type", "vector")
                    put("url", OPENFREEMAP_TILES)
                    put("attribution", ATTR_OSM)
                }
            }
        }
        putJsonArray("layers") {
            add(layer("background", "background") { put("paint", obj("background-color" to JsonPrimitive("#1a1b20"))) })
            add(layer("sentinel", "raster") { put("source", "sentinel") })
            add(layer("ortho", "raster") { put("source", "ortho") })
            if (hybrid) overlay().forEach { add(it) }
        }
    }.toString()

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
                    "text-font" to JsonArray(listOf(JsonPrimitive("Noto Sans Regular"))),
                    "text-size" to JsonPrimitive(12),
                ))
                put("paint", halo())
            },
            vector("places", "symbol", "place") {
                put("layout", obj(
                    "text-field" to name,
                    "text-font" to JsonArray(listOf(JsonPrimitive("Noto Sans Regular"))),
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
