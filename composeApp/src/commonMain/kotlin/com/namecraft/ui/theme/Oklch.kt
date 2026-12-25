package com.namecraft.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Lightness (0..1), chroma and hue in degrees. Equal lightness looks equally bright for every hue,
 * so one set of lightness steps works for any accent color.
 */
internal data class Oklch(val l: Double, val c: Double, val h: Double) {
    /** Lowers the chroma where the screen cannot show it, rather than shifting the hue. */
    fun toColor(): Color {
        val lightness = l.coerceIn(0.0, 1.0)
        var low = 0.0
        var high = c
        var rgb = linearRgb(lightness, high)
        if (!rgb.inGamut()) {
            repeat(18) {
                val mid = (low + high) / 2
                if (linearRgb(lightness, mid).inGamut()) low = mid else high = mid
            }
            rgb = linearRgb(lightness, low)
        }
        return Color(encode(rgb[0]), encode(rgb[1]), encode(rgb[2]))
    }

    private fun linearRgb(l: Double, c: Double): DoubleArray {
        val a = c * cos(h * PI / 180)
        val b = c * sin(h * PI / 180)
        val lc = (l + 0.3963377774 * a + 0.2158037573 * b).pow(3)
        val mc = (l - 0.1055613458 * a - 0.0638541728 * b).pow(3)
        val sc = (l - 0.0894841775 * a - 1.2914855480 * b).pow(3)
        return doubleArrayOf(
            4.0767416621 * lc - 3.3077115913 * mc + 0.2309699292 * sc,
            -1.2684380046 * lc + 2.6097574011 * mc - 0.3413193965 * sc,
            -0.0041960863 * lc - 0.7034186147 * mc + 1.7076147010 * sc,
        )
    }

    private fun DoubleArray.inGamut() = all { it > -0.0005 && it < 1.0005 }

    private fun encode(v: Double): Float {
        val x = v.coerceIn(0.0, 1.0)
        return (if (x <= 0.0031308) 12.92 * x else 1.055 * x.pow(1 / 2.4) - 0.055).toFloat()
    }

    companion object {
        fun of(rgb: Int): Oklch {
            fun channel(shift: Int): Double {
                val v = (rgb shr shift and 0xFF) / 255.0
                return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
            }
            val r = channel(16)
            val g = channel(8)
            val b = channel(0)
            val lc = (0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b).pow(1.0 / 3)
            val mc = (0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b).pow(1.0 / 3)
            val sc = (0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b).pow(1.0 / 3)
            val a = 1.9779984951 * lc - 2.4285922050 * mc + 0.4505937099 * sc
            val bb = 0.0259040371 * lc + 0.7827717662 * mc - 0.8086757660 * sc
            return Oklch(
                l = 0.2104542553 * lc + 0.7936177850 * mc - 0.0040720468 * sc,
                c = hypot(a, bb),
                h = (atan2(bb, a) * 180 / PI + 360) % 360,
            )
        }
    }
}

/** WCAG contrast ratio between two opaque colors, 1..21. */
internal fun contrast(a: Color, b: Color): Double {
    fun luminance(c: Color): Double {
        fun linear(v: Float) = if (v <= 0.04045f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        return 0.2126 * linear(c.red) + 0.7152 * linear(c.green) + 0.0722 * linear(c.blue)
    }
    val x = luminance(a)
    val y = luminance(b)
    return (max(x, y) + 0.05) / (min(x, y) + 0.05)
}
