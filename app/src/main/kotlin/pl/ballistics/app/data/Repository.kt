package pl.ballistics.app.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * What stays on this phone only, never backed up or synced: the conditions (weather, the target being set up), the
 * range-card targets and which rifle is picked. Only rifles, loads and settings are worth a backup (Krzysiek, 2026-12-26).
 */
@Serializable
data class LocalData(
    val activeWeaponId: String? = null,
    val conditions: Conditions = Conditions(),
    val targets: List<SavedTarget> = emptyList(),
    val activeTargetId: String? = null,
)

fun AppData.localData() = LocalData(activeWeaponId, conditions, targets, activeTargetId)

/** [this] with what [local] keeps on this phone. */
fun AppData.withLocal(local: LocalData) = copy(
    activeWeaponId = local.activeWeaponId?.takeIf { id -> weapons.any { it.id == id } } ?: activeWeaponId ?: weapons.firstOrNull()?.id,
    conditions = local.conditions,
    targets = local.targets,
    activeTargetId = local.activeTargetId?.takeIf { id -> local.targets.any { it.id == id } },
)

/** The part that is backed up and synced: everything but [LocalData]; equal when nothing worth a backup changed. */
fun AppData.shared() = copy(activeWeaponId = null, conditions = Conditions(), targets = emptyList(), activeTargetId = null, modifiedAt = 0)

/**
 * Stores [AppData] as JSON in SharedPreferences. Rifles, loads and settings go to `profile`, which Android Auto Backup
 * copies to the user's Google account and restores on a new phone; [LocalData] goes to `session`, which it leaves out.
 */
class Repository(context: Context) {
    private val prefs = context.getSharedPreferences("profile", Context.MODE_PRIVATE)
    private val session = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    private var savedShared: String? = null
    private var savedLocal: String? = null

    fun load(): AppData {
        val profile = prefs.getString(KEY_DATA, null)?.let { decode(it) }
            ?: prefs.getString(KEY_LEGACY, null)?.let { migrateLegacy(it) }
            ?: AppData.sample()
        // Until the first save after the split, the conditions and targets are still in the profile.
        val local = session.getString(KEY_DATA, null)?.let { decodeLocal(it) } ?: profile.localData()
        return profile.withLocal(local)
    }

    /** Writes only the part that changed, so moving the wind or the distance never touches the backed-up file. */
    fun save(data: AppData) {
        val shared = encodeShared(data)
        if (shared != savedShared) {
            prefs.edit().putString(KEY_DATA, shared).remove(KEY_LEGACY).apply()
            savedShared = shared
        }
        val local = compact.encodeToString(LocalData.serializer(), data.localData())
        if (local != savedLocal) {
            session.edit().putString(KEY_DATA, local).apply()
            savedLocal = local
        }
    }

    companion object {
        private const val KEY_DATA = "data"
        private const val KEY_LEGACY = "inputs"

        /** The keys of [LocalData], left out of the backed-up and synced copy. */
        private val LOCAL_KEYS = setOf("activeWeaponId", "conditions", "targets", "activeTargetId")

        private val compact = Json {
            ignoreUnknownKeys = true
            // An enum value this version doesn't know (from a newer app) reads as the field's default instead of failing the whole copy.
            coerceInputValues = true
            encodeDefaults = true
        }

        /** The same, indented: export files are meant to be readable. */
        private val json = Json(compact) { prettyPrint = true }

        /** Everything, for an export file. */
        fun encode(data: AppData): String = json.encodeToString(AppData.serializer(), data)

        /** Rifles, loads and settings only, for this phone's backed-up file and the cloud. */
        fun encodeShared(data: AppData): String {
            val full = compact.encodeToJsonElement(AppData.serializer(), data) as JsonObject
            return compact.encodeToString(JsonElement.serializer(), JsonObject(full - LOCAL_KEYS))
        }

        /** The copy still holds conditions or targets, as saved before they stayed on the phone. */
        fun hasLocalPart(text: String): Boolean =
            runCatching { (compact.parseToJsonElement(text) as JsonObject).keys.any { it in LOCAL_KEYS } }.getOrDefault(false)

        private fun decodeLocal(text: String): LocalData? = runCatching {
            val o = compact.parseToJsonElement(text) as JsonObject
            val migrated = (o["conditions"] as? JsonObject)?.let { JsonObject(o + ("conditions" to DataMigration.conditions(it))) } ?: o
            compact.decodeFromJsonElement(LocalData.serializer(), migrated)
        }.getOrNull()

        /** Reads data from this phone, the cloud or an export file, older formats included; null when it can't be read. */
        fun decode(text: String): AppData? = runCatching {
            json.decodeFromJsonElement(AppData.serializer(), DataMigration.migrate(json.parseToJsonElement(text))).copy(version = AppData.CURRENT_VERSION)
        }.getOrNull()

        /** Version 0.1 kept a single flat form; split it into one rifle and one load. */
        private fun migrateLegacy(text: String): AppData? = runCatching {
            val o = json.parseToJsonElement(text) as JsonObject
            fun s(key: String, default: String) = o[key]?.jsonPrimitive?.contentOrNull ?: default
            fun b(key: String, default: Boolean) = o[key]?.jsonPrimitive?.booleanOrNull ?: default
            val ammo = AmmoProfile(
                name = "My load",
                dragType = runCatching { DragType.valueOf(s("dragType", "G7")) }.getOrDefault(DragType.G7),
                bc = s("bc", "0.243"),
                customCurve = s("customCurve", ""),
                massGr = s("massGr", "175"),
                diameterMm = s("diameterMm", "7.82"),
                lengthMm = s("lengthMm", ""),
                muzzleVelocity = s("muzzleVelocity", "790"),
                powderSensitivity = s("powderSensitivity", "").takeIf { it.toDoubleOrNull() != 0.0 }.orEmpty(),
                powderReferenceTemp = s("powderReferenceTemp", "15"),
            )
            val weapon = WeaponProfile(
                name = "My rifle",
                twistIn = s("twistIn", "10"),
                rightHandTwist = b("rightHandTwist", true),
                turretUnit = if (s("angularUnit", "MRAD") == "MOA") TurretUnit.MOA else TurretUnit.MRAD,
                clickValue = s("clickValue", "0.1"),
                sightHeightCm = s("sightHeightCm", "4.5"),
                zeroRangeM = s("zeroRangeM", "100"),
                zeroTemperatureC = s("zeroTemperatureC", "15"),
                zeroPressureHpa = s("zeroPressureHpa", "1013.25"),
                ammoId = ammo.id,
            )
            // Conditions used the same field names, so they decode directly.
            val conditions = json.decodeFromJsonElement(Conditions.serializer(), DataMigration.conditions(o))
            AppData(weapons = listOf(weapon), ammo = listOf(ammo), activeWeaponId = weapon.id, conditions = conditions)
        }.getOrNull()
    }
}
