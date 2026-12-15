package pl.ballistics.app.ui

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import pl.ballistics.app.data.CardShade
import pl.ballistics.app.data.ColorSource
import pl.ballistics.app.data.ThemeMode
import pl.ballistics.app.data.UiSettings

/** The background of the section cards, set from the card shade chosen for the current theme. */
val LocalSectionColor = staticCompositionLocalOf { Color.Unspecified }

@Composable
fun BallisticsTheme(ui: UiSettings = UiSettings(), content: @Composable () -> Unit) {
    val dark = isDarkTheme(ui.theme)
    val colors = colorScheme(LocalContext.current, dark, ui.colors)
    val shade = if (dark) ui.cardShadeDark else ui.cardShadeLight
    MaterialExpressiveTheme(colorScheme = colors, motionScheme = MotionScheme.expressive(), shapes = AppShapes) {
        CompositionLocalProvider(LocalSectionColor provides shade.color(colors), content = content)
    }
}

/**
 * Material 3 Expressive corners: rounder than the M3 defaults. Small things (text fields, chips) keep
 * theirs; cards, sheets and dialogs get softer. Section cards use [SectionCardShape].
 */
val AppShapes = Shapes(
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** The top-level section cards: as round as M3 Expressive's large-increased containers. */
val SectionCardShape = RoundedCornerShape(24.dp)

/**
 * The app's colours. System: the wallpaper's on Android 12 and later, Material's defaults before.
 * Neutral and KGW Labs are fixed palettes, the same on every phone.
 */
fun colorScheme(context: Context, dark: Boolean, source: ColorSource = ColorSource.SYSTEM): ColorScheme = when (source) {
    ColorSource.NEUTRAL -> if (dark) NeutralDark else NeutralLight
    ColorSource.KGW -> if (dark) KgwDark else KgwLight
    ColorSource.SYSTEM -> when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
}

fun CardShade.color(colors: ColorScheme): Color = when (this) {
    CardShade.STRONG -> colors.surfaceContainerHighest
    CardShade.MEDIUM -> colors.surfaceContainerHigh
    CardShade.SOFT -> colors.surfaceContainer
    CardShade.SUBTLE -> colors.surfaceContainerLow
    CardShade.INVERSE -> colors.surfaceContainerLowest
}

/** Card colours for a section card; every top-level card on the screens uses them. */
@Composable
fun sectionCardColors(): CardColors {
    val color = LocalSectionColor.current
    return if (color == Color.Unspecified) CardDefaults.cardColors() else CardDefaults.cardColors(containerColor = color)
}

@Composable
fun isDarkTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}
