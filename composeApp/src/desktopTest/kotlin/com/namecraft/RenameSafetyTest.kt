package com.namecraft

import com.namecraft.engine.DiffAlgorithm
import com.namecraft.engine.JournalRecovery
import com.namecraft.engine.LogRenameJournal
import com.namecraft.engine.RenameOperations
import com.namecraft.engine.TwoPhaseRenameExecutor
import com.namecraft.model.ExecutionResult
import com.namecraft.model.PreviewItem
import com.namecraft.model.UndoBatch
import com.namecraft.platform.AppendLog
import com.namecraft.platform.DesktopFileSystem
import com.namecraft.engine.DetailsReader
import com.namecraft.platform.DesktopRenameOperations
import com.namecraft.platform.DesktopStorage
import com.namecraft.platform.LogBusyException
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.name
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Everything here runs against the real filesystem. Each file's content identifies it. */
class RenameSafetyTest {
    private class Killed : Error("process died")

    private class MemoryLog : AppendLog {
        val lines = mutableListOf<String>()
        override suspend fun append(line: String, durable: Boolean) { lines += line }
        override suspend fun close() = Unit
        override suspend fun discard() = lines.clear()
    }

    /** Dies at the [killAt]-th rename, either just before or just after it reaches the disk. */
    private class MortalOps(private val killAt: Int, private val afterRename: Boolean) : RenameOperations {
        private val real = DesktopRenameOperations()
        private var count = 0
        override suspend fun rename(itemRef: String, newName: String): Result<String> {
            val dies = ++count == killAt
            if (dies && !afterRename) throw Killed()
            val result = real.rename(itemRef, newName)
            if (dies) throw Killed()
            return result
        }
        override suspend fun exists(itemRef: String) = real.exists(itemRef)
        override suspend fun resolveChildRef(parentRef: String, name: String) = real.resolveChildRef(parentRef, name)
        override suspend fun parentRefOf(itemRef: String) = real.parentRefOf(itemRef)
    }

    private fun withDir(block: suspend (Path) -> Unit) {
        val dir = Files.createTempDirectory("namecraft-safety-")
        try {
            runBlocking { block(dir) }
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    private fun Path.write(relative: String) {
        val file = resolve(relative)
        Files.createDirectories(file.parent)
        Files.writeString(file, relative)
    }

    /** relative path -> content */
    private fun Path.snapshot(): Map<String, String> = toFile().walkTopDown().filter { it.isFile }
        .associate { it.relativeTo(toFile()).invariantSeparatorsPath to it.readText() }

    private suspend fun previews(dir: Path, rename: (String) -> String): List<PreviewItem> =
        DesktopFileSystem().scanRoot(dir.toString(), true) {}.map { item ->
            val newName = rename(item.name)
            val diff = DiffAlgorithm.diff(item.name, newName)
            PreviewItem(item, newName, newName != item.name, diff.oldSegments, diff.newSegments, emptyList())
        }

    private val tree = listOf("a.txt", "b.txt", "1.txt", "2.txt", "3.txt", "Case.md", "Dir/a.txt", "Dir/b.txt", "Dir/Sub/1.txt")
    private val names = mapOf(
        "a.txt" to "b.txt", "b.txt" to "a.txt", "1.txt" to "2.txt", "2.txt" to "3.txt", "3.txt" to "4.txt",
        "Case.md" to "case.md", "Dir" to "Folder", "Sub" to "Nested",
    )

    private suspend fun run(dir: Path, ops: RenameOperations, log: AppendLog): ExecutionResult =
        TwoPhaseRenameExecutor.execute(previews(dir) { names[it] ?: it }, ops, "", "t", 1L, LogRenameJournal(log))

    @Test
    fun existingFileIsNeverOverwritten() = withDir { dir ->
        dir.write("a.txt")
        dir.write("existing.txt")
        val result = DesktopRenameOperations().rename(dir.resolve("a.txt").toString(), "existing.txt")
        assertEquals("'existing.txt' already exists", result.exceptionOrNull()?.message)
        assertEquals(mapOf("a.txt" to "a.txt", "existing.txt" to "existing.txt"), dir.snapshot())
    }

    @Test
    fun namesCannotEscapeTheFolder() = withDir { dir ->
        dir.write("sub/a.txt")
        for (name in listOf("../a.txt", "x/a.txt", "..", "")) {
            assertTrue(DesktopRenameOperations().rename(dir.resolve("sub/a.txt").toString(), name).isFailure, name)
        }
        assertEquals(setOf("sub/a.txt"), dir.snapshot().keys)
    }

    @Test
    fun mixedTreeRenamesAndUndoes() = withDir { dir ->
        tree.forEach { dir.write(it) }
        val before = dir.snapshot()
        val result = run(dir, DesktopRenameOperations(), MemoryLog())
        assertEquals(0, result.failed)
        val after = dir.snapshot()
        assertEquals("b.txt", after["a.txt"])
        assertEquals("1.txt", after["2.txt"])
        assertEquals("3.txt", after["4.txt"])
        assertEquals("Dir/Sub/1.txt", after["Folder/Nested/2.txt"])
        assertTrue("case.md" in after)

        val undo = TwoPhaseRenameExecutor.undo(assertNotNull(result.undoBatch), DesktopRenameOperations(), "u", 2L)
        assertEquals(0, undo.failed + undo.skipped)
        assertNull(undo.undoBatch)
        assertEquals(before, dir.snapshot())
    }

    @Test
    fun crashAtAnyStepOfARenameIsFullyRecoverable() {
        var step = 1
        var finished = false
        while (!finished) {
            for (afterRename in listOf(false, true)) withDir { dir ->
                tree.forEach { dir.write(it) }
                val before = dir.snapshot()
                val log = MemoryLog()
                try {
                    run(dir, MortalOps(step, afterRename), log)
                    finished = true
                } catch (_: Killed) {
                    recoverAndRestore(log.lines, before, dir, "rename step $step afterRename=$afterRename")
                }
            }
            step++
        }
        assertTrue(step > 10)
    }

    @Test
    fun crashAtAnyStepOfAnUndoIsFullyRecoverable() {
        var step = 1
        var finished = false
        while (!finished) {
            for (afterRename in listOf(false, true)) withDir { dir ->
                tree.forEach { dir.write(it) }
                val before = dir.snapshot()
                val batch = assertNotNull(run(dir, DesktopRenameOperations(), MemoryLog()).undoBatch)
                val log = MemoryLog()
                try {
                    TwoPhaseRenameExecutor.undo(batch, MortalOps(step, afterRename), "u", 2L, LogRenameJournal(log))
                    finished = true
                } catch (_: Killed) {
                    recoverAndRestore(log.lines, before, dir, "undo step $step afterRename=$afterRename")
                }
            }
            step++
        }
    }

    private suspend fun recoverAndRestore(lines: List<String>, before: Map<String, String>, dir: Path, label: String) {
        val torn = lines + "{\"entry\":0,\"sta"
        val batch: UndoBatch? = JournalRecovery.recover(torn, DesktopRenameOperations())
        if (batch != null) {
            val undo = TwoPhaseRenameExecutor.undo(batch, DesktopRenameOperations(), "again", 3L)
            assertEquals(0, undo.failed, label)
        }
        assertEquals(before, dir.snapshot(), label)
    }

    @Test
    fun randomBatchesNeverLoseAFile() {
        val random = Random(20261225)
        repeat(60) { round ->
            withDir { dir ->
                val all = List(12) { "f$it.txt" }
                all.forEach { dir.write(it) }
                val before = dir.snapshot()
                // Deliberately unvalidated: includes duplicates and collisions with untouched files.
                val plan = all.associateWith { if (random.nextInt(4) == 0) it else "f${random.nextInt(16)}.txt" }
                val result = TwoPhaseRenameExecutor.execute(
                    previews(dir) { plan.getValue(it) }, DesktopRenameOperations(), "", "t", 1L,
                )
                assertEquals(before.values.toSet(), dir.snapshot().values.toSet(), "round $round")
                assertTrue(dir.snapshot().keys.none { it.startsWith("__nc") }, "round $round")
                result.undoBatch?.let {
                    val undo = TwoPhaseRenameExecutor.undo(it, DesktopRenameOperations(), "u", 2L)
                    assertEquals(0, undo.failed, "round $round")
                }
                assertEquals(before, dir.snapshot(), "round $round")
            }
        }
    }

    @Test
    fun failedUndoStaysRetryable() = withDir { dir ->
        dir.write("a.txt")
        val result = TwoPhaseRenameExecutor.execute(previews(dir) { "b.txt" }, DesktopRenameOperations(), "", "t", 1L)
        Files.writeString(dir.resolve("a.txt"), "someone else's")
        val first = TwoPhaseRenameExecutor.undo(result.undoBatch!!, DesktopRenameOperations(), "u", 2L)
        assertEquals(1, first.failed)
        assertEquals("someone else's", Files.readString(dir.resolve("a.txt")))

        Files.delete(dir.resolve("a.txt"))
        val second = TwoPhaseRenameExecutor.undo(assertNotNull(first.undoBatch), DesktopRenameOperations(), "u2", 3L)
        assertEquals(1, second.succeeded)
        assertEquals(mapOf("a.txt" to "a.txt"), dir.snapshot())
    }

    @Test
    fun pickedFilesKnowTheirNeighboursAndNeverWidenScope() = withDir { dir ->
        listOf("a.txt", "b.txt", "x.txt", "Dir/c.txt").forEach { dir.write(it) }
        val fs = DesktopFileSystem()
        val picked = assertNotNull(
            fs.loadDroppedFiles(
                listOf("Dir", "Dir/c.txt", "a.txt", "a.txt").map { dir.resolve(it).toFile() },
                includeSubfolders = true,
            ) {},
        )
        assertEquals(listOf("Dir", "a.txt", "c.txt").sorted(), picked.items.map { it.name }.sorted())
        assertTrue(picked.items.first { it.name == "c.txt" }.depth > picked.items.first { it.name == "Dir" }.depth)
        assertEquals(setOf("b.txt", "x.txt"), picked.occupiedNames[dir.toString()])
        val again = assertNotNull(fs.scanSelection(picked.selectionRefs!!, false) {})
        assertEquals(3, again.items.size)
    }

    @Test
    fun settingsAreReplacedAtomicallyAndTheJournalHasOneOwner() = withDir { dir ->
        val storage = DesktopStorage(dir.toFile())
        assertTrue(storage.writeText("k", "one"))
        assertTrue(storage.writeText("k", "two"))
        assertEquals("two", storage.readText("k"))
        assertTrue(Files.list(dir).use { files -> files.noneMatch { it.name.endsWith(".tmp") } })

        val log = assertNotNull(storage.openLog("j"))
        log.append("line 1")
        assertFailsWith<LogBusyException> { DesktopStorage(dir.toFile()).openLog("j") }
        assertNull(storage.readLeftoverLog("j"), "a running batch must not look interrupted")
        log.close()
        assertEquals(listOf("line 1"), storage.readLeftoverLog("j"))
        assertNotNull(storage.openLog("j", keep = true)).apply { append("line 2", durable = true) }.close()
        assertEquals(listOf("line 1", "", "line 2"), storage.readLeftoverLog("j"))
        storage.deleteLeftoverLog("j")
        assertNull(storage.readLeftoverLog("j"))
    }

    @Test
    fun unsetCameraClocksAreNotDates() {
        assertEquals("2026-07-04T10:15:00", DetailsReader.normalizeDate("2026:07:04 10:15:00"))
        assertNull(DetailsReader.normalizeDate("0000:00:00 00:00:00"))
        assertNull(DetailsReader.normalizeDate("    :  :     :  :  "))
    }
}
