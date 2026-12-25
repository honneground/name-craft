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
) {
    val hasBlockingIssue: Boolean
        get() = issues.any { it.severity == IssueSeverity.BLOCKING }

    val hasWarning: Boolean
        get() = issues.any { it.severity == IssueSeverity.WARNING }
}

data class PreviewSummary(
    val totalMatched: Int = 0,
    val changedCount: Int = 0,
    val blockingCount: Int = 0,
    val warningCount: Int = 0,
)
