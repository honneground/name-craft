package com.namecraft.engine

import com.namecraft.model.FileChanges
import com.namecraft.model.FileItem
import com.namecraft.model.IssueCode
import com.namecraft.model.IssueSeverity
import com.namecraft.model.StateChange
import com.namecraft.model.TimeSource
import com.namecraft.model.ValidationIssue

/** Works out what a [FileChanges] means for one item. */
class ChangePlanner(private val changes: FileChanges) {
    private val fixed = if (changes.time == TimeSource.FIXED) parseInput(changes.fixedTime) else null

    /** Null when the item already is as wanted. [onIssue] hears when it lacks a usable date. */
    fun plan(item: FileItem, newName: String, onIssue: (ValidationIssue) -> Unit): StateChange? {
        val time = when (changes.time) {
            TimeSource.KEEP -> null
            TimeSource.FIXED -> fixed
            TimeSource.SHIFT -> item.lastModifiedMillis + (changes.shiftHours * 60L + changes.shiftMinutes) * 60_000L
            TimeSource.TAKEN -> item.exifDate?.let(DateFormatter::parse)?.let(DateFormatter::epochMillis)
                .also { if (it == null) onIssue(missing("No date taken in this file, so its date stays")) }
            TimeSource.NAME -> findIn(newName)
                .also { if (it == null) onIssue(missing("No date in this name, so its date stays")) }
        }
        val created = when {
            time == null || !changes.alsoCreated -> null
            changes.time == TimeSource.SHIFT -> item.createdMillis + time - item.lastModifiedMillis
            else -> time
        }
        val hasHiddenAttribute = item.isHidden && !item.name.startsWith('.')
        return StateChange(
            modifiedMillis = time?.takeIf { it != item.lastModifiedMillis },
            createdMillis = created?.takeIf { it != item.createdMillis },
            readOnly = changes.readOnly?.takeIf { it != item.isReadOnly },
            hidden = changes.hidden?.takeIf { it != hasHiddenAttribute },
        ).takeIf { it != StateChange() }
    }

    private fun missing(message: String) = ValidationIssue(IssueSeverity.WARNING, IssueCode.DETAIL_MISSING, message)

    companion object {
        private val dateInName =
            Regex("""(?<!\d)((?:19|20)\d\d)[-_. ]?(0[1-9]|1[0-2])[-_. ]?(0[1-9]|[12]\d|3[01])(?:[-_. T]*([01]\d|2[0-3])[-_.h ]?([0-5]\d)(?:[-_.m ]?([0-5]\d))?)?(?!\d)""")

        /** Reads names like `IMG_20260704_101500` or `2026-07-04 10.15 Lake`. */
        fun findIn(name: String): Long? {
            val found = dateInName.find(name) ?: return null
            val n = found.groupValues.drop(1).map { it.toIntOrNull() ?: 0 }
            return DateFormatter.epochMillis(DateParts(n[0], n[1], n[2], n[3], n[4], n[5]))
        }

        /** Reads what a person typed: `2026-07-04`, with or without a time. */
        fun parseInput(text: String): Long? {
            val iso = text.trim().replace(' ', 'T')
            val full = when (iso.length) {
                16 -> "$iso:00"
                10, 19 -> iso
                else -> return null
            }
            val clean = DetailsReader.normalizeDate(full)?.takeIf { it == full } ?: return null
            return DateFormatter.parse(clean)?.let(DateFormatter::epochMillis)
        }
    }
}
