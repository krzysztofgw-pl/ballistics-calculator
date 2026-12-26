package pl.ballistics.web

import pl.ballistics.core.SharedData
import kotlinx.browser.localStorage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.js.Date

/** The app data, kept in the browser's local storage on this device. */
object Store {
    private const val KEY = "ballistics.data"
    private const val BASE_KEY = "ballistics.syncBase"

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val compact = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
    }

    var data: AppData = load()
        private set

    private val listeners = mutableListOf<() -> Unit>()

    /** Called after each change until the screen that registered it closes (see [clearListeners]). */
    fun onChange(listener: () -> Unit) {
        listeners += listener
    }

    fun clearListeners() = listeners.clear()

    /**
     * The last copy read from the cloud or an import file, shared part only and with every field Android wrote, so a
     * copy written from here keeps what this version does not know (see [SharedData]); null until there is one.
     */
    var base: JsonObject? = localStorage.getItem(BASE_KEY)?.let { runCatching { json.parseToJsonElement(it) as JsonObject }.getOrNull() }
        private set

    /** Called after a change to the synced part (rifles, loads, settings), not to the conditions or targets. */
    var onSharedChange: (() -> Unit)? = null

    fun update(change: (AppData) -> AppData) {
        val next = change(data)
        if (next == data) return
        // Only a change to what is synced counts as an edit for the newer-copy-wins rule (as on Android).
        val sharedChanged = sharedOf(next) != sharedOf(data)
        data = if (sharedChanged) next.copy(modifiedAt = Date.now().toLong()) else next
        save()
        listeners.toList().forEach { it() }
        if (sharedChanged) onSharedChange?.invoke()
    }

    fun updateConditions(change: (Conditions) -> Conditions) = update { it.copy(conditions = change(it.conditions)) }

    /** An import file: everything is replaced, and the file's synced part becomes the base. */
    fun replace(imported: AppData, raw: JsonObject?) {
        setBase(raw?.let(SharedData::shared))
        update { imported }
    }

    /**
     * A cloud copy: its rifles, loads and settings with this device's conditions, targets and rifle picked. With
     * [modifiedAt] (a merge made here) the result counts as a new edit; otherwise it keeps the cloud's time.
     */
    fun applyRemote(remote: AppData, raw: JsonObject, modifiedAt: Long? = null) {
        setBase(SharedData.shared(raw))
        data = remote.withLocal(data).let { if (modifiedAt != null) it.copy(modifiedAt = modifiedAt) else it }
        save()
        listeners.toList().forEach { it() }
    }

    /** The synced part to upload, as a merge over [base] so Android-only fields stay (see [SharedData]). */
    fun encodeShared(d: AppData = data): String {
        val mine = SharedData.shared(json.encodeToJsonElement(AppData.serializer(), d) as JsonObject)
        val baseline = base?.let { b -> decodeObject(b)?.let { SharedData.shared(json.encodeToJsonElement(AppData.serializer(), it) as JsonObject) } }
        return compact.encodeToString(JsonObject.serializer(), SharedData.merge(base, baseline, mine))
    }

    /** After an upload the copy in the cloud is the new base. */
    fun uploaded(text: String) = setBase(parseObject(text))

    private fun setBase(b: JsonObject?) {
        base = b
        if (b == null) localStorage.removeItem(BASE_KEY) else localStorage.setItem(BASE_KEY, compact.encodeToString(JsonObject.serializer(), b))
    }

    private fun save() = localStorage.setItem(KEY, encode(data))

    private fun sharedOf(d: AppData) = d.copy(conditions = Conditions(), targets = emptyList(), activeTargetId = null, activeWeaponId = null, modifiedAt = 0)

    fun parseObject(text: String): JsonObject? = runCatching { DataMigration.migrate(json.parseToJsonElement(text)) as JsonObject }.getOrNull()

    private fun decodeObject(o: JsonObject): AppData? = runCatching { json.decodeFromJsonElement(AppData.serializer(), o) }.getOrNull()

    private var cacheKey: Any? = null
    private var cached: CalcResult? = null

    /** The table solution for the active rifle; solved again only when its inputs change. */
    val result: CalcResult
        get() {
            val weapon = data.activeWeapon
            val ammo = weapon?.let { data.ammoFor(it) }
            val c = data.conditions
            // Only the target screen reads these, and it solves for them itself.
            val key = Triple(weapon, ammo, c.copy(targetRangeM = "", targetMoving = false, targetSpeedMps = "", targetDirectionDeg = ""))
            if (key != cacheKey || cached == null) {
                cached = Calculator.calculate(weapon, ammo, c)
                cacheKey = key
            }
            return cached!!
        }

    fun encode(data: AppData): String = json.encodeToString(AppData.serializer(), data)

    /** Reads saved or imported data, older formats included (see [DataMigration]); null when it can't be read. */
    fun decode(text: String): AppData? = runCatching {
        json.decodeFromJsonElement(AppData.serializer(), DataMigration.migrate(json.parseToJsonElement(text))).copy(version = AppData.CURRENT_VERSION)
    }.getOrNull()

    private fun load(): AppData = localStorage.getItem(KEY)?.let { decode(it) } ?: AppData.sample()
}
