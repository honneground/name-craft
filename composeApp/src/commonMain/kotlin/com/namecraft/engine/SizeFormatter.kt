package com.namecraft.engine

import com.namecraft.model.SizeFormat

object SizeFormatter {
    private val units = listOf("KB", "MB", "GB", "TB")

    fun format(bytes: Long, format: SizeFormat): String = when (format) {
        SizeFormat.BYTES -> grouped(bytes)
        SizeFormat.KILOBYTES -> "${grouped((bytes + 1023) / 1024)} KB"
        SizeFormat.AUTO -> if (bytes < 1024) "$bytes B" else auto(bytes)
    }

    private fun auto(bytes: Long): String {
        var value = bytes / 1024.0
        var unit = 0
        while (value >= 999.5 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        val tenths = (value * 10 + 0.5).toLong()
        val text = if (tenths < 100) "${tenths / 10}.${tenths % 10}" else "${(value + 0.5).toLong()}"
        return "$text ${units[unit]}"
    }

    private fun grouped(value: Long): String =
        value.toString().reversed().chunked(3).joinToString(",").reversed()
}
