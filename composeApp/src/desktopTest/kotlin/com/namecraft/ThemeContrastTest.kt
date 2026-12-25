package com.namecraft

import com.namecraft.model.AppSettings
import com.namecraft.model.ChangePalette
import com.namecraft.model.DarkStyle
import com.namecraft.model.SurfaceTint
import com.namecraft.ui.theme.colorSchemeFor
import com.namecraft.ui.theme.contrast
import com.namecraft.ui.theme.diffColorsFor
import com.namecraft.ui.theme.selection
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue

/** Whatever color the user picks, every text has to stay readable (WCAG AA: 4.5). */
class ThemeContrastTest {
    private val accents = listOf(0x000000, 0xFFFFFF, 0xFFFF00, 0x00FF00, 0x0000FF, 0x2457F0, 0x52525B) +
        Random(7).let { random -> List(60) { random.nextInt(0x1000000) } }

    @Test
    fun everyCombinationIsReadable() {
        for (accent in accents) for (tint in SurfaceTint.entries) for (style in DarkStyle.entries) for (high in listOf(false, true)) {
            for (dark in listOf(false, true)) {
                val settings = AppSettings(accent = accent, surfaceTint = tint, darkStyle = style, highContrast = high)
                val c = colorSchemeFor(settings, dark)
                val surfaces = listOf(c.surface, c.surfaceBright, c.surfaceContainer, c.surfaceContainerHigh)
                val pairs = surfaces.flatMap { listOf(c.onSurface to it, c.onSurfaceVariant to it) } +
                    listOf(c.surface, c.surfaceBright).flatMap { listOf(c.primary to it, c.error to it) } +
                    listOf(
                        c.onPrimary to c.primary,
                        c.onError to c.error,
                        c.onPrimaryContainer to c.primaryContainer,
                        c.onPrimaryContainer to c.selection,
                        c.onSecondaryContainer to c.secondaryContainer,
                        c.inverseOnSurface to c.inverseSurface,
                        c.inversePrimary to c.inverseSurface,
                        c.onSurfaceVariant to c.surfaceContainerHighest,
                    )
                pairs.forEachIndexed { i, (text, background) ->
                    val ratio = contrast(text, background)
                    assertTrue(ratio >= 4.5, "pair $i has $ratio for ${accent.toString(16)}, $tint, $style, high=$high, dark=$dark")
                }
            }
        }
    }

    @Test
    fun markedChangesAreReadable() {
        for (accent in accents) for (palette in ChangePalette.entries) for (style in DarkStyle.entries) for (dark in listOf(false, true)) {
            val settings = AppSettings(accent = accent, changePalette = palette, darkStyle = style)
            val d = diffColorsFor(settings, dark)
            val list = colorSchemeFor(settings, dark).surfaceBright
            for ((text, background) in listOf(
                d.addedFg to d.addedBg, d.removedFg to d.removedBg, d.addedFg to list, d.removedFg to list, d.warningFg to list,
            )) {
                assertTrue(contrast(text, background) >= 4.5, "${accent.toString(16)}, $palette, $style, dark=$dark")
            }
        }
    }
}
