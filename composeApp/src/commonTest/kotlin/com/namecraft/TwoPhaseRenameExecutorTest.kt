package com.namecraft

import com.namecraft.engine.DiffAlgorithm
import com.namecraft.engine.RenameOperations
import com.namecraft.engine.TwoPhaseRenameExecutor
import com.namecraft.model.FileItem
import com.namecraft.model.LogLevel
import com.namecraft.model.PreviewItem
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private class InMemoryRenameOps(
    initialEntries: Set<String>,
    private val failOnTarget: Set<String> = emptySet(),
) : RenameOperations {
    val entries = initialEntries.toMutableSet()

    override suspend fun rename(itemRef: String, newName: String): Result<String> = runCatching {
        if (itemRef !in entries) error("Missing source: $itemRef")
        if (newName in failOnTarget) error("Simulated failure for $newName")
        val parent = itemRef.substringBeforeLast('/')
        val target = "$parent/$newName"
        if (entries.any { it.equals(target, ignoreCase = true) && it != itemRef }) {
            error("Destination exists: $target")
        }
        entries.remove(itemRef)
        entries.add(target)
        // Update nested entries if directory.
        val oldPrefix = "$itemRef/"
        val nested = entries.filter { it.startsWith(oldPrefix) }.toList()
        for (child in nested) {
            entries.remove(child)
            entries.add("$target/${child.removePrefix(oldPrefix)}")
        }
        target
    }

    override suspend fun exists(itemRef: String): Boolean = itemRef in entries

    override suspend fun resolveChildRef(parentRef: String, name: String): String? {
        val candidate = "$parentRef/$name"
        return if (candidate in entries) candidate else null
    }

    override suspend fun parentRefOf(itemRef: String): String? = itemRef.substringBeforeLast('/')
}

class TwoPhaseRenameExecutorTest {

    private fun preview(ref: String, newName: String, isDir: Boolean = false, depth: Int = 0): PreviewItem {
        val name = ref.substringAfterLast('/')
        val parent = ref.substringBeforeLast('/')
        val item = FileItem(id = ref, name = name, parentRef = parent, isDirectory = isDir, depth = depth, platformRef = ref)
        val diff = DiffAlgorithm.diff(name, newName)
        return PreviewItem(item, newName, name != newName, diff.oldSegments, diff.newSegments, emptyList())
    }

    @Test
    fun swapsTwoFilesAndThreeWayCycleAndUndoesCleanly() = runTest {
        val ops = InMemoryRenameOps(setOf("/r/a.jpg", "/r/b.jpg", "/r/c.jpg"))
        val items = listOf(
            preview("/r/a.jpg", "b.jpg"),
            preview("/r/b.jpg", "c.jpg"),
            preview("/r/c.jpg", "a.jpg"),
        )
        val exec = TwoPhaseRenameExecutor.execute(items, ops, "r", "tok1", 1000L)
        assertEquals(3, exec.succeeded)
        assertEquals(0, exec.failed)
        assertNotNull(exec.undoBatch)
        assertEquals(setOf("/r/b.jpg", "/r/c.jpg", "/r/a.jpg"), ops.entries)

        val undo = TwoPhaseRenameExecutor.undo(exec.undoBatch, ops, "tok2", 2000L)
        assertEquals(3, undo.succeeded)
        assertEquals(0, undo.failed)
        assertEquals(0, undo.skipped)
    }

    @Test
    fun renamesParentAndChildThenRestoresInReverseOrder() = runTest {
        val ops = InMemoryRenameOps(setOf("/r/oldDir", "/r/oldDir/oldFile.txt"))
        val items = listOf(
            preview("/r/oldDir", "newDir", isDir = true, depth = 0),
            preview("/r/oldDir/oldFile.txt", "newFile.txt", isDir = false, depth = 1),
        )
        val exec = TwoPhaseRenameExecutor.execute(items, ops, "r", "tokA", 1000L)
        assertEquals(2, exec.succeeded)
        assertEquals(setOf("/r/newDir", "/r/newDir/newFile.txt"), ops.entries)

        val undo = TwoPhaseRenameExecutor.undo(exec.undoBatch!!, ops, "tokB", 2000L)
        assertEquals(2, undo.succeeded)
        assertEquals(setOf("/r/oldDir", "/r/oldDir/oldFile.txt"), ops.entries)
    }

    @Test
    fun partialFailureRevertsAndLogsWithoutAbortingBatch() = runTest {
        val ops = InMemoryRenameOps(
            initialEntries = setOf("/r/one.txt", "/r/two.txt"),
            failOnTarget = setOf("two_new.txt"),
        )
        val items = listOf(
            preview("/r/one.txt", "one_new.txt"),
            preview("/r/two.txt", "two_new.txt"),
        )
        val exec = TwoPhaseRenameExecutor.execute(items, ops, "r", "tokFail", 1000L)
        assertEquals(1, exec.succeeded)
        assertEquals(1, exec.failed)
        assertEquals(setOf("/r/one_new.txt", "/r/two.txt"), ops.entries)
        assertTrue(exec.logs.any { it.level == LogLevel.ERROR })
    }

    @Test
    fun undoSkipsExternallyDeletedItemsWithWarning() = runTest {
        val ops = InMemoryRenameOps(setOf("/r/a.txt", "/r/b.txt"))
        val items = listOf(
            preview("/r/a.txt", "a2.txt"),
            preview("/r/b.txt", "b2.txt"),
        )
        val exec = TwoPhaseRenameExecutor.execute(items, ops, "r", "tok1", 1000L)
        // Simulate external deletion of b2.txt
        ops.entries.remove("/r/b2.txt")

        assertNotNull(exec.undoBatch)
        val undo = TwoPhaseRenameExecutor.undo(exec.undoBatch, ops, "tok2", 2000L)
        assertEquals(1, undo.succeeded)
        assertEquals(1, undo.skipped)
        assertTrue(undo.logs.any { it.level == LogLevel.WARNING })
        assertEquals(setOf("/r/a.txt"), ops.entries)
    }
}
