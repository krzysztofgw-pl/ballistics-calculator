package pl.ballistics.app.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * The colours of the Target tab's scope pictures: the lens with its marks and dots, the wind flag, the turrets,
 * the wind bracket strip and the moving target's course dial. In the dark theme the lens is dim and nothing on it
 * is white or near white, so the screen does not dazzle at night; the dots are lighter shades of the same hues,
 * so they still stand out on the dark glass.
 */
class ScopeColors(
    val lensCenter: Color,
    val lensEdge: Color,
    val rim: Color,
    /** Reticle lines, dots and figures. */
    val ink: Color,
    /** A red dot's or holographic sight's lit mark. */
    val lit: Color,
    /** An ISSF target face seen through a diopter: its paper, its aiming black, and the front sight's ring tunnel. */
    val paper: Color,
    /** The range behind the target card, seen round it through the tunnel. */
    val backstop: Color,
    val black: Color,
    /** Ring lines and figures on the black. */
    val onBlack: Color,
    val tunnel: Color,
    /** Trajectory dots and their distance figures. */
    val hold: Color,
    /** The moving target's lead dot. */
    val moving: Color,
    val movingText: Color,
    val plate: Color,
    /** Lightest and strongest forecast wind marks. */
    val gust: Color,
    val flag: Color,
    val pole: Color,
    val bracketLens: Color,
    val bracketLight: Color,
    val bracketStrong: Color,
    val bracketSpread: Color,
    val onBracketSpread: Color,
    val turretMarks: Color,
    val turretText: Color,
    val turretLetters: Color,
    val courseArrow: Color,
    /**
     * Colours for the course dial, which draws itself from a colour scheme; null takes the app's own, so at night it
     * matches the wind dial on the Conditions tab.
     */
    val compass: ColorScheme?,
)

private val COURSE_BLUE = Color(0xFF0D47A1)

val LightScopeColors = ScopeColors(
    lensCenter = Color(0xFFF4F6F2),
    lensEdge = Color(0xFFC9D2C9),
    rim = Color(0xFF263238),
    ink = Color(0xFF111111),
    lit = Color(0xFFFF1F1F),
    paper = Color(0xFFFFFFFF),
    backstop = Color(0xFF8E9A86),
    black = Color(0xFF151515),
    onBlack = Color(0xFFE8E8E8),
    tunnel = Color(0xFF3A4046),
    hold = Color(0xFFE53935),
    moving = Color(0xFF1E88E5),
    movingText = Color(0xFF1565C0),
    plate = Color.White.copy(alpha = 0.6f),
    gust = Color(0xFFFB8C00),
    flag = Color(0xFF2E7D32),
    pole = Color(0xFF37474F),
    bracketLens = Color(0xFFCFD8CC),
    bracketLight = BracketLight,
    bracketStrong = BracketStrong,
    bracketSpread = BracketSpread,
    onBracketSpread = Color.White,
    turretMarks = Color(0xFFDDDDDD),
    turretText = Color.White,
    turretLetters = Color(0xFFEEEEEE),
    courseArrow = COURSE_BLUE,
    compass = lightColorScheme(
        surface = Color.White,
        surfaceVariant = Color(0xFFF1F3EF),
        onSurface = Color(0xFF111111),
        onSurfaceVariant = Color(0xFF424242),
        primary = COURSE_BLUE,
    ),
)

private val NIGHT_BLUE = Color(0xFF4F9BE8)

val DarkScopeColors = ScopeColors(
    lensCenter = Color(0xFF2A2F2B),
    lensEdge = Color(0xFF141715),
    rim = Color(0xFF050606),
    ink = Color(0xFF9AA49C),
    lit = Color(0xFFD93B30),
    paper = Color(0xFF8C8A82),
    backstop = Color(0xFF3E443B),
    black = Color(0xFF0E0F0E),
    onBlack = Color(0xFF8E968F),
    tunnel = Color(0xFF050606),
    hold = Color(0xFFE5534B),
    moving = NIGHT_BLUE,
    movingText = Color(0xFF86BDF2),
    plate = Color.Black.copy(alpha = 0.5f),
    gust = Color(0xFFE8913A),
    flag = Color(0xFF5AAE62),
    pole = Color(0xFF7D8A86),
    bracketLens = Color(0xFF232824),
    bracketLight = NIGHT_BLUE,
    bracketStrong = Color(0xFFE5534B),
    bracketSpread = Color(0xFFC77426),
    onBracketSpread = Color(0xFF1A1A1A),
    turretMarks = Color(0xFF9E9E9E),
    turretText = Color(0xFFC8C8C8),
    turretLetters = Color(0xFFB0B0B0),
    courseArrow = NIGHT_BLUE,
    compass = null,
)

/** The scope colours for the theme in use. */
@Composable
fun scopeColors(): ScopeColors =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) DarkScopeColors else LightScopeColors
