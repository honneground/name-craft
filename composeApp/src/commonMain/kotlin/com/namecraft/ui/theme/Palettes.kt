package com.namecraft.ui.theme

import androidx.compose.ui.graphics.Color
import com.namecraft.model.AppSettings

/** A named look. Backgrounds, selections and text all follow from the one color. */
data class Palette(val name: String, val accent: Int)

val Palettes = listOf(
    Palette("Cobalt", AppSettings.DEFAULT_ACCENT),
    Palette("Lagoon", 0x12685C),
    Palette("Pine", 0x3D7440),
    Palette("Plum", 0x6A509C),
    Palette("Rose", 0xA34468),
    Palette("Clay", 0xA04F35),
    Palette("Amber", 0x96590F),
    Palette("Graphite", 0x4A586C),
)

/** The three tones that sum up a palette: the color itself, a lighter relative and a pale tint. */
class SwatchColors(val sample: Color, val companion: Color, val tint: Color)

fun swatchFor(accent: Int): SwatchColors {
    val base = Oklch.of(accent)
    return SwatchColors(
        sample = Color(0xFF000000 or accent.toLong()),
        companion = Oklch(0.79, minOf(base.c, 0.105), base.h).toColor(),
        tint = Oklch(0.925, minOf(base.c * 0.45, 0.05), base.h).toColor(),
    )
}

/** The accent with another hue, vivid enough to be told apart from gray. */
fun accentWithHue(accent: Int, hue: Float): Int {
    val base = Oklch.of(accent)
    val color = Oklch(base.l.coerceIn(0.48, 0.62), base.c.coerceIn(0.11, 0.16), hue.toDouble()).toColor()
    fun channel(v: Float) = (v * 255 + 0.5f).toInt()
    return (channel(color.red) shl 16) or (channel(color.green) shl 8) or channel(color.blue)
}

/** The spectrum for picking a hue, brighter than the accents themselves. */
fun spectrum(): List<Color> = (0..360 step 15).map { Oklch(0.70, 0.13, it.toDouble()).toColor() }

fun hueOf(accent: Int): Float = Oklch.of(accent).h.toFloat()
