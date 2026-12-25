package com.namecraft.engine

import com.namecraft.model.DateStyle
import com.namecraft.platform.utcOffsetMillis

/**
 * Pure Kotlin date formatter (`YYYY-MM-DD`) based on Howard Hinnant's
 * civil-from-days algorithm, avoiding JVM-only date APIs in `commonMain`.
 *
 * The `format` functions work in UTC; the `local` ones match what the system's file manager shows.
 */
object DateFormatter {
    private const val MILLIS_PER_DAY = 86_400_000L

    fun localIsoDate(epochMillis: Long): String =
        if (epochMillis <= 0L) "" else formatIsoDate(epochMillis + utcOffsetMillis(epochMillis))

    /** Date and time to the minute, as shown in the file list. */
    fun localDateTime(epochMillis: Long, style: DateStyle): String {
        if (epochMillis <= 0L) return ""
        val (year, month, day) = localIsoDate(epochMillis).split('-')
        val date = when (style) {
            DateStyle.ISO -> "$year-$month-$day"
            DateStyle.DAY_FIRST -> "$day/$month/$year"
            DateStyle.MONTH_FIRST -> "$month/$day/$year"
        }
        return "$date ${localTimeOfDay(epochMillis).take(5)}"
    }

    fun localTimeOfDay(epochMillis: Long): String =
        if (epochMillis <= 0L) "" else formatTimeOfDay(epochMillis + utcOffsetMillis(epochMillis))

    fun formatIsoDate(epochMillis: Long): String {
        if (epochMillis <= 0L) return ""
        val daysSinceEpoch = Math.floorDivCompat(epochMillis, MILLIS_PER_DAY)
        val (year, month, day) = civilFromDays(daysSinceEpoch)
        return "${pad4(year)}-${pad2(month)}-${pad2(day)}"
    }

    fun formatTimeOfDay(epochMillis: Long): String {
        if (epochMillis <= 0L) return "00:00:00"
        val dayMs = Math.floorModCompat(epochMillis, MILLIS_PER_DAY)
        val totalSeconds = dayMs / 1000L
        val hours = (totalSeconds / 3600L).toInt()
        val minutes = ((totalSeconds % 3600L) / 60L).toInt()
        val seconds = (totalSeconds % 60L).toInt()
        return "${pad2(hours)}:${pad2(minutes)}:${pad2(seconds)}"
    }

    private fun civilFromDays(zInput: Long): Triple<Int, Int, Int> {
        val z = zInput + 719468L
        val era = (if (z >= 0) z else z - 146096L) / 146097L
        val doe = z - era * 146097L
        val yoe = (doe - doe / 1460L + doe / 36524L - doe / 146096L) / 365L
        val y = yoe + era * 400L
        val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
        val mp = (5L * doy + 2L) / 153L
        val d = doy - (153L * mp + 2L) / 5L + 1L
        val m = mp + (if (mp < 10L) 3L else -9L)
        val year = y + (if (m <= 2L) 1L else 0L)
        return Triple(year.toInt(), m.toInt(), d.toInt())
    }

    private fun pad2(value: Int): String = value.toString().padStart(2, '0')
    private fun pad4(value: Int): String = value.toString().padStart(4, '0')

    private object Math {
        fun floorDivCompat(x: Long, y: Long): Long {
            val r = x / y
            return if ((x xor y) < 0L && r * y != x) r - 1L else r
        }

        fun floorModCompat(x: Long, y: Long): Long {
            return x - floorDivCompat(x, y) * y
        }
    }
}
