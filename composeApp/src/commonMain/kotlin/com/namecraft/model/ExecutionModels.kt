package com.namecraft.model

import kotlinx.serialization.Serializable

@Serializable
data class RenameMapping(
    val oldRef: String,
    val newRef: String,
    val oldName: String,
    val newName: String,
    val parentRef: String,
    val depth: Int,
    val isDirectory: Boolean,
    /** Set when date or attributes change too, to bring them back. */
    val before: FileState? = null,
    /** Set when the item goes to another folder. */
    val movedTo: String? = null,
)

@Serializable
data class UndoBatch(
    val id: String,
    val timestampMillis: Long,
    val rootLabel: String,
    val mappings: List<RenameMapping>,
)

enum class LogLevel {
    INFO,
    SUCCESS,
    WARNING,
    ERROR,
}

data class ActivityLogEntry(
    val id: String,
    val timestampMillis: Long,
    val level: LogLevel,
    val sourceName: String,
    val targetName: String,
    val message: String,
)

data class ExecutionResult(
    val totalAttempted: Int,
    val succeeded: Int,
    val failed: Int,
    val skipped: Int,
    /** What can (still) be undone after this run; null when nothing is left to restore. */
    val undoBatch: UndoBatch?,
    val logs: List<ActivityLogEntry>,
)
