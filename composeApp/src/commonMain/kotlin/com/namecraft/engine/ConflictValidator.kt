package com.namecraft.engine

import com.namecraft.model.FileItem
import com.namecraft.model.IssueCode
import com.namecraft.model.IssueSeverity
import com.namecraft.model.PreviewItem
import com.namecraft.model.ValidationIssue
import com.namecraft.model.splitName

object ConflictValidator {
    private const val PATH_WARNING_LENGTH = 240

    /** Limit of NTFS and APFS in characters, and of ext4 and Android storage in UTF-8 bytes. */
    private const val MAX_NAME_LENGTH = 255
    private val illegalChars = charArrayOf('<', '>', ':', '"', '/', '\\', '|', '?', '*')
    private val reservedWindowsNames = setOf(
        "CON", "PRN", "AUX", "NUL", "CONIN$", "CONOUT$",
        "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
        "COM\u00B9", "COM\u00B2", "COM\u00B3", "LPT\u00B9", "LPT\u00B2", "LPT\u00B3",
        "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
    )

    /** The nearest name to [text] that a folder can have on every system. */
    internal fun folderName(text: String): String {
        val name = text.map { if (it.code < 0x20 || it in illegalChars) '_' else it }.joinToString("")
            .trim().take(100).trimEnd('.', ' ').let { if (hasLoneSurrogate(it)) it.dropLast(1) else it }
        return if (name.substringBefore('.').trimEnd(' ').uppercase() in reservedWindowsNames) "_$name" else name
    }

    /**
     * Validates candidate rename results against naming rules, batch duplicates,
     * and collisions with non-selected siblings in the same parent directory.
     *
     * Entries that keep their name are never blocked for the name they already have; otherwise one
     * odd but untouched file would prevent renaming everything else.
     *
     * [occupiedNames] lists, per parentRef, names on disk that are missing from [allKnownItems].
     */
    fun validate(
        candidates: List<PreviewItem>,
        allKnownItems: List<FileItem>,
        occupiedNames: Map<String, Set<String>> = emptyMap(),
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

        for ((parentRef, names) in occupiedNames) {
            val siblings = externalSiblings.getOrPut(parentRef) { HashSet() }
            names.mapTo(siblings) { it.lowercase() }
        }

        // Map of (parentRef, lowercaseTargetName) -> count within batch (to detect duplicates).
        val targetCounts = HashMap<Pair<String, String>, Int>(candidates.size * 2)
        val changedTargets = HashSet<Pair<String, String>>()
        for (c in candidates) {
            if (c.newName.isNotEmpty()) {
                val key = c.item.parentRef to c.newName.lowercase()
                targetCounts[key] = (targetCounts[key] ?: 0) + 1
                if (c.isChanged) changedTargets += key
            }
        }

        return candidates.map { candidate ->
            val extraIssues = mutableListOf<ValidationIssue>()
            val newName = candidate.newName
            val item = candidate.item

            val lowerKey = item.parentRef to newName.lowercase()
            if ((targetCounts[lowerKey] ?: 0) > 1 && lowerKey in changedTargets) {
                extraIssues += ValidationIssue(
                    severity = IssueSeverity.BLOCKING,
                    code = IssueCode.DUPLICATE_IN_BATCH,
                    message = "Duplicate target name in the same folder",
                )
            }

            if (!candidate.isChanged) {
                // Nothing will happen to this entry.
            } else if (newName.isEmpty() || newName == "." || newName == "..") {
                extraIssues += ValidationIssue(
                    severity = IssueSeverity.BLOCKING,
                    code = IssueCode.EMPTY_NAME,
                    message = "File name cannot be empty, '.' or '..'",
                )
            } else {
                val badChar = newName.firstOrNull { ch -> ch.code < 0x20 || ch in illegalChars }
                if (badChar == null && hasLoneSurrogate(newName)) {
                    extraIssues += ValidationIssue(
                        severity = IssueSeverity.BLOCKING,
                        code = IssueCode.ILLEGAL_CHARACTER,
                        message = "Contains half of an emoji or symbol",
                    )
                }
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

                val siblingSet = externalSiblings[item.parentRef]
                if (siblingSet != null && newName.lowercase() in siblingSet) {
                    extraIssues += ValidationIssue(
                        severity = IssueSeverity.BLOCKING,
                        code = IssueCode.COLLISION_WITH_EXISTING,
                        message = "Another item in this folder already has this name",
                    )
                }

                if (newName.length > MAX_NAME_LENGTH) {
                    extraIssues += ValidationIssue(
                        severity = IssueSeverity.BLOCKING,
                        code = IssueCode.NAME_TOO_LONG,
                        message = "Name has ${newName.length} characters; the limit is $MAX_NAME_LENGTH",
                    )
                } else if (newName.encodeToByteArray().size > MAX_NAME_LENGTH) {
                    extraIssues += ValidationIssue(
                        severity = IssueSeverity.WARNING,
                        code = IssueCode.NAME_TOO_LONG,
                        message = "Name may be too long for Linux and Android storage",
                    )
                }

                val projectedPathLen = item.parentRef.length + 1 + newName.length
                if (projectedPathLen > PATH_WARNING_LENGTH && !item.parentRef.startsWith("content://")) {
                    extraIssues += ValidationIssue(
                        severity = IssueSeverity.WARNING,
                        code = IssueCode.PATH_TOO_LONG,
                        message = "Path length ($projectedPathLen chars) may exceed limits on some systems",
                    )
                }

                if (!item.isDirectory) {
                    val (_, oldExt) = splitName(item.name, false)
                    val (_, newExt) = splitName(newName, false)
                    if (!oldExt.equals(newExt, ignoreCase = true)) {
                        extraIssues += ValidationIssue(
                            severity = IssueSeverity.WARNING,
                            code = IssueCode.EXTENSION_CHANGED,
                            message = "Extension changed (${extensionLabel(oldExt)} → ${extensionLabel(newExt)})",
                        )
                    }
                }
            }

            if (extraIssues.isEmpty()) candidate
            else candidate.copy(issues = candidate.issues + extraIssues)
        }
    }

    private fun extensionLabel(extension: String) = if (extension.isEmpty()) "none" else ".$extension"

    private fun hasLoneSurrogate(name: String): Boolean {
        var i = 0
        while (i < name.length) {
            val ch = name[i]
            if (ch.isHighSurrogate() && i + 1 < name.length && name[i + 1].isLowSurrogate()) i++
            else if (ch.isSurrogate()) return true
            i++
        }
        return false
    }
}
