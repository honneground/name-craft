package com.namecraft.engine

import com.namecraft.model.ActivityLogEntry
import com.namecraft.model.LogLevel

internal class LogCollector(private val token: String, private val nowMillis: Long) {
    val entries = mutableListOf<ActivityLogEntry>()

    fun add(level: LogLevel, source: String, target: String, message: String) {
        entries += ActivityLogEntry(
            id = "${token}_${entries.size}",
            timestampMillis = nowMillis,
            level = level,
            sourceName = source,
            targetName = target,
            message = message,
        )
    }
}
