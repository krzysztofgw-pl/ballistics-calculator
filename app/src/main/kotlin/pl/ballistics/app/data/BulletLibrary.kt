package pl.ballistics.app.data

import androidx.annotation.StringRes
import pl.ballistics.app.R
import pl.ballistics.core.Units
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

typealias Bullet = pl.ballistics.core.Bullet
typealias BulletBundle = pl.ballistics.core.BulletBundle
typealias FactoryLoad = pl.ballistics.core.FactoryLoad

private fun fmt(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else v.toString()

private fun num(v: Double, decimals: Int) = String.format(Locale.US, "%.${decimals}f", v)

/** Fills an ammo profile from a bullet, preferring the G7 BC for modern long boat-tails. */
fun AmmoProfile.withBullet(bullet: Bullet): AmmoProfile {
    val useG7 = bullet.g7 != null
    return copy(
        name = bullet.label,
        dragType = if (useG7) DragType.G7 else DragType.G1,
        bc = num(if (useG7) bullet.g7!! else bullet.g1!!, 3),
        bcByModel = listOfNotNull(
            bullet.g1?.let { DragType.G1 to num(it, 3) },
            bullet.g7?.let { DragType.G7 to num(it, 3) },
        ).toMap(),
        massGr = fmt(bullet.massGr),
        diameterMm = num(bullet.diameterIn * Units.INCH * 1000, 2),
        lengthMm = bullet.lengthIn?.let { num(it * Units.INCH * 1000, 1) } ?: "",
    )
}

fun AmmoProfile.withFactoryLoad(load: FactoryLoad): AmmoProfile =
    withBullet(load.bullet).copy(
        name = load.label,
        cartridge = load.cartridge,
        muzzleVelocity = num(load.muzzleVelocityMps, 0),
        testBarrelCm = fmt(Math.round(load.testBarrelCm * 10) / 10.0),
        powderReferenceTemp = "21",
    )

/** A bullet for a handload: the velocity of a factory load it replaces no longer applies. */
fun AmmoProfile.withHandloadBullet(bullet: Bullet): AmmoProfile =
    withBullet(bullet).let { if (testBarrelCm.isNotBlank()) it.copy(muzzleVelocity = "", testBarrelCm = "") else it }

object BulletLibrary {
    /** Where the community database publishes its bundle; see https://github.com/krzysztofgw-pl/ballistics-bullets. */
    const val BUNDLE_URL = "https://krzysztofgw-pl.github.io/ballistics-bullets/v1/bullets.json"
    private const val CACHE = "bullets.json"
    private const val REFRESH_MS = 24 * 3600 * 1000L

    /** The snapshot of the database shipped with this build, for use offline and before the first download. */
    private val bundled: BulletBundle by lazy {
        val stream = checkNotNull(BulletLibrary::class.java.getResourceAsStream("/bullets.json")) { "bullets.json missing" }
        checkNotNull(BulletBundle.parse(stream.bufferedReader().use { it.readText() })) { "bullets.json invalid" }
    }

    private val _state = MutableStateFlow(bundled)
    /** The newest database known: the bundled one, a downloaded one, or a cached download. */
    val state: StateFlow<BulletBundle> = _state.asStateFlow()

    /** All bullets still made, ordered by caliber, maker and weight. */
    val bullets: List<Bullet> get() = _state.value.current

    /**
     * Uses the cached download when it is newer than the bundled snapshot, then
     * downloads the database again at most once a day. Failures leave what we had.
     */
    suspend fun refresh(context: Context) = withContext(Dispatchers.IO) {
        val cache = File(context.filesDir, CACHE)
        runCatching { BulletBundle.parse(cache.readText()) }.getOrNull()?.let(::offer)
        if (cache.exists() && System.currentTimeMillis() - cache.lastModified() < REFRESH_MS) return@withContext
        if (Stealth.blocksNetwork) return@withContext
        runCatching {
            val text = download()
            val bundle = BulletBundle.parse(text) ?: return@runCatching
            if (bundle.version >= _state.value.version) {
                cache.writeText(text)
                offer(bundle)
            } else {
                cache.setLastModified(System.currentTimeMillis())
            }
        }
    }

    private fun offer(bundle: BulletBundle) {
        if (bundle.version > _state.value.version) _state.value = bundle
    }

    private fun download(): String {
        Stealth.checkNetwork()
        val connection = URL(BUNDLE_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 20_000
        try {
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    /** Factory loads point at bullets of the bundled snapshot by id, so a database change cannot break them. */
    val factoryLoads: List<FactoryLoad> by lazy { pl.ballistics.core.FactoryLoads.from(bundled) }
}

/** Typical rail-top height above the bore axis; a starting point, not a measurement. */
enum class RailPlatform(@StringRes val label: Int, val railAboveBoreMm: Double?) {
    BOLT_PICATINNY(R.string.rail_bolt_picatinny, 16.0),
    BOLT_BASES(R.string.rail_bolt_weaver, 13.0),
    AR15(R.string.rail_ar15, 28.0),
    CUSTOM(R.string.rail_custom, null),
}
