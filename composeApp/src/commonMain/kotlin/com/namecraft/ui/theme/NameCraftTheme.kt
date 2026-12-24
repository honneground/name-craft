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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.namecraft.model.ThemeMode

private val ExpressiveLightColors = lightColorScheme(
    primary = Color(0xFF4F52B2),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0E0FF),
    onPrimaryContainer = Color(0xFF0A0F68),
    secondary = Color(0xFF5A5B78),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDFDFFA),
    onSecondaryContainer = Color(0xFF171832),
    tertiary = Color(0xFF00696F),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFF9DF0F6),
    onTertiaryContainer = Color(0xFF002022),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF7F5FC),
    onBackground = Color(0xFF1B1B22),
    surface = Color(0xFFF7F5FC),
    onSurface = Color(0xFF1B1B22),
    surfaceVariant = Color(0xFFE5E1EE),
    onSurfaceVariant = Color(0xFF474651),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2EFF9),
    surfaceContainer = Color(0xFFECE8F4),
    surfaceContainerHigh = Color(0xFFE6E2EE),
    surfaceContainerHighest = Color(0xFFE0DCE8),
    outline = Color(0xFF787682),
    outlineVariant = Color(0xFFC8C5D2),
)

private val ExpressiveDarkColors = darkColorScheme(
    primary = Color(0xFFC0C1FF),
    onPrimary = Color(0xFF1E2282),
    primaryContainer = Color(0xFF373A99),
    onPrimaryContainer = Color(0xFFE0E0FF),
    secondary = Color(0xFFC3C4DE),
    onSecondary = Color(0xFF2C2D47),
    secondaryContainer = Color(0xFF42435E),
    onSecondaryContainer = Color(0xFFDFDFFA),
    tertiary = Color(0xFF80D4DA),
    onTertiary = Color(0xFF00363A),
    tertiaryContainer = Color(0xFF004F54),
    onTertiaryContainer = Color(0xFF9DF0F6),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF121118),
    onBackground = Color(0xFFE4E1EB),
    surface = Color(0xFF121118),
    onSurface = Color(0xFFE4E1EB),
    surfaceVariant = Color(0xFF474651),
    onSurfaceVariant = Color(0xFFC8C5D2),
    surfaceContainerLowest = Color(0xFF0D0C12),
    surfaceContainerLow = Color(0xFF1A1922),
    surfaceContainer = Color(0xFF1E1D27),
    surfaceContainerHigh = Color(0xFF292732),
    surfaceContainerHighest = Color(0xFF34323D),
    outline = Color(0xFF928F9C),
    outlineVariant = Color(0xFF474651),
)

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

data class DiffColors(
    val addedBg: Color,
    val addedFg: Color,
    val removedBg: Color,
    val removedFg: Color,
    val warningBg: Color,
    val warningFg: Color,
)

private val LightDiffColors = DiffColors(
    addedBg = Color(0xFFD2F5DC),
    addedFg = Color(0xFF0C5227),
    removedBg = Color(0xFFFFDAD6),
    removedFg = Color(0xFF7A1414),
    warningBg = Color(0xFFFFF0C7),
    warningFg = Color(0xFF6E4B00),
)

private val DarkDiffColors = DiffColors(
    addedBg = Color(0xFF174A2B),
    addedFg = Color(0xFFA7F0BC),
    removedBg = Color(0xFF691818),
    removedFg = Color(0xFFFFCFC9),
    warningBg = Color(0xFF523900),
    warningFg = Color(0xFFFFDF8E),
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
