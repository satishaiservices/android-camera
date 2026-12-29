package `in`.satishyadav.chhayacam.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/**
 * Single default ChhayaCam Coffee palette.
 * Day Mode  (Light Coffee / Latte):  surface #F5EFE6, accent #E6D5C3, text #3E2723
 * Night Mode (Muted Dark Coffee):    surface #1C1613, accent #2E241E, text #EFE5DC
 */
object CoffeePalette {
    // Day Mode — Light Coffee / Latte
    val DaySurface = Color(0xFFF5EFE6)
    val DayAccent = Color(0xFFE6D5C3)
    val DayText = Color(0xFF3E2723)
    val DayTextMuted = Color(0xFF6D4C41)
    val DayOutline = Color(0xFFCCB8A3)

    // Night Mode — Muted Dark Coffee
    val NightSurface = Color(0xFF1C1613)
    val NightAccent = Color(0xFF2E241E)
    val NightText = Color(0xFFEFE5DC)
    val NightTextMuted = Color(0xFFC4B3A4)
    val NightOutline = Color(0xFF473830)

    // Softly muted recording indicator that harmonizes with Coffee palette
    val RecordingRed = Color(0xFFC85A4A)
}

enum class ThemeMode(val label: String) {
    AUTO("Auto"),
    DAY("Day"),
    NIGHT("Night");

    fun next(): ThemeMode = when (this) {
        AUTO -> DAY
        DAY -> NIGHT
        NIGHT -> AUTO
    }
}

@Immutable
data class CoffeeOverlayColors(
    val isDark: Boolean,
    val surface: Color,
    val accent: Color,
    val onSurface: Color,
    val onSurfaceMuted: Color,
    val controlSurface: Color,
    val controlBorder: Color,
    val topBarScrim: Color,
    val bottomBarScrim: Color,
    val sheetSurface: Color,
    val shutterOuterRing: Color,
    val shutterInnerFill: Color,
    val activeChipBackground: Color,
    val activeChipContent: Color,
    val focusReticle: Color
)

private val DayOverlayColors = CoffeeOverlayColors(
    isDark = false,
    surface = CoffeePalette.DaySurface,
    accent = CoffeePalette.DayAccent,
    onSurface = CoffeePalette.DayText,
    onSurfaceMuted = CoffeePalette.DayTextMuted,
    controlSurface = CoffeePalette.DaySurface.copy(alpha = 0.68f),
    controlBorder = CoffeePalette.DayText.copy(alpha = 0.16f),
    topBarScrim = CoffeePalette.DaySurface.copy(alpha = 0.38f),
    bottomBarScrim = CoffeePalette.DaySurface.copy(alpha = 0.72f),
    sheetSurface = CoffeePalette.DaySurface.copy(alpha = 0.90f),
    shutterOuterRing = CoffeePalette.DayText.copy(alpha = 0.90f),
    shutterInnerFill = CoffeePalette.DaySurface.copy(alpha = 0.95f),
    activeChipBackground = CoffeePalette.DayAccent.copy(alpha = 0.92f),
    activeChipContent = CoffeePalette.DayText,
    focusReticle = CoffeePalette.DaySurface.copy(alpha = 0.92f)
)

private val NightOverlayColors = CoffeeOverlayColors(
    isDark = true,
    surface = CoffeePalette.NightSurface,
    accent = CoffeePalette.NightAccent,
    onSurface = CoffeePalette.NightText,
    onSurfaceMuted = CoffeePalette.NightTextMuted,
    controlSurface = CoffeePalette.NightSurface.copy(alpha = 0.62f),
    controlBorder = CoffeePalette.NightText.copy(alpha = 0.18f),
    topBarScrim = CoffeePalette.NightSurface.copy(alpha = 0.36f),
    bottomBarScrim = CoffeePalette.NightSurface.copy(alpha = 0.68f),
    sheetSurface = CoffeePalette.NightSurface.copy(alpha = 0.88f),
    shutterOuterRing = CoffeePalette.NightText.copy(alpha = 0.90f),
    shutterInnerFill = CoffeePalette.NightAccent.copy(alpha = 0.94f),
    activeChipBackground = CoffeePalette.NightAccent.copy(alpha = 0.92f),
    activeChipContent = CoffeePalette.NightText,
    focusReticle = CoffeePalette.NightText.copy(alpha = 0.90f)
)

private val DayColorScheme = lightColorScheme(
    primary = CoffeePalette.DayText,
    onPrimary = CoffeePalette.DaySurface,
    primaryContainer = CoffeePalette.DayAccent,
    onPrimaryContainer = CoffeePalette.DayText,
    secondary = CoffeePalette.DayTextMuted,
    onSecondary = CoffeePalette.DaySurface,
    secondaryContainer = CoffeePalette.DayAccent,
    onSecondaryContainer = CoffeePalette.DayText,
    background = CoffeePalette.DaySurface,
    onBackground = CoffeePalette.DayText,
    surface = CoffeePalette.DaySurface,
    onSurface = CoffeePalette.DayText,
    surfaceVariant = CoffeePalette.DayAccent,
    onSurfaceVariant = CoffeePalette.DayTextMuted,
    outline = CoffeePalette.DayOutline
)

private val NightColorScheme = darkColorScheme(
    primary = CoffeePalette.NightText,
    onPrimary = CoffeePalette.NightSurface,
    primaryContainer = CoffeePalette.NightAccent,
    onPrimaryContainer = CoffeePalette.NightText,
    secondary = CoffeePalette.NightTextMuted,
    onSecondary = CoffeePalette.NightSurface,
    secondaryContainer = CoffeePalette.NightAccent,
    onSecondaryContainer = CoffeePalette.NightText,
    background = CoffeePalette.NightSurface,
    onBackground = CoffeePalette.NightText,
    surface = CoffeePalette.NightSurface,
    onSurface = CoffeePalette.NightText,
    surfaceVariant = CoffeePalette.NightAccent,
    onSurfaceVariant = CoffeePalette.NightTextMuted,
    outline = CoffeePalette.NightOutline
)

private val ChhayaTypography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.1.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.35.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.4.sp
    )
)

val LocalCoffeeOverlayColors = staticCompositionLocalOf { NightOverlayColors }

object ChhayaTheme {
    val overlay: CoffeeOverlayColors
        @Composable
        get() = LocalCoffeeOverlayColors.current
}

@Composable
fun ChhayaCamTheme(
    themeMode: ThemeMode = ThemeMode.AUTO,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.AUTO -> systemDark
        ThemeMode.DAY -> false
        ThemeMode.NIGHT -> true
    }

    val colorScheme = if (useDark) NightColorScheme else DayColorScheme
    val overlayColors = if (useDark) NightOverlayColors else DayOverlayColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !useDark
            insetsController.isAppearanceLightNavigationBars = !useDark
        }
    }

    CompositionLocalProvider(LocalCoffeeOverlayColors provides overlayColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ChhayaTypography,
            content = content
        )
    }
}
