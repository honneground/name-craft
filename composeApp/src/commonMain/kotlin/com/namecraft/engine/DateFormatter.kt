package com.namecraft.engine

import com.namecraft.model.DateStyle
import com.namecraft.platform.utcOffsetMillis

/**
 * Pure Kotlin date formatter (`YYYY-MM-DD`) based on Howard Hinnant's
 * civil-from-days algorithm, avoiding JVM-only date APIs in `commonMain`.
 *
 * The `format` functions work in UTC; the `local` ones match what the system's file manager shows.
 */
data class DateParts(val year: Int, val month: Int, val day: Int, val hour: Int = 0, val minute: Int = 0, val second: Int = 0)

const val DEFAULT_DATE_FORMAT = "yyyy-MM-dd"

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

    /** The date and time on the clock on the wall at [epochMillis]. */
    fun localParts(epochMillis: Long): DateParts? =
        if (epochMillis <= 0L) null else partsOf(epochMillis + utcOffsetMillis(epochMillis))

    /** Reads `2026-07-04T10:15:00` or only the day. */
    fun parse(iso: String): DateParts? {
        val numbers = iso.split('-', 'T', ':').map { it.toIntOrNull() ?: return null }
        if (numbers.size < 3) return null
        fun part(i: Int) = numbers.getOrElse(i) { 0 }
        return DateParts(part(0), part(1), part(2), part(3), part(4), part(5))
    }

    /** The moment when clocks on the wall show [parts]. */
    fun epochMillis(parts: DateParts): Long {
        val local = daysFromCivil(parts.year, parts.month, parts.day) * MILLIS_PER_DAY +
            ((parts.hour * 60L + parts.minute) * 60L + parts.second) * 1000L
        // The offset depends on the result; the second round settles it around clock changes.
        val guess = local - utcOffsetMillis(local)
        return local - utcOffsetMillis(guess)
    }

    private fun daysFromCivil(year: Int, month: Int, day: Int): Long {
        val y = if (month <= 2) year - 1L else year.toLong()
        val era = Math.floorDivCompat(y, 400L)
        val yearOfEra = y - era * 400L
        val dayOfYear = (153L * (month + if (month > 2) -3 else 9) + 2L) / 5L + day - 1L
        return era * 146_097L + yearOfEra * 365L + yearOfEra / 4L - yearOfEra / 100L + dayOfYear - 719_468L
    }

    fun iso(shiftedMillis: Long): String = format(partsOf(shiftedMillis), "yyyy-MM-ddTHH:mm:ss")

    /** Replaces `yyyy`, `yy`, `MM`, `dd`, `HH`, `mm` and `ss` in [pattern] and keeps everything else. */
    fun format(parts: DateParts, pattern: String): String = buildString {
        var i = 0
        while (i < pattern.length) {
            var end = i
            while (end < pattern.length && pattern[end] == pattern[i]) end++
            val run = pattern.substring(i, end)
            append(
                when (run) {
                    "yyyy" -> pad4(parts.year)
                    "yy" -> pad2(parts.year % 100)
                    "MM" -> pad2(parts.month)
                    "dd" -> pad2(parts.day)
                    "HH" -> pad2(parts.hour)
                    "mm" -> pad2(parts.minute)
                    "ss" -> pad2(parts.second)
                    else -> run
                },
            )
            i = end
        }
    }

    private fun partsOf(millis: Long): DateParts {
        val (year, month, day) = civilFromDays(Math.floorDivCompat(millis, MILLIS_PER_DAY))
        val seconds = (Math.floorModCompat(millis, MILLIS_PER_DAY) / 1000L).toInt()
        return DateParts(year, month, day, seconds / 3600, seconds % 3600 / 60, seconds % 60)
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
