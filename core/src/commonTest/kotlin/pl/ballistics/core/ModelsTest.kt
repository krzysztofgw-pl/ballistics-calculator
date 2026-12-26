package pl.ballistics.core

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class ModelsTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }

    @Test fun roundTripKeepsEveryField() {
        val d = AppData.sample().let { s ->
            s.copy(
                weapons = s.weapons.map { it.copy(sightType = SightType.DIOPTER, ringIris = true, sightPositions = listOf(SightPosition("Kneeling", "800"))) },
                conditions = s.conditions.copy(targetShape = TargetShape.CIRCLE, openingDistanceM = "40"),
                ui = s.ui.copy(mapLayer = MapLayer.PHOTO, hiddenCharts = setOf(ChartKind.SPIN_DRIFT), forecastHeight = WindHeight.ROUGH),
            )
        }
        assertEquals(d, json.decodeFromString(AppData.serializer(), json.encodeToString(AppData.serializer(), d)))
    }

    @Test fun unknownEnumFromANewerVersionReadsAsDefault() {
        val d = json.decodeFromString(AppData.serializer(), """{"ui":{"mapLayer":"SOMETHING_NEW"},"conditions":{"targetShape":"HEXAGON"}}""")
        assertEquals(MapLayer.HYBRID, d.ui.mapLayer)
        assertEquals(TargetShape.RECTANGLE, d.conditions.targetShape)
    }

    @Test fun localPartStaysOffTheSharedCopy() {
        val d = AppData.sample().copy(conditions = Conditions(windSpeed = "5"), modifiedAt = 7)
        assertEquals(d.copy(conditions = Conditions(windSpeed = "9")).shared(), d.shared())
        assertEquals(d, d.shared().withLocal(d.localData()).copy(modifiedAt = 7))
    }
}
