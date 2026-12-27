package pl.ballistics.app.data

import java.io.File

/** The map styles from core ([pl.ballistics.core.MapStyles]), with downloaded packs given as files on the phone. */
object MapStyles {
    const val MAP_STYLE_URL = pl.ballistics.core.MapStyles.MAP_STYLE_URL
    val FALLBACK_ATTRIBUTION = pl.ballistics.core.MapStyles.FALLBACK_ATTRIBUTION

    private fun pmtiles(file: File) = "pmtiles://file://${file.absolutePath}"
    private fun List<Pair<String, File>>.urls() = map { (id, f) -> id to pmtiles(f) }

    fun imagery(
        hybrid: Boolean,
        online: Boolean = true,
        photoPacks: List<Pair<String, File>> = emptyList(),
        mapPacks: List<Pair<String, File>> = emptyList(),
    ): String = pl.ballistics.core.MapStyles.imagery(hybrid, online, photoPacks.urls(), mapPacks.urls())

    fun offlineMap(mapPacks: List<Pair<String, File>>): String = pl.ballistics.core.MapStyles.offlineMap(mapPacks.urls())
}
