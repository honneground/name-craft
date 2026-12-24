package com.namecraft.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.namecraft.model.ThemeMode

private val ExpressiveLightColors = lightColorScheme(
    primary = Color(0xFF3E50B4),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE1E5FF),
    onPrimaryContainer = Color(0xFF0E1B63),
    secondary = Color(0xFF535A70),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE3E6F2),
    onSecondaryContainer = Color(0xFF1A2033),
    tertiary = Color(0xFF0E7478),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC5F0F2),
    onTertiaryContainer = Color(0xFF002426),
    error = Color(0xFFB42318),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE4E2),
    onErrorContainer = Color(0xFF55160C),
    background = Color(0xFFF2F4FA),
    onBackground = Color(0xFF161922),
    surface = Color(0xFFF2F4FA),
    onSurface = Color(0xFF161922),
    surfaceVariant = Color(0xFFE6E9F2),
    onSurfaceVariant = Color(0xFF565D6F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F7FC),
    surfaceContainer = Color(0xFFEDF0F7),
    surfaceContainerHigh = Color(0xFFE5E8F1),
    surfaceContainerHighest = Color(0xFFDCE0EC),
    outline = Color(0xFF7B8296),
    outlineVariant = Color(0xFFD2D7E4),
)

private val ExpressiveDarkColors = darkColorScheme(
    primary = Color(0xFFB8C3FF),
    onPrimary = Color(0xFF1B2870),
    primaryContainer = Color(0xFF2A367A),
    onPrimaryContainer = Color(0xFFE1E5FF),
    secondary = Color(0xFFC2C8DC),
    onSecondary = Color(0xFF272E42),
    secondaryContainer = Color(0xFF262B38),
    onSecondaryContainer = Color(0xFFE0E4F2),
    tertiary = Color(0xFF6BD7DC),
    onTertiary = Color(0xFF003639),
    tertiaryContainer = Color(0xFF004F52),
    onTertiaryContainer = Color(0xFFC5F0F2),
    error = Color(0xFFFDA29B),
    onError = Color(0xFF55160C),
    errorContainer = Color(0xFF4D1D1A),
    onErrorContainer = Color(0xFFFEE4E2),
    background = Color(0xFF101218),
    onBackground = Color(0xFFE6E9F2),
    surface = Color(0xFF101218),
    onSurface = Color(0xFFE6E9F2),
    surfaceVariant = Color(0xFF282D3A),
    onSurfaceVariant = Color(0xFF9EA5B8),
    surfaceContainerLowest = Color(0xFF171A22),
    surfaceContainerLow = Color(0xFF1C202A),
    surfaceContainer = Color(0xFF212531),
    surfaceContainerHigh = Color(0xFF272C3A),
    surfaceContainerHighest = Color(0xFF303647),
    outline = Color(0xFF6F7689),
    outlineVariant = Color(0xFF2E3445),
)

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

@Immutable
data class DiffColors(
    val addedBg: Color,
    val addedFg: Color,
    val removedBg: Color,
    val removedFg: Color,
    val warningBg: Color,
    val warningFg: Color,
    val changedRowWash: Color,
    val errorRowWash: Color,
)

private val LightDiffColors = DiffColors(
    addedBg = Color(0xFFDCF6E5),
    addedFg = Color(0xFF0E5A2C),
    removedBg = Color(0xFFFFE0E0),
    removedFg = Color(0xFF9E1C1C),
    warningBg = Color(0xFFFEF2CC),
    warningFg = Color(0xFF7A5200),
    changedRowWash = Color(0xFFF5F7FF),
    errorRowWash = Color(0xFFFFF5F5),
)

private val DarkDiffColors = DiffColors(
    addedBg = Color(0xFF163C27),
    addedFg = Color(0xFF9BE8B8),
    removedBg = Color(0xFF4B1E20),
    removedFg = Color(0xFFFFB5B3),
    warningBg = Color(0xFF3F310E),
    warningFg = Color(0xFFF9DC82),
    changedRowWash = Color(0xFF1D2233),
    errorRowWash = Color(0xFF2A1C1E),
)

val LocalDiffColors = staticCompositionLocalOf { LightDiffColors }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NameCraftTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicLightColorScheme: ColorScheme? = null,
    dynamicDarkColorScheme: ColorScheme? = null,
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (useDark) {
        dynamicDarkColorScheme ?: ExpressiveDarkColors
    } else {
        dynamicLightColorScheme ?: ExpressiveLightColors
    }

    val diffColors = if (useDark) DarkDiffColors else LightDiffColors

    CompositionLocalProvider(LocalDiffColors provides diffColors) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            shapes = ExpressiveShapes,
        ) {
            DisableSelection {
                content()
            }
        }
    }
}
