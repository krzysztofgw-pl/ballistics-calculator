package pl.ballistics.web

import org.w3c.dom.HTMLElement

/** Air, wind and the shot, shared by all profiles. */
object ConditionsScreen {

    fun render(root: HTMLElement) {
        val c = Store.data.conditions
        root.card(S.sectionAtmosphere) {
            row {
                numberField(S.labelTemperature, c.temperatureC, "°C") { v -> Store.updateConditions { it.copy(temperatureC = v) } }
                numberField(S.labelHumidity, c.humidityPct, "%") { v -> Store.updateConditions { it.copy(humidityPct = v) } }
            }
            row {
                numberField(S.labelPressure, c.pressureHpa, "hPa") { v -> Store.updateConditions { it.copy(pressureHpa = v) } }
                numberField(S.labelAltitude, c.altitudeM, "m") { v -> Store.updateConditions { it.copy(altitudeM = v) } }
            }
            select(S.labelPressureKind, listOf(true to S.optionQnh, false to S.optionStation), c.pressureIsQnh) { v -> Store.updateConditions { it.copy(pressureIsQnh = v) } }
        }
        root.card(S.sectionWind) {
            row {
                numberField(S.labelWindSpeed, c.windSpeed, "m/s") { v -> Store.updateConditions { it.copy(windSpeed = v) } }
                numberField(S.labelWindFrom, c.windFromDeg, "°") { v -> Store.updateConditions { it.copy(windFromDeg = v) } }
            }
            el("p", "hint", S.hintWindFrom)
        }
        root.card(S.sectionShot) {
            shotAngle(this)
        }
    }

    /** The shot angle and cant; also on the target screen. */
    fun shotAngle(parent: HTMLElement) {
        val c = Store.data.conditions
        parent.row {
            numberField(S.labelLookAngle, c.lookAngleDeg, "°") { v -> Store.updateConditions { it.copy(lookAngleDeg = v) } }
            numberField(S.labelCant, c.cantDeg, "°") { v -> Store.updateConditions { it.copy(cantDeg = v) } }
        }
    }
}
