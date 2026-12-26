package pl.ballistics.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * The part of the data that is synced and backed up, as on Android (Repository.encodeShared): everything but what
 * stays on the device (the conditions with the current target, the saved targets and the rifle picked).
 *
 * The web shares the Android data model ([AppData]), but a page in a browser can be an older version kept in its cache
 * while the phone already writes a newer field. So that a copy written from the web never resets such a field, it is
 * written as a three-way merge: [base] is the last copy read from the cloud or an import file (with every field it
 * had), [baseline] is how this version reads that copy, and [mine] is what it holds now. Only what differs between
 * [baseline] and [mine] is written over [base]; rifles and loads are matched by id, a new one goes as this version
 * writes it, and one deleted here is dropped.
 */
object SharedData {
    val LOCAL_KEYS = setOf("activeWeaponId", "conditions", "targets", "activeTargetId")

    fun shared(o: JsonObject): JsonObject = JsonObject(o - LOCAL_KEYS)

    fun merge(base: JsonObject?, baseline: JsonObject?, mine: JsonObject): JsonObject {
        if (base == null || baseline == null) return mine
        val out = base.toMutableMap()
        for ((key, value) in mine) {
            out[key] = when (key) {
                "weapons", "ammo" -> list(base[key], baseline[key], value)
                "ui" -> obj(base[key] as? JsonObject, baseline[key] as? JsonObject, value as? JsonObject) ?: value
                else -> if (baseline[key] == value && key in base) base.getValue(key) else value
            }
        }
        return JsonObject(out)
    }

    private fun obj(base: JsonObject?, baseline: JsonObject?, mine: JsonObject?): JsonObject? {
        if (mine == null) return null
        if (base == null || baseline == null) return mine
        val out = base.toMutableMap()
        for ((key, value) in mine) if (baseline[key] != value || key !in base) out[key] = value
        return JsonObject(out)
    }

    private fun list(base: JsonElement?, baseline: JsonElement?, mine: JsonElement): JsonElement {
        val items = (mine as? JsonArray) ?: return mine
        val baseById = byId(base)
        val baselineById = byId(baseline)
        return JsonArray(
            items.map { item ->
                val o = item as? JsonObject ?: return@map item
                val id = id(o) ?: return@map item
                obj(baseById[id], baselineById[id], o) ?: o
            },
        )
    }

    fun byId(list: JsonElement?): Map<String, JsonObject> =
        (list as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { o -> id(o)?.let { it to o } }.toMap()

    fun id(o: JsonObject): String? = (o["id"] as? JsonPrimitive)?.contentOrNull

    /**
     * The base after the first merge with the cloud on this device: the cloud's copy, plus the rifles and loads kept
     * from this device's old base (so Android fields of profiles imported here before are not lost).
     */
    fun firstMergeBase(cloud: JsonObject, old: JsonObject?, keptWeapons: Set<String>, keptAmmo: Set<String>): JsonObject {
        if (old == null) return cloud
        fun add(key: String, kept: Set<String>): JsonArray {
            val cloudList = (cloud[key] as? JsonArray).orEmpty()
            val ids = byId(JsonArray(cloudList)).keys
            return JsonArray(cloudList + byId(old[key]).filter { (id, _) -> id in kept && id !in ids }.values)
        }
        return JsonObject(cloud + mapOf("weapons" to add("weapons", keptWeapons), "ammo" to add("ammo", keptAmmo)))
    }
}
