package com.namecraft.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.namecraft.model.AppSettings
import com.namecraft.model.CornerStyle
import com.namecraft.model.ThemeMode
import com.namecraft.model.UiDensity

/** Sizes that follow the density and corner settings. Components use these, not their own numbers. */
@Immutable
data class UiMetrics(
    val control: Dp,
    val rowPadding: Dp,
    val gap: Dp,
    val section: Dp,
    val edge: Dp,
    val corner: RoundedCornerShape,
    val cornerSmall: RoundedCornerShape,
    val cornerLarge: RoundedCornerShape,
    /** For cards that show a picture to choose from. */
    val cornerCard: RoundedCornerShape,
    /** Font for file names and patterns. */
    val nameFont: FontFamily,
)

private fun metricsFor(settings: AppSettings): UiMetrics {
    val radius = when (settings.corners) {
        CornerStyle.SQUARE -> 0.dp
        CornerStyle.ROUNDED -> 6.dp
        CornerStyle.ROUND -> 14.dp
    }
    val corner = RoundedCornerShape(radius)
    val small = RoundedCornerShape(radius * 0.67f)
    val large = RoundedCornerShape(radius * 1.6f)
    val card = RoundedCornerShape(
        when (settings.corners) {
            CornerStyle.SQUARE -> 0.dp
            CornerStyle.ROUNDED -> 16.dp
            CornerStyle.ROUND -> 24.dp
        },
    )
    val font = if (settings.monospacedNames) FontFamily.Monospace else FontFamily.Default
    return when (settings.density) {
        UiDensity.COMPACT -> UiMetrics(28.dp, 3.dp, 6.dp, 10.dp, 12.dp, corner, small, large, card, font)
        UiDensity.COMFORTABLE -> UiMetrics(34.dp, 7.dp, 8.dp, 16.dp, 16.dp, corner, small, large, card, font)
        UiDensity.SPACIOUS -> UiMetrics(42.dp, 12.dp, 10.dp, 20.dp, 18.dp, corner, small, large, card, font)
    }
}

val LocalUi = staticCompositionLocalOf { metricsFor(AppSettings()) }
val LocalDiffColors = staticCompositionLocalOf { diffColorsFor(AppSettings(), dark = false) }

/** Few sizes and no extra letter spacing: this is a dense tool, not a poster. */
private val AppTypography: Typography = run {
    fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = 0.sp)
    Typography(
        headlineSmall = style(20, 26, FontWeight.SemiBold),
        titleLarge = style(18, 24, FontWeight.SemiBold),
        titleMedium = style(15, 20, FontWeight.SemiBold),
        titleSmall = style(13, 18, FontWeight.SemiBold),
        bodyLarge = style(14, 20),
        bodyMedium = style(13, 19),
        bodySmall = style(12, 17),
        labelLarge = style(13, 18, FontWeight.Medium),
        labelMedium = style(12, 16, FontWeight.Medium),
        labelSmall = style(11, 15, FontWeight.Medium),
    )
}

@Composable
fun isDarkTheme(settings: AppSettings): Boolean = when (settings.themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}


@Composable
fun NameCraftTheme(
    settings: AppSettings = AppSettings(),
    dynamicLightColorScheme: ColorScheme? = null,
    dynamicDarkColorScheme: ColorScheme? = null,
    content: @Composable () -> Unit,
) {
    val dark = isDarkTheme(settings)
    val dynamic = (if (dark) dynamicDarkColorScheme else dynamicLightColorScheme).takeIf { settings.useSystemColors }
    val colors = dynamic ?: remember(
        dark, settings.accent, settings.darkStyle, settings.surfaceTint, settings.highContrast,
    ) { colorSchemeFor(settings, dark) }
    val diffColors = remember(dark, settings.accent, settings.changePalette) { diffColorsFor(settings, dark) }
    val metrics = remember(settings.density, settings.corners, settings.monospacedNames) { metricsFor(settings) }

    // Scales text, controls and spacing together, so nothing gets clipped at larger sizes.
    val base = LocalDensity.current
    val zoomed = remember(base, settings.zoomPercent) {
        Density(base.density * settings.zoomPercent / 100f, base.fontScale)
    }

    CompositionLocalProvider(
        LocalDiffColors provides diffColors,
        LocalUi provides metrics,
        LocalDensity provides zoomed,
    ) {
        MaterialTheme(
            colorScheme = colors,
            typography = AppTypography,
            shapes = Shapes(
                extraSmall = metrics.cornerSmall,
                small = metrics.corner,
                medium = metrics.corner,
                large = metrics.cornerLarge,
                extraLarge = metrics.cornerLarge,
            ),
        ) {
            // Without a Surface around it, text would default to black.
            CompositionLocalProvider(LocalContentColor provides colors.onSurface) { DisableSelection(content) }
        }
    }
}
