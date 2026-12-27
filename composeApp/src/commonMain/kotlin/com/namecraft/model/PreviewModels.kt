package com.namecraft.model

enum class DiffType {
    UNCHANGED,
    ADDED,
    REMOVED,
}

data class DiffSegment(
    val text: String,
    val type: DiffType,
)

enum class IssueSeverity {
    BLOCKING,
    WARNING,
}

enum class IssueCode {
    DUPLICATE_IN_BATCH,
    COLLISION_WITH_EXISTING,
    EMPTY_NAME,
    ILLEGAL_CHARACTER,
    RESERVED_WINDOWS_NAME,
    TRAILING_DOT_OR_SPACE,
    PATH_TOO_LONG,
    NAME_TOO_LONG,
    EXTENSION_CHANGED,
    INVALID_REGEX,
    INVALID_SCRIPT,
    DETAIL_MISSING,
    FOLDER_IN_THE_WAY,
}

data class ValidationIssue(
    val severity: IssueSeverity,
    val code: IssueCode,
    val message: String,
)

data class PreviewItem(
    val item: FileItem,
    val newName: String,
    val isChanged: Boolean,
    val oldDiff: List<DiffSegment>,
    val newDiff: List<DiffSegment>,
    val issues: List<ValidationIssue>,
    /** Unchecked by the user: shown, but not part of the batch and not numbered. */
    val isExcluded: Boolean = false,
    /** Typed by the user rather than made by the rules. */
    val isManual: Boolean = false,
    /** New date or attributes, if any. */
    val change: StateChange? = null,
    /** The folder inside the destination: `2026/07`. */
    val folder: String = "",
    /** Part of a transfer, but already in the right place. */
    val stays: Boolean = false,
) {
    /** Whether the batch does anything to this item. */
    val isAffected: Boolean
        get() = isChanged || change != null

    val hasBlockingIssue: Boolean
        get() = issues.any { it.severity == IssueSeverity.BLOCKING }

    val hasWarning: Boolean
        get() = issues.any { it.severity == IssueSeverity.WARNING }
}

data class PreviewSummary(
    val totalMatched: Int = 0,
    val excludedCount: Int = 0,
    val changedCount: Int = 0,
    val blockingCount: Int = 0,
    val warningCount: Int = 0,
    /** How many numbers the batch takes; files that are kept together share one. */
    val numberedCount: Int = 0,
)
