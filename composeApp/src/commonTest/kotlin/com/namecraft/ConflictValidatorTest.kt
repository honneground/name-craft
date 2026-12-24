package com.namecraft

import com.namecraft.engine.ConflictValidator
import com.namecraft.engine.DiffAlgorithm
import com.namecraft.model.FileItem
import com.namecraft.model.IssueCode
import com.namecraft.model.IssueSeverity
import com.namecraft.model.PreviewItem
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConflictValidatorTest {

    private fun preview(id: String, oldName: String, newName: String, parent: String = "/dir", isDir: Boolean = false): PreviewItem {
        val item = FileItem(id = id, name = oldName, parentRef = parent, isDirectory = isDir)
        val diff = DiffAlgorithm.diff(oldName, newName)
        return PreviewItem(
            item = item,
            newName = newName,
            isChanged = oldName != newName,
            oldDiff = diff.oldSegments,
            newDiff = diff.newSegments,
            issues = emptyList(),
        )
    }

    @Test
    fun detectsBatchDuplicatesCaseInsensitively() {
        val c1 = preview("1", "a.jpg", "photo.jpg")
        val c2 = preview("2", "b.jpg", "PHOTO.JPG")
        val validated = ConflictValidator.validate(listOf(c1, c2), listOf(c1.item, c2.item))
        assertTrue(validated[0].issues.any { it.code == IssueCode.DUPLICATE_IN_BATCH && it.severity == IssueSeverity.BLOCKING })
        assertTrue(validated[1].issues.any { it.code == IssueCode.DUPLICATE_IN_BATCH && it.severity == IssueSeverity.BLOCKING })
    }

    @Test
    fun allowsMutualSwapWithoutCollision() {
        val c1 = preview("1", "a.jpg", "b.jpg")
        val c2 = preview("2", "b.jpg", "a.jpg")
        val validated = ConflictValidator.validate(listOf(c1, c2), listOf(c1.item, c2.item))
        assertFalse(validated[0].hasBlockingIssue)
        assertFalse(validated[1].hasBlockingIssue)
    }

    @Test
    fun detectsCollisionWithUnselectedSibling() {
        val c1 = preview("1", "a.jpg", "existing.jpg")
        val sibling = FileItem(id = "2", name = "existing.jpg", parentRef = "/dir")
        val validated = ConflictValidator.validate(listOf(c1), listOf(c1.item, sibling))
        assertTrue(validated[0].issues.any { it.code == IssueCode.COLLISION_WITH_EXISTING })
    }

    @Test
    fun detectsIllegalCharsReservedNamesEmptyAndTrailingDot() {
        val empty = preview("1", "a.txt", "")
        val illegal = preview("2", "b.txt", "bad:name?.txt")
        val reserved = preview("3", "c.txt", "CON.txt")
        val trailing = preview("4", "d.txt", "hello.")
        val items = listOf(empty, illegal, reserved, trailing)
        val validated = ConflictValidator.validate(items, items.map { it.item })

        assertTrue(validated[0].issues.any { it.code == IssueCode.EMPTY_NAME })
        assertTrue(validated[1].issues.any { it.code == IssueCode.ILLEGAL_CHARACTER })
        assertTrue(validated[2].issues.any { it.code == IssueCode.RESERVED_WINDOWS_NAME })
        assertTrue(validated[3].issues.any { it.code == IssueCode.TRAILING_DOT_OR_SPACE })
    }

    @Test
    fun warnsOnExtensionChangeAndLongPath() {
        val ext = preview("1", "photo.jpg", "photo.png")
        val longName = "a".repeat(245) + ".txt"
        val longItem = preview("2", "short.txt", longName)
        val validated = ConflictValidator.validate(listOf(ext, longItem), listOf(ext.item, longItem.item))

        assertTrue(validated[0].issues.any { it.code == IssueCode.EXTENSION_CHANGED && it.severity == IssueSeverity.WARNING })
        assertFalse(validated[0].hasBlockingIssue)
        assertTrue(validated[1].issues.any { it.code == IssueCode.PATH_TOO_LONG && it.severity == IssueSeverity.WARNING })
        assertFalse(validated[1].hasBlockingIssue)
    }
}
