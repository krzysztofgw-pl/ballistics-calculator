package pl.ballistics.app.reticle

import androidx.annotation.StringRes
import pl.ballistics.app.R
import pl.ballistics.core.Reticle

/** The string resources of the shared reticles' name keys ([Reticle.name], [Reticle.family]). */
private val names: Map<String, Int> = mapOf(
    "reticle_circle_dot" to R.string.reticle_circle_dot,
    "reticle_dlr_3" to R.string.reticle_dlr_3,
    "reticle_dls_1" to R.string.reticle_dls_1,
    "reticle_dls_3" to R.string.reticle_dls_3,
    "reticle_dot_1" to R.string.reticle_dot_1,
    "reticle_dot_2" to R.string.reticle_dot_2,
    "reticle_dot_3" to R.string.reticle_dot_3,
    "reticle_duplex" to R.string.reticle_duplex,
    "reticle_duplex_mrad" to R.string.reticle_duplex_mrad,
    "reticle_ebr_cqb" to R.string.reticle_ebr_cqb,
    "reticle_family_dls_1_3" to R.string.reticle_family_dls_1_3,
    "reticle_family_duplex" to R.string.reticle_family_duplex,
    "reticle_family_hash" to R.string.reticle_family_hash,
    "reticle_family_tree" to R.string.reticle_family_tree,
    "reticle_holo_dcr" to R.string.reticle_holo_dcr,
    "reticle_holo_dot" to R.string.reticle_holo_dot,
    "reticle_holo_ring_dot" to R.string.reticle_holo_ring_dot,
    "reticle_holo_ring_four_dots" to R.string.reticle_holo_ring_four_dots,
    "reticle_holo_ring_two_dots" to R.string.reticle_holo_ring_two_dots,
    "reticle_mil_dot" to R.string.reticle_mil_dot,
    "reticle_moa_hash" to R.string.reticle_moa_hash,
    "reticle_moa_tree" to R.string.reticle_moa_tree,
    "reticle_mrad_hash" to R.string.reticle_mrad_hash,
    "reticle_mrad_tree" to R.string.reticle_mrad_tree,
    "sight_diopter" to R.string.sight_diopter,
)

@StringRes
fun reticleString(key: String): Int = names[key] ?: error("No string for reticle key $key")

@get:StringRes
val Reticle.nameRes: Int get() = reticleString(name)

@get:StringRes
val Reticle.familyRes: Int get() = reticleString(family)
