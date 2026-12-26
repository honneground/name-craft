package com.namecraft.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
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
import namecraft.composeapp.generated.resources.Res
import namecraft.composeapp.generated.resources.google_sans_flex_medium
import namecraft.composeapp.generated.resources.google_sans_flex_regular
import namecraft.composeapp.generated.resources.google_sans_flex_semibold
import org.jetbrains.compose.resources.Font

/** Sizes and shapes that follow the density and corner settings. Components use these, not their own numbers. */
@Immutable
data class UiMetrics(
    val control: Dp,
    val rowPadding: Dp,
    /** The colored icon in front of a file name. */
    val tile: Dp,
    val gap: Dp,
    val section: Dp,
    /** Between the window and its containers. */
    val edge: Dp,
    /** Inside a container. */
    val inset: Dp,
    val shapes: UiShapes,
    /** Font for file names and patterns. */
    val nameFont: FontFamily,
)

/**
 * The shape scale of Material 3 Expressive: full rounding for what is pressed, large rounding for
 * containers, and small rounding only where two parts of one group meet.
 */
@Immutable
class UiShapes(private val button: Dp, field: Dp, val joint: Dp, card: Dp, panel: Dp, val menu: Dp, dialog: Dp) {
    val field = RoundedCornerShape(field)
    val inner = RoundedCornerShape(joint)
    val card = RoundedCornerShape(card)
    val panel = RoundedCornerShape(panel)
    val menuShape = RoundedCornerShape(menu)
    val dialog = RoundedCornerShape(dialog)

    /** Never more than half the height, so the corner can be animated. */
    fun buttonRadius(height: Dp): Dp = minOf(button, height / 2)

    fun button(height: Dp) = RoundedCornerShape(buttonRadius(height))

    /** A small square with a picture in it. */
    fun tile(size: Dp) = RoundedCornerShape(minOf(button, size * 0.34f))
}

private fun metricsFor(settings: AppSettings, textFont: FontFamily = FontFamily.Default): UiMetrics {
    val shapes = when (settings.corners) {
        CornerStyle.SQUARE -> UiShapes(button = 5.dp, field = 5.dp, joint = 2.dp, card = 6.dp, panel = 6.dp, menu = 5.dp, dialog = 8.dp)
        CornerStyle.ROUNDED -> UiShapes(button = 100.dp, field = 13.dp, joint = 5.dp, card = 20.dp, panel = 22.dp, menu = 14.dp, dialog = 28.dp)
        CornerStyle.ROUND -> UiShapes(button = 100.dp, field = 22.dp, joint = 8.dp, card = 28.dp, panel = 32.dp, menu = 20.dp, dialog = 36.dp)
    }
    val font = if (settings.monospacedNames) FontFamily.Monospace else textFont
    return when (settings.density) {
        UiDensity.COMPACT -> UiMetrics(30.dp, 3.dp, 20.dp, 6.dp, 10.dp, 8.dp, 12.dp, shapes, font)
        UiDensity.COMFORTABLE -> UiMetrics(36.dp, 5.dp, 26.dp, 8.dp, 14.dp, 12.dp, 16.dp, shapes, font)
        UiDensity.SPACIOUS -> UiMetrics(44.dp, 9.dp, 32.dp, 10.dp, 18.dp, 16.dp, 20.dp, shapes, font)
    }
}

val LocalUi = staticCompositionLocalOf { metricsFor(AppSettings()) }
val LocalDiffColors = staticCompositionLocalOf { diffColorsFor(AppSettings(), dark = false) }

/**
 * Shipped with the app, so that all platforms look alike and every weight really exists: Segoe UI
 * has no medium, and browsers offer no system fonts to draw with. Other scripts fall back to the system.
 */
@Composable
private fun appFont(): FontFamily {
    val regular = Font(Res.font.google_sans_flex_regular, FontWeight.Normal)
    val medium = Font(Res.font.google_sans_flex_medium, FontWeight.Medium)
    val semiBold = Font(Res.font.google_sans_flex_semibold, FontWeight.SemiBold)
    return remember(regular, medium, semiBold) { FontFamily(regular, medium, semiBold) }
}

/** Few sizes and no extra letter spacing: this is a dense tool, not a poster. */
private fun typographyWith(font: FontFamily): Typography {
    fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        TextStyle(
            fontFamily = font, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = 0.sp,
            // Digits of one width keep dates, sizes and numbered names in line.
            fontFeatureSettings = "tnum",
            platformStyle = textRendering,
        )
    return Typography(
        headlineSmall = style(24, 30, FontWeight.SemiBold),
        titleLarge = style(20, 26, FontWeight.SemiBold),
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
    val font = appFont()
    val dynamic = (if (dark) dynamicDarkColorScheme else dynamicLightColorScheme).takeIf { settings.useSystemColors }
    val colors = dynamic ?: remember(
        dark, settings.accent, settings.darkStyle, settings.surfaceTint, settings.highContrast,
    ) { colorSchemeFor(settings, dark) }
    val diffColors = remember(dark, settings.accent, settings.changePalette) { diffColorsFor(settings, dark) }
    val metrics = remember(settings.density, settings.corners, settings.monospacedNames, font) { metricsFor(settings, font) }
    val typography = remember(font) { typographyWith(font) }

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
            motionScheme = MotionScheme.expressive(),
            typography = typography,
            shapes = Shapes(
                extraSmall = metrics.shapes.menuShape,
                small = metrics.shapes.menuShape,
                medium = metrics.shapes.card,
                large = metrics.shapes.panel,
                extraLarge = metrics.shapes.dialog,
            ),
        ) {
            // Without a Surface around it, text would default to black.
            CompositionLocalProvider(LocalContentColor provides colors.onSurface) { DisableSelection(content) }
        }
    }
}
