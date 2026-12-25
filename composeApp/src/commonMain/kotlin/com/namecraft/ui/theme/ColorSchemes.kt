package com.namecraft.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.namecraft.model.AppSettings
import com.namecraft.model.ChangePalette
import com.namecraft.model.DarkStyle
import com.namecraft.model.SurfaceTint

@Immutable
data class DiffColors(
    val addedBg: Color,
    val addedFg: Color,
    val removedBg: Color,
    val removedFg: Color,
    val warningFg: Color,
)

private const val RED = 27.0
private const val GREEN = 150.0
private const val BLUE = 250.0
private const val ORANGE = 55.0
private const val AMBER = 75.0

/**
 * Containers ([ColorScheme.surfaceBright]) lie on the window ([ColorScheme.surfaceContainer]), and
 * controls inside a container take the color of the window again. The roles are chosen so that the
 * same holds for the schemes Android derives from the wallpaper.
 *
 * Builds the whole scheme from the accent and the appearance settings. Text colors are pushed
 * until they reach a readable contrast, so no accent can make the interface illegible.
 */
fun colorSchemeFor(settings: AppSettings, dark: Boolean): ColorScheme {
    val accent = Oklch.of(settings.accent)
    val tint = when (settings.surfaceTint) {
        SurfaceTint.NEUTRAL -> 0.0
        SurfaceTint.SUBTLE -> 0.010
        SurfaceTint.STRONG -> 0.026
    } * (accent.c / 0.12).coerceAtMost(1.0)
    fun gray(l: Double) = Oklch(l, tint, accent.h).toColor()
    return if (dark) darkScheme(settings, accent, ::gray) else lightScheme(settings, accent, ::gray)
}

private fun lightScheme(settings: AppSettings, accent: Oklch, gray: (Double) -> Color): ColorScheme {
    val high = settings.highContrast
    val target = if (high) 7.0 else 4.6
    val window = gray(0.95)
    val primary = darkenUntil(accent, target, listOf(window, Color.White))
    val error = darkenUntil(Oklch(0.55, 0.2, RED), target, listOf(window, Color.White))
    val onSurface = gray(if (high) 0.12 else 0.23)
    val onSurfaceVariant = gray(if (high) 0.33 else 0.47)
    return lightColorScheme(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = Oklch(0.92, minOf(accent.c, 0.044), accent.h).toColor(),
        onPrimaryContainer = Oklch(0.33, minOf(accent.c, 0.14), accent.h).toColor(),
        inversePrimary = Oklch(0.8, minOf(accent.c, 0.12), accent.h).toColor(),
        secondary = onSurfaceVariant,
        onSecondary = Color.White,
        secondaryContainer = Oklch(0.90, minOf(accent.c, 0.036), accent.h).toColor(),
        onSecondaryContainer = onSurface,
        tertiary = Oklch(0.66, 0.13, AMBER).toColor(),
        onTertiary = Color.White,
        tertiaryContainer = Oklch(0.94, 0.05, AMBER).toColor(),
        onTertiaryContainer = Oklch(0.35, 0.08, AMBER).toColor(),
        error = error,
        onError = Color.White,
        errorContainer = Oklch(0.94, 0.035, RED).toColor(),
        onErrorContainer = Oklch(0.36, 0.13, RED).toColor(),
        background = window,
        onBackground = onSurface,
        surface = window,
        onSurface = onSurface,
        surfaceVariant = gray(0.935),
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = primary,
        inverseSurface = gray(0.27),
        inverseOnSurface = gray(0.97),
        surfaceContainerLowest = gray(1.0),
        surfaceContainerLow = gray(0.972),
        surfaceContainer = window,
        surfaceContainerHigh = gray(0.93),
        surfaceContainerHighest = gray(0.90),
        surfaceBright = gray(1.0),
        surfaceDim = gray(0.90),
        outline = gray(if (high) 0.45 else 0.70),
        outlineVariant = gray(if (high) 0.70 else 0.90),
    )
}

private fun darkScheme(settings: AppSettings, accent: Oklch, gray: (Double) -> Color): ColorScheme {
    val high = settings.highContrast
    val base = when (settings.darkStyle) {
        DarkStyle.DIM -> 0.27
        DarkStyle.DARK -> 0.20
        DarkStyle.BLACK -> 0.0
    }
    // Steps up from pure black have to be larger to be visible at all.
    val black = settings.darkStyle == DarkStyle.BLACK
    fun step(l: Double) = gray(if (black) 0.12 + l else base + l)
    val window = if (black) Color.Black else gray(base)
    val card = step(0.055)
    val raised = step(0.10)
    val target = if (high) 7.5 else 4.8
    val primary = lightenUntil(Oklch(maxOf(accent.l, 0.68), minOf(accent.c, 0.16), accent.h), target, raised)
    val error = lightenUntil(Oklch(0.72, 0.15, RED), target, raised)
    val onSurface = gray(if (high) 0.99 else 0.92)
    val onSurfaceVariant = gray(if (high) 0.88 else 0.76)
    return darkColorScheme(
        primary = primary,
        onPrimary = Oklch(0.18, minOf(accent.c, 0.05), accent.h).toColor(),
        primaryContainer = Oklch(0.37, minOf(accent.c, 0.08), accent.h).toColor(),
        onPrimaryContainer = Oklch(0.94, minOf(accent.c, 0.04), accent.h).toColor(),
        inversePrimary = Oklch(0.45, minOf(accent.c, 0.16), accent.h).toColor(),
        secondary = onSurfaceVariant,
        onSecondary = gray(0.2),
        secondaryContainer = Oklch(0.35, minOf(accent.c, 0.045), accent.h).toColor(),
        onSecondaryContainer = onSurface,
        tertiary = Oklch(0.78, 0.11, AMBER).toColor(),
        onTertiary = gray(0.2),
        tertiaryContainer = Oklch(0.36, 0.06, AMBER).toColor(),
        onTertiaryContainer = Oklch(0.93, 0.05, AMBER).toColor(),
        error = error,
        onError = Oklch(0.2, 0.06, RED).toColor(),
        errorContainer = Oklch(0.33, 0.08, RED).toColor(),
        onErrorContainer = Oklch(0.92, 0.04, RED).toColor(),
        background = window,
        onBackground = onSurface,
        surface = window,
        onSurface = onSurface,
        surfaceVariant = step(0.09),
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = primary,
        inverseSurface = gray(0.92),
        inverseOnSurface = gray(0.2),
        surfaceContainerLowest = window,
        surfaceContainerLow = step(0.03),
        surfaceContainer = window,
        surfaceContainerHigh = step(0.075),
        surfaceContainerHighest = raised,
        surfaceBright = card,
        surfaceDim = window,
        outline = step(if (high) 0.42 else 0.32),
        outlineVariant = step(if (high) 0.28 else 0.11),
    )
}

/** The chosen part of a group. Stronger than a container, calmer than the main action. */
val ColorScheme.selection: Color get() = lerp(primaryContainer, primary, 0.16f)

/** Background and icon color for a kind of file; gray without a [hue]. */
fun kindColors(hue: Double?, dark: Boolean): Pair<Color, Color> {
    val c = if (hue == null) 0.0 else 1.0
    val h = hue ?: 0.0
    return if (dark) Oklch(0.35, 0.05 * c, h).toColor() to Oklch(0.84, 0.09 * c, h).toColor()
    else Oklch(0.94, 0.035 * c, h).toColor() to Oklch(0.50, 0.12 * c, h).toColor()
}

fun diffColorsFor(settings: AppSettings, dark: Boolean): DiffColors {
    val accent = Oklch.of(settings.accent)
    val (added, removed) = when (settings.changePalette) {
        ChangePalette.GREEN_RED -> GREEN to RED
        ChangePalette.BLUE_ORANGE -> BLUE to ORANGE
        ChangePalette.ACCENT -> accent.h to null
    }
    // Without a second hue, removed text is plain gray.
    fun bg(hue: Double?, chroma: Double) =
        if (hue == null) Oklch(if (dark) 0.33 else 0.92, 0.0, 0.0).toColor()
        else Oklch(if (dark) 0.35 else 0.93, minOf(chroma, if (dark) 0.065 else 0.055), hue).toColor()
    fun fg(hue: Double?, chroma: Double) =
        if (hue == null) Oklch(if (dark) 0.78 else 0.42, 0.0, 0.0).toColor()
        else Oklch(if (dark) 0.88 else 0.38, minOf(chroma, if (dark) 0.10 else 0.12), hue).toColor()
    val addedChroma = if (settings.changePalette == ChangePalette.ACCENT) accent.c else 1.0
    return DiffColors(
        addedBg = bg(added, addedChroma),
        addedFg = fg(added, addedChroma),
        removedBg = bg(removed, 1.0),
        removedFg = fg(removed, 1.0),
        warningFg = Oklch(if (dark) 0.82 else 0.48, 0.12, AMBER).toColor(),
    )
}

private fun darkenUntil(start: Oklch, ratio: Double, against: List<Color>): Color {
    var l = start.l
    while (l > 0.05) {
        val color = start.copy(l = l).toColor()
        if (against.all { contrast(color, it) >= ratio }) return color
        l -= 0.01
    }
    return Color.Black
}

private fun lightenUntil(start: Oklch, ratio: Double, against: Color): Color {
    var l = start.l
    while (l < 0.99) {
        val color = start.copy(l = l).toColor()
        if (contrast(color, against) >= ratio) return color
        l += 0.01
    }
    return Color.White
}
