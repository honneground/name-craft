package com.namecraft.ui.theme

import androidx.compose.ui.graphics.Color

/** A named look. Backgrounds, selections and text all follow from the one color. */
data class Palette(val name: String, val accent: Int)

val Palettes = listOf(
    Palette("Cobalt", 0x2457F0),
    Palette("Lagoon", 0x0F766E),
    Palette("Pine", 0x2F7D32),
    Palette("Amber", 0xB45309),
    Palette("Rose", 0xBE185D),
    Palette("Plum", 0x6D28D9),
    Palette("Graphite", 0x52525B),
)

/** The accent with another hue, vivid enough to be told apart from gray. */
fun accentWithHue(accent: Int, hue: Float): Int {
    val base = Oklch.of(accent)
    val color = Oklch(base.l.coerceIn(0.48, 0.62), base.c.coerceAtLeast(0.14), hue.toDouble()).toColor()
    fun channel(v: Float) = (v * 255 + 0.5f).toInt()
    return (channel(color.red) shl 16) or (channel(color.green) shl 8) or channel(color.blue)
}

/** The spectrum for picking a hue, brighter than the accents themselves. */
fun spectrum(): List<Color> = (0..360 step 15).map { Oklch(0.68, 0.17, it.toDouble()).toColor() }

fun hueOf(accent: Int): Float = Oklch.of(accent).h.toFloat()
