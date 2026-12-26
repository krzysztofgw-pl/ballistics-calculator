package pl.ballistics.web

import pl.ballistics.core.*
import kotlinx.browser.localStorage
import kotlinx.browser.window
import pl.ballistics.core.Bullet
import pl.ballistics.core.BulletBundle
import pl.ballistics.core.Cartridges
import pl.ballistics.core.FactoryLoad
import pl.ballistics.core.FactoryLoads
import pl.ballistics.core.Units
import pl.ballistics.core.fixed
import kotlin.js.Date
import kotlin.math.round

/**
 * The community bullet database, as on Android: the snapshot built into the site (bullets.json next to app.js, cached
 * for offline use), replaced by a newer bundle downloaded at most once a day from the database's own Pages site, which
 * is on the same origin as this app. Failures leave what we had.
 */
object BulletLibrary {
    /** Where the community database publishes its bundle; see https://github.com/krzysztofgw-pl/ballistics-bullets. */
    private const val BUNDLE_URL = "https://krzysztofgw-pl.github.io/ballistics-bullets/v1/bullets.json"
    private const val CACHE_KEY = "ballistics.bullets"
    private const val CHECKED_KEY = "ballistics.bulletsCheckedAt"
    private const val REFRESH_MS = 24 * 3600 * 1000.0

    /** The newest database known; null until the snapshot has loaded. */
    var bundle: BulletBundle? = null
        private set

    /** Factory loads point at bullets of the built-in snapshot by id, so a database change cannot break them. */
    var factoryLoads: List<FactoryLoad> = emptyList()
        private set

    /** All bullets still made, ordered by caliber, maker and weight. */
    val bullets: List<Bullet> get() = bundle?.current.orEmpty()

    fun start() {
        localStorage.getItem(CACHE_KEY)?.let { BulletBundle.parse(it) }?.let(::offer)
        fetchText("bullets.json") { text ->
            val snapshot = BulletBundle.parse(text) ?: return@fetchText
            factoryLoads = runCatching { FactoryLoads.from(snapshot) }.getOrDefault(emptyList())
            offer(snapshot)
            refresh()
        }
    }

    private fun refresh() {
        val checked = localStorage.getItem(CHECKED_KEY)?.toDoubleOrNull() ?: 0.0
        if (Date.now() - checked < REFRESH_MS) return
        fetchText(BUNDLE_URL) { text ->
            localStorage.setItem(CHECKED_KEY, Date.now().toString())
            val downloaded = BulletBundle.parse(text) ?: return@fetchText
            if (downloaded.version >= (bundle?.version ?: 0)) {
                localStorage.setItem(CACHE_KEY, text)
                offer(downloaded)
            }
        }
    }

    private fun offer(b: BulletBundle) {
        if (b.version > (bundle?.version ?: -1)) bundle = b
    }

    private fun fetchText(url: String, onText: (String) -> Unit) {
        window.fetch(url).then { r -> if (r.ok) r.text().then { onText(it) } else null }.catch { null }
    }
}

private fun fmt(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else v.toString()

/** Fills a load from a bullet, preferring the G7 BC for modern long boat-tails (as on Android). */
fun AmmoProfile.withBullet(bullet: Bullet): AmmoProfile {
    val useG7 = bullet.g7 != null
    return copy(
        name = bullet.label,
        dragType = if (useG7) DragType.G7 else DragType.G1,
        bc = fixed(if (useG7) bullet.g7!! else bullet.g1!!, 3),
        bcByModel = listOfNotNull(
            bullet.g1?.let { DragType.G1 to fixed(it, 3) },
            bullet.g7?.let { DragType.G7 to fixed(it, 3) },
        ).toMap(),
        massGr = fmt(bullet.massGr),
        diameterMm = fixed(bullet.diameterIn * Units.INCH * 1000, 2),
        lengthMm = bullet.lengthIn?.let { fixed(it * Units.INCH * 1000, 1) } ?: "",
    )
}

fun AmmoProfile.withFactoryLoad(load: FactoryLoad): AmmoProfile =
    withBullet(load.bullet).copy(
        name = load.label,
        cartridge = load.cartridge,
        muzzleVelocity = fixed(load.muzzleVelocityMps, 0),
        testBarrelCm = fmt(round(load.testBarrelCm * 10) / 10.0),
        powderReferenceTemp = "21",
    )

/** A bullet for a handload: the velocity of a factory load it replaces no longer applies. */
fun AmmoProfile.withHandloadBullet(bullet: Bullet): AmmoProfile =
    withBullet(bullet).let { if (testBarrelCm.isNotBlank()) it.copy(muzzleVelocity = "", testBarrelCm = "") else it }

/** Keeps the load's cartridge when it still fits a bullet of [diameterIn]; an unknown typed name is kept as is. */
fun AmmoProfile.cartridgeFor(diameterIn: Double): String {
    val known = Cartridges.find(cartridge) ?: return cartridge
    return if (Cartridges.sameDiameter(known.bulletDiameterIn, diameterIn)) cartridge else ""
}

/** The cartridges the library has bullets for, by bullet diameter. */
fun bulletFilters(bullets: List<Bullet>): List<String> {
    val diameters = bullets.map { it.diameterIn }.distinct()
    return Cartridges.all.filter { c -> diameters.any { Cartridges.sameDiameter(it, c.bulletDiameterIn) } }
        .sortedBy { it.bulletDiameterIn }
        .map { it.name }
}
