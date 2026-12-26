package pl.ballistics.app.data

import pl.ballistics.core.caliberGroup as coreCaliberGroup
import pl.ballistics.core.diameterInOrMax as coreDiameterInOrMax
import pl.ballistics.core.fits as coreFits

typealias Cartridge = pl.ballistics.core.Cartridge
typealias Cartridges = pl.ballistics.core.Cartridges

fun AmmoProfile.caliberGroup(): String = coreCaliberGroup()
fun AmmoProfile.diameterInOrMax(): Double = coreDiameterInOrMax()
fun AmmoProfile.fits(weapon: WeaponProfile): Boolean = coreFits(weapon)
