package pl.ballistics.app.data

import pl.ballistics.app.toNumber

typealias Cartridge = pl.ballistics.core.Cartridge
typealias Cartridges = pl.ballistics.core.Cartridges

private const val MM_PER_IN = 25.4

/** The cartridge if one is named, otherwise the bore group from the bullet diameter. */
fun AmmoProfile.caliberGroup(): String =
    Cartridges.find(cartridge)?.name
        ?: cartridge.takeIf { it.isNotBlank() }
        ?: diameterMm.toNumber()?.let { Cartridges.caliberName(it / MM_PER_IN) }
        ?: ""

/** Bullet diameter for sorting groups; unknown sorts last. */
fun AmmoProfile.diameterInOrMax(): Double = diameterMm.toNumber()?.div(MM_PER_IN) ?: Double.MAX_VALUE

/**
 * Whether a load can be fired from [weapon]: the same cartridge when both name a known one,
 * otherwise the same bullet diameter. A rifle without a recognised caliber accepts everything.
 */
fun AmmoProfile.fits(weapon: WeaponProfile): Boolean {
    val rifle = Cartridges.find(weapon.caliber)
    val load = Cartridges.find(cartridge)
    if (rifle != null && load != null) return rifle == load
    val rifleDiameter = Cartridges.bulletDiameterIn(weapon.caliber) ?: return true
    val loadDiameter = diameterMm.toNumber()?.div(MM_PER_IN) ?: return true
    return Cartridges.sameDiameter(rifleDiameter, loadDiameter)
}
