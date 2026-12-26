package pl.ballistics.web

import pl.ballistics.core.AppData
import pl.ballistics.core.TurretScale
import pl.ballistics.core.WeaponProfile
import pl.ballistics.core.localData
import pl.ballistics.core.shared
import pl.ballistics.core.withLocal

/*
 * The data model is the Android app's own (pl.ballistics.core.Models), so the web reads and writes every field: an
 * export from here imports on Android and the other way round, and a synced copy loses nothing. Labels live in
 * Strings.kt.
 */

/** How corrections are counted and shown: in the turret's marked unit, or for a diopter in clicks. */
typealias Scale = TurretScale

val WeaponProfile.scale: Scale get() = turretScale

/**
 * The first cloud copy after signing in on this device, as on Android ([AppData.mergedWithCloud]) with this device's
 * conditions, targets and rifle; null when the cloud copy already has everything (then it is taken as it is).
 */
fun AppData.mergedOrNull(cloud: AppData, now: Long): AppData? =
    mergedWithCloud(cloud, now).takeIf { it.shared() != cloud.shared() }

/** [remote]'s rifles, loads and settings with this copy's conditions, targets and rifle picked. */
fun AppData.keepLocal(remote: AppData): AppData = remote.withLocal(localData())
