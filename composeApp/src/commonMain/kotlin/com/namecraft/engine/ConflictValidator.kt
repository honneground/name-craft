package com.namecraft.engine

import com.namecraft.model.FileItem
import com.namecraft.model.IssueCode
import com.namecraft.model.IssueSeverity
import com.namecraft.model.PreviewItem
import com.namecraft.model.ValidationIssue
import com.namecraft.model.splitName

object ConflictValidator {
    private const val PATH_WARNING_LENGTH = 240
    private val illegalChars = charArrayOf('<', '>', ':', '"', '/', '\\', '|', '?', '*')
    private val reservedWindowsNames = setOf(
        "CON", "PRN", "AUX", "NUL",
        "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
        "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
    )

    /**
     * Validates candidate rename results against naming rules, batch duplicates,
     * and collisions with non-selected siblings in the same parent directory.
     */
    fun validate(
        candidates: List<PreviewItem>,
        allKnownItems: List<FileItem>,
    ): List<PreviewItem> {
        val batchItemIds = HashSet<String>(candidates.size * 2)
        for (c in candidates) {
            batchItemIds.add(c.item.id)
        }

        // Map of parentRef -> lowercase names occupied by items NOT participating in this batch.
        val externalSiblings = HashMap<String, MutableSet<String>>()
        for (entry in allKnownItems) {
            if (entry.id !in batchItemIds) {
                externalSiblings
                    .getOrPut(entry.parentRef) { HashSet() }
                    .add(entry.name.lowercase())
            }
        }

        // Map of (parentRef, lowercaseTargetName) -> count within batch (to detect duplicates).
        val targetCounts = HashMap<Pair<String, String>, Int>(candidates.size * 2)
        for (c in candidates) {
            if (c.newName.isNotEmpty()) {
                val key = c.item.parentRef to c.newName.lowercase()
                targetCounts[key] = (targetCounts[key] ?: 0) + 1
            }
        }

        return candidates.map { candidate ->
            val extraIssues = mutableListOf<ValidationIssue>()
            val newName = candidate.newName
            val item = candidate.item

            if (newName.isEmpty() || newName == "." || newName == "..") {
                extraIssues += ValidationIssue(
                    severity = IssueSeverity.BLOCKING,
                    code = IssueCode.EMPTY_NAME,
                    message = "File name cannot be empty, '.' or '..'",
                )
            } else {
                val badChar = newName.firstOrNull { ch -> ch.code < 0x20 || ch in illegalChars }
                if (badChar != null) {
                    val label = if (badChar.code < 0x20) "control character" else "'$badChar'"
                    extraIssues += ValidationIssue(
                        severity = IssueSeverity.BLOCKING,
                        code = IssueCode.ILLEGAL_CHARACTER,
                        message = "Contains illegal character $label",
                    )
                }

                if (newName.endsWith('.') || newName.endsWith(' ')) {
                    extraIssues += ValidationIssue(
                        severity = IssueSeverity.BLOCKING,
                        code = IssueCode.TRAILING_DOT_OR_SPACE,
                        message = "Name cannot end with a dot or space",
                    )
                }

                val basePart = newName.substringBefore('.').trimEnd(' ').uppercase()
                if (basePart in reservedWindowsNames) {
                    extraIssues += ValidationIssue(
                        severity = IssueSeverity.BLOCKING,
                        code = IssueCode.RESERVED_WINDOWS_NAME,
                        message = "'$basePart' is a reserved system name on Windows",
                    )
                }

                val lowerKey = item.parentRef to newName.lowercase()
                if ((targetCounts[lowerKey] ?: 0) > 1) {
                    extraIssues += ValidationIssue(
                        severity = IssueSeverity.BLOCKING,
                        code = IssueCode.DUPLICATE_IN_BATCH,
                        message = "Duplicate target name in the same folder",
                    )
                }

                val siblingSet = externalSiblings[item.parentRef]
                if (candidate.isChanged && siblingSet != null && newName.lowercase() in siblingSet) {
                    extraIssues += ValidationIssue(
                        severity = IssueSeverity.BLOCKING,
                        code = IssueCode.COLLISION_WITH_EXISTING,
                        message = "Conflicts with an existing unselected item in this folder",
                    )
                }

                val projectedPathLen = item.parentRef.length + 1 + newName.length
                if (projectedPathLen > PATH_WARNING_LENGTH) {
                    extraIssues += ValidationIssue(
                        severity = IssueSeverity.WARNING,
                        code = IssueCode.PATH_TOO_LONG,
                        message = "Path length ($projectedPathLen chars) may exceed limits on some systems",
                    )
                }

                if (!item.isDirectory && candidate.isChanged) {
                    val (_, oldExt) = splitName(item.name, false)
                    val (_, newExt) = splitName(newName, false)
                    if (!oldExt.equals(newExt, ignoreCase = false)) {
                        extraIssues += ValidationIssue(
                            severity = IssueSeverity.WARNING,
                            code = IssueCode.EXTENSION_CHANGED,
                            message = "Extension changed (.$oldExt → .$newExt)",
                        )
                    }
                }
            }

            if (extraIssues.isEmpty()) candidate
            else candidate.copy(issues = candidate.issues + extraIssues)
        }
    }
}
