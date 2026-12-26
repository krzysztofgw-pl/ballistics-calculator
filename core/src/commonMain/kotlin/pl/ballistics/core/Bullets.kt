package pl.ballistics.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.round

/*
 * The community bullet database (its bundle format), factory loads and cartridges: shared by the Android app and
 * the web version, which each load and cache the bundle in their own way.
 */

/**
 * Catalogue bullet data as published by the manufacturers (BC in lb/in²,
 * dimensions in inches). Lengths are approximate: measure your bullets with a
 * caliper for the best stability and spin-drift estimates.
 *
 * @param twistIn fastest recommended twist, inches per turn, when the maker publishes it.
 */
data class Bullet(
    val maker: String,
    val name: String,
    val diameterIn: Double,
    val massGr: Double,
    val g1: Double?,
    val g7: Double?,
    val lengthIn: Double? = null,
    val twistIn: Double? = null,
    val source: String = "",
    /** Stable key in the community database, e.g. `hornady-eld-match-264-147`. */
    val id: String = "",
    val discontinued: Boolean = false,
) {
    val label: String get() = "$maker $name ${caliber(diameterIn)} ${fmt(massGr)} gr"
}

/**
 * One published version of the community bullet database
 * (https://github.com/krzysztofgw-pl/ballistics-bullets, format 1).
 */
class BulletBundle(val version: Long, val bullets: List<Bullet>) {
    /** What the picker offers: discontinued bullets stay only so that lookups by id keep working. */
    val current: List<Bullet> by lazy { bullets.filterNot { it.discontinued } }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Null for anything that is not a usable format-1 bundle, so a bad download is ignored. */
        fun parse(text: String): BulletBundle? = runCatching {
            val file = json.decodeFromString(BundleFile.serializer(), text)
            if (file.format != 1) return null
            val bullets = file.bullets.mapNotNull { it.toBullet() }
                .sortedWith(compareBy({ it.diameterIn }, { it.maker }, { it.massGr }, { it.name }))
            bullets.takeIf { it.isNotEmpty() }?.let { BulletBundle(file.version, it) }
        }.getOrNull()
    }
}

@Serializable
private class BundleFile(val format: Int, val version: Long, val bullets: List<BundleBullet>)

@Serializable
private class BundleBullet(
    val maker: String,
    val id: String,
    val name: String,
    @SerialName("diameter_in") val diameterIn: Double,
    @SerialName("weight_gr") val weightGr: Double,
    val bc: Map<String, Double> = emptyMap(),
    @SerialName("length_in") val lengthIn: Double? = null,
    @SerialName("twist_in") val twistIn: Double? = null,
    val source: BundleSource? = null,
    val discontinued: Boolean = false,
) {
    fun toBullet(): Bullet? {
        val g1 = bc["g1"]
        val g7 = bc["g7"]
        if (g1 == null && g7 == null) return null
        return Bullet(maker, name, diameterIn, weightGr, g1, g7, lengthIn, twistIn, source?.ref.orEmpty(), id, discontinued)
    }
}

@Serializable
private class BundleSource(val type: String = "", val ref: String = "")

/** Factory ammunition: a bullet plus the catalogue muzzle velocity (test barrel, usually 24″). */
data class FactoryLoad(
    val maker: String,
    val cartridge: String,
    val bullet: Bullet,
    /** Velocity as published, measured in the manufacturer's test barrel. */
    val muzzleVelocityFps: Double,
    val testBarrelCm: Double,
) {
    val muzzleVelocityMps: Double get() = muzzleVelocityFps * Units.FPS

    val label: String get() = "$maker $cartridge ${bullet.name} ${fmt(bullet.massGr)} gr"
}

internal fun fmt(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else v.toString()

/** ".308", ".2645": the usual way calibers are written, so a search for "308" finds them. */
internal fun caliber(diameterIn: Double) = fmt(diameterIn).removePrefix("0")

/** Factory ammunition with its catalogue velocities, shared by the Android app and the web version. */
object FactoryLoads {
    /** Hornady and Federal publish velocities from a 24" test barrel. */
    private const val IN24 = 24 * 2.54

    /**
     * The loads, pointing at bullets of [bundle] by id: pass the snapshot shipped with the app, so a database change
     * cannot break them.
     */
    fun from(bundle: BulletBundle): List<FactoryLoad> {
        fun bullet(id: String): Bullet = bundle.bullets.first { it.id == id }
        return listOf(
            FactoryLoad("Hornady Match", ".223 Rem", bullet("hornady-eld-match-224-73"), 2790.0, IN24),
            FactoryLoad("Federal Gold Medal Match", ".223 Rem", bullet("sierra-matchking-hpbt-224-77"), 2720.0, IN24),
            FactoryLoad("Hornady Match", "6mm Creedmoor", bullet("hornady-eld-match-243-108"), 2960.0, IN24),
            FactoryLoad("Hornady Match", "6.5 Creedmoor", bullet("hornady-eld-match-264-140"), 2710.0, IN24),
            FactoryLoad("Hornady Match", "6.5 Creedmoor", bullet("hornady-eld-match-264-147"), 2695.0, IN24),
            FactoryLoad("Hornady Precision Hunter", "6.5 Creedmoor", bullet("hornady-eld-x-264-143"), 2700.0, IN24),
            FactoryLoad("Sellier & Bellot", "6.5 Creedmoor", bullet("sellier-bellot-hpbt-264-142"), 800 / Units.FPS, 60.0),
            FactoryLoad("Hornady Match", "6.5 PRC", bullet("hornady-eld-match-264-147"), 2910.0, IN24),
            FactoryLoad("Federal Gold Medal Match", ".308 Win", bullet("sierra-matchking-hpbt-308-168"), 2650.0, IN24),
            FactoryLoad("Federal Gold Medal Match", ".308 Win", bullet("sierra-matchking-hpbt-308-175"), 2600.0, IN24),
            FactoryLoad("Hornady Match", ".308 Win", bullet("hornady-eld-match-308-178"), 2600.0, IN24),
            FactoryLoad("Hornady Precision Hunter", ".308 Win", bullet("hornady-eld-x-308-178"), 2600.0, IN24),
            FactoryLoad("Hornady Match", ".300 PRC", bullet("hornady-eld-match-308-225"), 2810.0, IN24),
            FactoryLoad("Hornady Match", ".338 Lapua Mag", bullet("hornady-eld-match-338-285"), 2745.0, IN24),
        )
    }
}

/** A rifle cartridge and the bullet diameter it takes. */
data class Cartridge(val name: String, val bulletDiameterIn: Double, val aliases: List<String> = emptyList())

/** Common rifle cartridges, so loads can be grouped by caliber and matched to a rifle. */
object Cartridges {
    val all: List<Cartridge> = listOf(
        Cartridge(".22 LR", 0.223, listOf("22lr", ".22 Long Rifle")),
        Cartridge(".223 Rem", 0.224, listOf("223", ".223", ".223 Remington", "5.56x45", "5.56 NATO", "5.56")),
        Cartridge(".22-250 Rem", 0.224, listOf("22-250")),
        Cartridge(".22 Creedmoor", 0.224),
        Cartridge(".243 Win", 0.243, listOf("243", ".243 Winchester")),
        Cartridge("6mm Creedmoor", 0.243, listOf("6 Creedmoor", "6mm CM", "6 CM")),
        Cartridge("6mm BR", 0.243, listOf("6 BR", "6BR Norma")),
        Cartridge("6mm Dasher", 0.243, listOf("6 Dasher")),
        Cartridge("6mm GT", 0.243, listOf("6 GT")),
        Cartridge("6.5 Creedmoor", 0.264, listOf("6.5 CM", "6.5mm Creedmoor", "6,5 Creedmoor")),
        Cartridge("6.5x55 Swedish", 0.264, listOf("6.5x55", "6.5x55 SE", "6,5x55")),
        Cartridge("6.5 PRC", 0.264),
        Cartridge(".260 Rem", 0.264, listOf("260")),
        Cartridge("6.5x47 Lapua", 0.264, listOf("6.5x47")),
        Cartridge("7mm-08 Rem", 0.284, listOf("7mm-08", "7-08")),
        Cartridge("7mm Rem Mag", 0.284, listOf("7mm RM", "7mm Remington Magnum")),
        Cartridge("7mm PRC", 0.284),
        Cartridge("7x64", 0.284),
        Cartridge(".308 Win", 0.308, listOf("308", ".308", ".308 Winchester", "7.62x51", "7.62 NATO", "7,62x51")),
        Cartridge(".30-06 Springfield", 0.308, listOf("30-06", ".30-06")),
        Cartridge(".300 Win Mag", 0.308, listOf("300 WM", ".300 WM", ".300 Winchester Magnum")),
        Cartridge(".300 PRC", 0.308),
        Cartridge(".300 Norma Mag", 0.308, listOf(".300 Norma")),
        Cartridge(".300 Blackout", 0.308, listOf("300 BLK", ".300 AAC")),
        Cartridge("7.62x39", 0.311, listOf("7,62x39")),
        Cartridge("7.62x54R", 0.311, listOf("7,62x54R")),
        Cartridge(".303 British", 0.311, listOf(".303")),
        Cartridge("8x57 IS", 0.323, listOf("8x57", "8mm Mauser")),
        Cartridge(".338 Lapua Mag", 0.338, listOf(".338 LM", "338 Lapua", ".338 Lapua Magnum", "8.6x70")),
        Cartridge(".338 Win Mag", 0.338, listOf(".338 WM")),
        Cartridge(".375 CheyTac", 0.375, listOf("375 CT")),
        Cartridge(".408 CheyTac", 0.408, listOf("408 CT")),
        Cartridge(".50 BMG", 0.510, listOf("12.7x99", ".50 Browning")),
    )

    private fun key(s: String) = s.lowercase().replace(",", ".").filter { it.isLetterOrDigit() || it == '.' }.trimStart('.')

    private val byKey: Map<String, Cartridge> = buildMap {
        for (c in all) (c.aliases + c.name).forEach { key(it).let { k -> if (k !in this) put(k, c) } }
    }

    /** The cartridge named by free text such as ".308 Win", "308" or "7.62x51"; null if unknown. */
    fun find(text: String): Cartridge? = text.takeIf { it.isNotBlank() }?.let { byKey[key(it)] }

    /** Bullet diameter for a rifle's caliber text, from a known cartridge or a bare ".308"-style number. */
    fun bulletDiameterIn(text: String): Double? =
        find(text)?.bulletDiameterIn ?: text.trim().takeIf { it.startsWith(".") }?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it in 0.17..0.6 }

    /** The caliber name bullets of this diameter go by: ".30 / 7.62 mm" for .308″, "6.5 mm" for .264″. */
    fun caliberName(diameterIn: Double): String {
        val inch = fixed(diameterIn, 3).removePrefix("0")
        return when (inch) {
            ".172" -> ".17"
            ".204" -> ".20"
            ".224" -> ".22 / 5.56 mm"
            ".243" -> "6 mm"
            ".257" -> ".25"
            ".264" -> "6.5 mm"
            ".277" -> ".270 / 6.8 mm"
            ".284" -> "7 mm"
            ".308" -> ".30 / 7.62 mm"
            ".310", ".311", ".312" -> ".303 / 7.62x39 / 7.62x54R"
            ".323" -> "8 mm"
            ".338" -> ".338"
            ".375" -> ".375"
            ".510" -> ".50"
            else -> inch
        }
    }

    fun sameDiameter(a: Double, b: Double) = abs(a - b) < 0.0008
}


/** [v] with exactly [decimals] decimals and a point, the same on every platform. */
fun fixed(v: Double, decimals: Int): String {
    val r = round(abs(v) * 10.0.pow(decimals)).toLong()
    val digits = r.toString().padStart(decimals + 1, '0')
    val sign = if (v < 0 && r != 0L) "-" else ""
    return sign + if (decimals == 0) digits else digits.dropLast(decimals) + "." + digits.takeLast(decimals)
}

private const val CARTRIDGE_MM_PER_IN = 25.4

/** The cartridge if one is named, otherwise the bore group from the bullet diameter. */
fun AmmoProfile.caliberGroup(): String =
    Cartridges.find(cartridge)?.name
        ?: cartridge.takeIf { it.isNotBlank() }
        ?: diameterMm.toNumber()?.let { Cartridges.caliberName(it / CARTRIDGE_MM_PER_IN) }
        ?: ""

/** Bullet diameter for sorting groups; unknown sorts last. */
fun AmmoProfile.diameterInOrMax(): Double = diameterMm.toNumber()?.div(CARTRIDGE_MM_PER_IN) ?: Double.MAX_VALUE

/**
 * Whether a load can be fired from [weapon]: the same cartridge when both name a known one,
 * otherwise the same bullet diameter. A rifle without a recognised caliber accepts everything.
 */
fun AmmoProfile.fits(weapon: WeaponProfile): Boolean {
    val rifle = Cartridges.find(weapon.caliber)
    val load = Cartridges.find(cartridge)
    if (rifle != null && load != null) return rifle == load
    val rifleDiameter = Cartridges.bulletDiameterIn(weapon.caliber) ?: return true
    val loadDiameter = diameterMm.toNumber()?.div(CARTRIDGE_MM_PER_IN) ?: return true
    return Cartridges.sameDiameter(rifleDiameter, loadDiameter)
}
