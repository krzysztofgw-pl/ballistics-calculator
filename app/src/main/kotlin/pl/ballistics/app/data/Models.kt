package pl.ballistics.app.data

import androidx.annotation.StringRes
import pl.ballistics.app.R
import pl.ballistics.core.localData as coreLocalData
import pl.ballistics.core.shared as coreShared
import pl.ballistics.core.withDragType as coreWithDragType
import pl.ballistics.core.withLocal as coreWithLocal

/*
 * The data model lives in core (pl.ballistics.core.Models), shared with the web version so both read and write the
 * same fields; these aliases keep the app's imports. The labels are Android string resources.
 */
typealias FocalPlane = pl.ballistics.core.FocalPlane
typealias AngularUnit = pl.ballistics.core.AngularUnit
typealias SightType = pl.ballistics.core.SightType
typealias DiopterGeometry = pl.ballistics.core.DiopterGeometry
typealias TurretUnit = pl.ballistics.core.TurretUnit
typealias TurretScale = pl.ballistics.core.TurretScale
typealias DragType = pl.ballistics.core.DragType
typealias SightPosition = pl.ballistics.core.SightPosition
typealias WeaponProfile = pl.ballistics.core.WeaponProfile
typealias AmmoProfile = pl.ballistics.core.AmmoProfile
typealias Conditions = pl.ballistics.core.Conditions
typealias SavedTarget = pl.ballistics.core.SavedTarget
typealias TargetShape = pl.ballistics.core.TargetShape
typealias ThemeMode = pl.ballistics.core.ThemeMode
typealias ColorSource = pl.ballistics.core.ColorSource
typealias CardShade = pl.ballistics.core.CardShade
typealias UiSettings = pl.ballistics.core.UiSettings
typealias ChartKind = pl.ballistics.core.ChartKind
typealias PressureSource = pl.ballistics.core.PressureSource
typealias MapLayer = pl.ballistics.core.MapLayer
typealias CompassSource = pl.ballistics.core.CompassSource
typealias AltitudeSource = pl.ballistics.core.AltitudeSource
typealias WindHeight = pl.ballistics.core.WindHeight
typealias Correction = pl.ballistics.core.Correction
typealias AppData = pl.ballistics.core.AppData
typealias LocalData = pl.ballistics.core.LocalData

const val CLICKS = pl.ballistics.core.CLICKS
const val DEFAULT_DIOPTER_CLICK_RAD = pl.ballistics.core.DEFAULT_DIOPTER_CLICK_RAD
const val STANDARD_POWDER_SENSITIVITY = pl.ballistics.core.STANDARD_POWDER_SENSITIVITY

fun newId(): String = pl.ballistics.core.newId()

@get:StringRes
val FocalPlane.label: Int
    get() = when (this) {
        FocalPlane.FFP -> R.string.focal_plane_ffp
        FocalPlane.SFP -> R.string.focal_plane_sfp
    }

@get:StringRes
val SightType.label: Int
    get() = when (this) {
        SightType.SCOPE -> R.string.sight_scope
        SightType.RED_DOT -> R.string.sight_red_dot
        SightType.HOLOGRAPHIC -> R.string.sight_holographic
        SightType.DIOPTER -> R.string.sight_diopter
    }

@get:StringRes
val TargetShape.label: Int
    get() = when (this) {
        TargetShape.RECTANGLE -> R.string.shape_rectangle
        TargetShape.DIAMOND -> R.string.shape_diamond
        TargetShape.CIRCLE -> R.string.shape_circle
    }

@get:StringRes
val ThemeMode.label: Int
    get() = when (this) {
        ThemeMode.SYSTEM -> R.string.theme_system
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
    }

@get:StringRes
val ColorSource.label: Int
    get() = when (this) {
        ColorSource.SYSTEM -> R.string.colors_system
        ColorSource.NEUTRAL -> R.string.colors_neutral
        ColorSource.KGW -> R.string.colors_kgw
    }

@get:StringRes
val CardShade.label: Int
    get() = when (this) {
        CardShade.STRONG -> R.string.card_shade_strong
        CardShade.MEDIUM -> R.string.card_shade_medium
        CardShade.SOFT -> R.string.card_shade_soft
        CardShade.SUBTLE -> R.string.card_shade_subtle
        CardShade.INVERSE -> R.string.card_shade_inverse
    }

@get:StringRes
val ChartKind.label: Int
    get() = when (this) {
        ChartKind.BRACKET_DIRECTION -> R.string.chart_kind_bracket_direction
        ChartKind.RANGE_ERROR -> R.string.chart_kind_range_error
        ChartKind.HIT_RANGE -> R.string.chart_kind_hit_range
        ChartKind.WIND_SPEED -> R.string.chart_kind_wind_speed
        ChartKind.WIND_DIRECTION -> R.string.chart_kind_wind_direction
        ChartKind.SPIN_DRIFT -> R.string.chart_kind_spin_drift
        ChartKind.AZIMUTH_WINDAGE -> R.string.chart_kind_azimuth_windage
        ChartKind.AZIMUTH_ELEVATION -> R.string.chart_kind_azimuth_elevation
    }

@get:StringRes
val PressureSource.label: Int
    get() = when (this) {
        PressureSource.NONE -> R.string.pressure_source_none
        PressureSource.GARMIN -> R.string.pressure_source_garmin
        PressureSource.PHONE -> R.string.pressure_source_phone
    }

@get:StringRes
val MapLayer.label: Int
    get() = when (this) {
        MapLayer.PHOTO -> R.string.map_layer_photo
        MapLayer.HYBRID -> R.string.map_layer_hybrid
        MapLayer.MAP -> R.string.map_layer_map
    }

@get:StringRes
val CompassSource.label: Int
    get() = when (this) {
        CompassSource.PHONE -> R.string.compass_source_phone
        CompassSource.GARMIN -> R.string.compass_source_garmin
    }

@get:StringRes
val AltitudeSource.label: Int
    get() = when (this) {
        AltitudeSource.TERRAIN -> R.string.altitude_terrain
        AltitudeSource.GPS -> R.string.altitude_gps
    }

fun AppData.localData(): LocalData = coreLocalData()
fun AppData.withLocal(local: LocalData): AppData = coreWithLocal(local)
fun AppData.shared(): AppData = coreShared()
fun AmmoProfile.withDragType(type: DragType): AmmoProfile = coreWithDragType(type)

typealias GeoPoint = pl.ballistics.core.GeoPoint
typealias MapGeometry = pl.ballistics.core.MapGeometry
