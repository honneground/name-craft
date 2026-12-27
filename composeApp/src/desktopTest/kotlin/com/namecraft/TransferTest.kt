package com.namecraft

import com.namecraft.engine.Comparison
import com.namecraft.engine.PartWriter
import com.namecraft.engine.TransferJob
import com.namecraft.engine.TransferJournal
import com.namecraft.engine.TransferKind
import com.namecraft.engine.TransferOperations
import com.namecraft.engine.TransferRunner
import com.namecraft.model.Destination
import com.namecraft.model.ExecutionResult
import com.namecraft.model.PreviewItem
import com.namecraft.model.StateChange
import com.namecraft.model.UndoBatch
import com.namecraft.platform.AppendLog
import com.namecraft.platform.DesktopFileSystem
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * Interrupts transfers wherever that is possible, on a real disk. The file names say what is in
 * the files, so nothing can be lost, damaged or doubled without being noticed.
 */
abstract class TransferTestBase {
    protected class Killed : Error("process died")

    protected class MemoryLog(val lines: MutableList<String> = mutableListOf()) : AppendLog {
        override suspend fun append(line: String, durable: Boolean) { lines += line }
        override suspend fun close() = Unit
        override suspend fun discard() = lines.clear()
    }

    protected val root = Files.createTempDirectory("namecraft-trf-").toFile()
    protected val from = File(root, "from").apply { mkdirs() }
    protected val to = File(root, "to").apply { mkdirs() }
    protected val real = DesktopFileSystem().transfers
    protected val states = DesktopFileSystem().fileChanges
    protected val july = 1_783_160_100_000L

    /** Two blocks and a bit, so that it can be interrupted in the middle. */
    protected val big = Random(7).nextBytes(9 * 1024 * 1024 + 5)

    @AfterTest
    fun cleanUp() {
        root.walk().forEach { it.setWritable(true) }
        root.deleteRecursively()
    }

    /**
     * Counts every step that touches the disk and dies at the [killAt]-th, just [before] it or
     * just after it.
     */
    protected inner class Ops(
        private val killAt: Int = 0,
        private val before: Boolean = true,
        private val otherDrive: Boolean = true,
    ) : TransferOperations by real {
        var steps = 0
            private set

        private suspend fun <T> step(block: suspend () -> T): T {
            val dies = ++steps == killAt
            if (dies && before) throw Killed()
            // Also when the step itself fails, as with a folder that is not empty.
            val result = runCatching { block() }
            if (dies) throw Killed()
            return result.getOrThrow()
        }

        override fun checkpointAfter(offset: Long) = 4L * 1024 * 1024
        override suspend fun moveDirectly(itemRef: String, itemFolderRef: String, folderRef: String, newName: String) =
            if (otherDrive) null else step { real.moveDirectly(itemRef, itemFolderRef, folderRef, newName) }
        override suspend fun createFolder(folderRef: String, name: String) = step { real.createFolder(folderRef, name) }
        override suspend fun removeEmptyFolder(ref: String, parentRef: String) = step { real.removeEmptyFolder(ref, parentRef) }
        override suspend fun createPart(folderRef: String, name: String) = step { real.createPart(folderRef, name) }
        override suspend fun seal(itemRef: String, partRef: String) = step { real.seal(itemRef, partRef) }
        override suspend fun publish(partRef: String, folderRef: String, newName: String) = step { real.publish(partRef, folderRef, newName) }
        override suspend fun delete(itemRef: String, folderRef: String) = step { real.delete(itemRef, folderRef) }
        override suspend fun openWriter(itemRef: String, partRef: String, offset: Long): PartWriter {
            val writer = real.openWriter(itemRef, partRef, offset)
            return object : PartWriter by writer {
                override suspend fun copy(length: Int) = step { writer.copy(length) }
                override suspend fun commit() = step { writer.commit() }
            }
        }
    }

    protected fun reset() {
        for (folder in listOf(from, to)) {
            folder.walk().forEach { it.setWritable(true) }
            folder.listFiles()!!.forEach { it.deleteRecursively() }
        }
        File(from, "a.txt").writeText("a.txt")
        File(from, "big.bin").writeBytes(big)
        File(from, "empty").createNewFile()
        File(from, "stays.txt").writeText("stays.txt")
        from.listFiles()!!.forEach { it.setLastModified(july) }
        File(to, "mine.txt").writeText("mine.txt")
    }

    protected val renamed = mapOf("a.txt" to "x.txt", "big.bin" to "big.bin", "empty" to "none")

    /** Where the files go, by their old name. The second one is there already, and written differently. */
    protected val sorted = mapOf("a.txt" to "2026/07", "big.bin" to "Old/x", "empty" to "2026")

    protected suspend fun job(copies: Boolean, change: StateChange? = null, folders: Map<String, String> = emptyMap()): TransferJob {
        val items = DesktopFileSystem().scanRoot(from.path, false) {}.filter { it.name in renamed }.map {
            PreviewItem(it, renamed.getValue(it.name), true, emptyList(), emptyList(), emptyList(), change = change, folder = folders[it.name] ?: "")
        }
        return TransferJob.of(items, Destination(to.path, "to"), copies, states, "from", "t1", 1L)
    }

    protected fun runner(job: TransferJob, ops: TransferOperations, log: AppendLog, resumes: Boolean, isPaused: () -> Boolean = { false }) =
        TransferRunner(
            job, ops, TransferJournal(log), states, 2L,
            earlier = if (resumes) TransferJournal.read((log as MemoryLog).lines)!! else null,
            isPaused = isPaused,
        )

    protected suspend fun start(job: TransferJob, ops: TransferOperations, log: MemoryLog, isPaused: () -> Boolean = { false }): TransferRunner {
        TransferJournal(log).begin(job)
        return runner(job, ops, log, resumes = false, isPaused).apply { run() }
    }

    /** Files by their path, and folders with a slash behind it. */
    protected fun tree(folder: File) = folder.walk().filter { it != folder }.map { file ->
        val path = file.relativeTo(folder).invariantSeparatorsPath
        if (file.isDirectory) "$path/" to 0 else path to file.readBytes().contentHashCode()
    }.toMap()

    protected fun content(folder: File) = folder.listFiles()!!.filter { it.isFile }.associate { it.name to it.readBytes().contentHashCode() }
    protected fun hash(text: String) = text.toByteArray().contentHashCode()

    protected val source = mapOf("a.txt" to hash("a.txt"), "big.bin" to big.contentHashCode(), "empty" to hash(""), "stays.txt" to hash("stays.txt"))
    protected val moved = mapOf("x.txt" to hash("a.txt"), "big.bin" to big.contentHashCode(), "none" to hash(""), "mine.txt" to hash("mine.txt"))
    protected val mine = mapOf("mine.txt" to hash("mine.txt"))
    protected val stays = mapOf("stays.txt" to hash("stays.txt"))

    /** At the very moment of an interruption every file must exist in full somewhere. */
    protected fun nothingIsLost(label: String) {
        val all = content(from).values + content(to).values
        for (hash in source.values + mine.values) assertTrue(hash in all, "$label: a file is lost")
        for ((name, hash) in content(to)) if (!name.startsWith("__nc_part_")) assertEquals(moved[name], hash, "$label: $name is damaged")
    }

    /** Runs [check] for a death before and after each step that a whole run takes. */
    protected suspend fun atEveryStep(otherDrive: Boolean, run: suspend (Ops) -> Unit, check: suspend (label: String) -> Unit) {
        val whole = Ops(otherDrive = otherDrive)
        run(whole)
        assertTrue(whole.steps >= 3, "nothing to interrupt")
        for (step in 1..whole.steps) for (before in listOf(true, false)) {
            val label = "step $step of ${whole.steps}, ${if (before) "before" else "after"}"
            try {
                run(Ops(step, before, otherDrive))
                error("$label: did not die")
            } catch (_: Killed) {
            }
            nothingIsLost(label)
            check(label)
        }
    }

    protected fun interruptedEverywhere(copies: Boolean, otherDrive: Boolean) = runBlocking {
        val log = MemoryLog()
        lateinit var job: TransferJob
        atEveryStep(otherDrive, run = { ops ->
            reset()
            log.lines.clear()
            job = job(copies)
            start(job, ops, log)
        }) { label ->
            // The line that was being written when the process died is cut off.
            log.lines += """{"entry":1,"sta"""
            // It may die again while it goes on.
            try {
                runner(job, Ops(2, before = false, otherDrive), log, resumes = true).run()
            } catch (_: Killed) {
            }
            nothingIsLost(label)
            val last = runner(job, Ops(otherDrive = otherDrive), log, resumes = true).apply { run() }
            assertTrue(last.isComplete, label)
            val result = last.result()
            assertEquals(3 to 0, result.succeeded to result.failed, label + result.logs)
            assertEquals(moved, content(to), label)
            assertEquals(if (copies) source else stays, content(from), label)
            assertTrue(to.listFiles()!!.filter { it.name != "mine.txt" }.all { it.lastModified() == july }, "$label: date")
            if (copies) assertNull(result.undoBatch) else assertEquals(3, result.undoBatch!!.mappings.size, label)
        }
    }
}

// One class each, since classes run side by side.
class InterruptedMoveTest : TransferTestBase() {
    @Test fun aMoveToAnotherDriveGoesOnFromEveryStep() = interruptedEverywhere(copies = false, otherDrive = true)
    @Test fun aMoveWithinADriveGoesOnFromEveryStep() = interruptedEverywhere(copies = false, otherDrive = false)
}

class InterruptedCopyTest : TransferTestBase() {
    @Test fun aCopyGoesOnFromEveryStep() = interruptedEverywhere(copies = true, otherDrive = true)
}

class InterruptedUndoTest : TransferTestBase() {
    @Test
    fun anUndoGoesOnFromEveryStep() = runBlocking {
        val log = MemoryLog()
        lateinit var job: TransferJob
        atEveryStep(otherDrive = true, run = { ops ->
            reset()
            log.lines.clear()
            val batch: UndoBatch = start(job(copies = false, StateChange(readOnly = true)), Ops(otherDrive = false), MemoryLog()).result().undoBatch!!
            job = TransferJob.undoing(batch, "u1", 3L)
            start(job, ops, log)
        }) { label ->
            val last = runner(job, Ops(), log, resumes = true).apply { run() }
            assertNull(last.result().undoBatch, label)
            assertEquals(source, content(from), label)
            assertEquals(mine, content(to), label)
            assertTrue(from.listFiles()!!.all { it.canWrite() && it.lastModified() == july }, label)
        }
    }
}

class StoppedMoveTest : TransferTestBase() {
    @Test
    fun stoppingLeavesEveryFileInOnePlace() = runBlocking {
        val log = MemoryLog()
        lateinit var job: TransferJob
        atEveryStep(otherDrive = true, run = { ops ->
            reset()
            log.lines.clear()
            job = job(copies = false)
            start(job, ops, log)
        }) { label ->
            val last = runner(job, Ops(), log, resumes = true).apply { stop() }
            assertTrue(last.isComplete, label)
            val result = last.result()
            assertEquals(source.size + mine.size, content(from).size + content(to).size, "$label: doubled or lost")
            assertTrue(to.list()!!.none { it.startsWith("__nc") }, "$label: part left")
            // What did get there can be undone as usual.
            result.undoBatch?.let { start(TransferJob.undoing(it, "u1", 3L), Ops(), MemoryLog()) }
            assertEquals(source, content(from), label)
            assertEquals(mine, content(to), label)
        }
    }
}

class TransferTest : TransferTestBase() {
    @Test
    fun aPausedCopyContinuesInTheMiddleOfAFile() = runBlocking {
        reset()
        val log = MemoryLog()
        val job = job(copies = true).let { it.copy(entries = it.entries.filter { e -> e.name == "big.bin" }) }
        var copied = 0
        val ops = object : TransferOperations by real {
            override suspend fun openWriter(itemRef: String, partRef: String, offset: Long): PartWriter {
                val writer = real.openWriter(itemRef, partRef, offset)
                return object : PartWriter by writer {
                    override suspend fun copy(length: Int) = writer.copy(length).also { copied += it }
                }
            }
        }
        val first = start(job, ops, log) { copied >= 8 * 1024 * 1024 }
        assertFalse(first.isComplete)
        assertNull(first.interruption)
        assertEquals(8 * 1024 * 1024, copied)
        assertEquals(8L * 1024 * 1024, File(to, job.partName(0)).length())
        copied = 0
        runner(job, ops, log, resumes = true).run()
        assertEquals(big.size - 8 * 1024 * 1024, copied, "the first half was copied again")
        assertEquals(big.contentHashCode(), File(to, "big.bin").readBytes().contentHashCode())
    }

    @Test
    fun anInterruptedComparisonGoesOnToo() = runBlocking {
        reset()
        val log = MemoryLog()
        val job = job(copies = false).let { it.copy(entries = it.entries.filter { e -> e.name == "big.bin" }) }
        var compared = 0
        var isPaused = false
        val ops = object : TransferOperations by real {
            override suspend fun moveDirectly(itemRef: String, itemFolderRef: String, folderRef: String, newName: String): String? = null
            override suspend fun openComparison(firstRef: String, secondRef: String, offset: Long): Comparison {
                val whole = real.openComparison(firstRef, secondRef, offset)
                return object : Comparison by whole {
                    override suspend fun next(length: Int) = whole.next(length).also { compared += it; isPaused = true }
                }
            }
        }
        val first = start(job, ops, log) { isPaused }
        assertFalse(first.isComplete)
        assertEquals(4 * 1024 * 1024, compared)
        runner(job, ops, log, resumes = true).run()
        assertEquals(big.size, compared, "something was compared twice")
        assertEquals(big.contentHashCode(), File(to, "big.bin").readBytes().contentHashCode())

        // What was compared says nothing about a file that has changed since.
        reset()
        log.lines.clear()
        compared = 0
        isPaused = false
        start(job, ops, log) { isPaused }
        val part = File(to, job.partName(0))
        part.writeBytes(part.readBytes().also { it[7] = (it[7] + 1).toByte() })
        part.setLastModified(july + 60_000)
        assertEquals(1, runner(job, ops, log, resumes = true).apply { run() }.result().succeeded)
        assertEquals(big.contentHashCode(), File(to, "big.bin").readBytes().contentHashCode())
    }

    @Test
    fun aDamagedPartIsNotTrusted() = runBlocking {
        reset()
        val log = MemoryLog()
        val job = job(copies = false).let { it.copy(entries = it.entries.filter { e -> e.name == "big.bin" }) }
        try {
            start(job, Ops(4, before = false), log)
        } catch (_: Killed) {
        }
        // What a power cut can leave behind: the right length, but zeros.
        val part = File(to, job.partName(0))
        assertTrue(part.length() > 0)
        part.writeBytes(ByteArray(part.length().toInt()))
        val last = runner(job, Ops(), log, resumes = true).apply { run() }
        assertEquals(1, last.result().succeeded)
        assertEquals(big.contentHashCode(), File(to, "big.bin").readBytes().contentHashCode())
        assertFalse(File(from, "big.bin").exists())
    }

    @Test
    fun aLostDriveOnlyHoldsTheTransferUp() = runBlocking {
        reset()
        val log = MemoryLog()
        val job = job(copies = false)
        var isGone = false
        val ops = object : TransferOperations by real {
            private var parts = 0
            private fun check() { if (isGone) throw IOException("the device is not ready") }
            override suspend fun moveDirectly(itemRef: String, itemFolderRef: String, folderRef: String, newName: String): String? = null
            override suspend fun namesIn(ref: String) = if (isGone && ref == to.path) null else real.namesIn(ref)
            override suspend fun child(folderRef: String, name: String): String? { check(); return real.child(folderRef, name) }
            override suspend fun createPart(folderRef: String, name: String): String {
                if (++parts == 2) isGone = true
                check()
                return real.createPart(folderRef, name)
            }
        }
        val first = start(job, ops, log)
        assertFalse(first.isComplete)
        assertTrue("cannot be reached" in assertNotNull(first.interruption))
        assertEquals(0, first.result().failed)
        nothingIsLost("lost drive")
        // Still away: nothing changes, and nothing counts as failed.
        assertFalse(runner(job, ops, log, resumes = true).apply { run() }.isComplete)
        isGone = false
        val last = runner(job, ops, log, resumes = true).apply { run() }
        assertEquals(3, last.result().succeeded)
        assertEquals(moved, content(to))
        assertEquals(stays, content(from))
    }

    @Test
    fun aFileThatAppearsMeanwhileIsKept() = runBlocking {
        reset()
        val log = MemoryLog()
        val job = job(copies = false)
        File(to, "x.txt").writeText("theirs")
        val result: ExecutionResult = start(job, Ops(), log).result()
        assertEquals(2 to 1, result.succeeded to result.failed)
        assertEquals("theirs", File(to, "x.txt").readText())
        assertEquals("a.txt", File(from, "a.txt").readText())
        assertTrue(to.list()!!.none { it.startsWith("__nc") })
        assertEquals(TransferKind.MOVE, job.kind)
    }

    @Test
    fun aFileThatChangesWhileItIsMovedStays() = runBlocking {
        reset()
        val job = job(copies = false).let { it.copy(entries = it.entries.filter { e -> e.name == "x.txt" }) }
        val ops = object : TransferOperations by real {
            override suspend fun moveDirectly(itemRef: String, itemFolderRef: String, folderRef: String, newName: String): String? = null
            override suspend fun publish(partRef: String, folderRef: String, newName: String): String =
                real.publish(partRef, folderRef, newName).also { File(from, "a.txt").writeText("edited just now") }
        }
        val result = start(job, ops, MemoryLog()).result()
        assertEquals(1, result.failed)
        assertEquals("edited just now", File(from, "a.txt").readText())
        assertEquals(mine, content(to))
    }

    /** Linux keeps `/dev/shm` in memory, which makes it another drive. */
    @Test
    fun aRealMoveBetweenTwoDrives() = runBlocking {
        val memory = File("/dev/shm")
        if (!memory.canWrite() || Files.getFileStore(memory.toPath()) == Files.getFileStore(from.toPath())) return@runBlocking
        val far = Files.createTempDirectory(memory.toPath(), "namecraft-").toFile()
        try {
            reset()
            val job = job(copies = false).let { it.copy(entries = it.entries.map { e -> e.copy(folderRef = far.path) }) }
            val result = start(job, real, MemoryLog()).result()
            assertEquals(3, result.succeeded)
            assertEquals(moved - "mine.txt", content(far))
            assertEquals(stays, content(from))
            assertTrue(far.listFiles()!!.all { it.lastModified() == july })
            start(TransferJob.undoing(result.undoBatch!!, "u1", 3L), real, MemoryLog())
            assertEquals(source, content(from))
            println("Moved between two drives")
        } finally {
            far.deleteRecursively()
        }
    }
}

/** Moves files into folders that have to be made first, and back again. */
class InterruptedFoldersTest : TransferTestBase() {
    private val there = mapOf(
        "mine.txt" to hash("mine.txt"), "old/" to 0, "old/x/" to 0, "old/x/big.bin" to big.contentHashCode(),
        "2026/" to 0, "2026/none" to hash(""), "2026/07/" to 0, "2026/07/x.txt" to hash("a.txt"),
    )
    private val before = mapOf("mine.txt" to hash("mine.txt"), "old/" to 0)

    /** Dies at every step of the way there or back, goes on, and ends as if nothing had happened. */
    private fun everywhere(otherDrive: Boolean) = runBlocking {
        val log = MemoryLog()
        suspend fun setUp() {
            reset()
            File(to, "old").mkdirs()
            log.lines.clear()
        }
        suspend fun there(ops: Ops): TransferRunner {
            setUp()
            return start(job(copies = false, folders = sorted), ops, log)
        }
        suspend fun back(ops: Ops) {
            val batch = there(Ops(otherDrive = false)).result().undoBatch!!
            log.lines.clear()
            start(TransferJob.undoing(batch, "u1", 3L), ops, log)
        }
        for (returns in listOf(false, true)) {
            val whole = Ops(otherDrive = otherDrive)
            if (returns) back(whole) else there(whole)
            assertEquals(if (returns) before else there, tree(to))
            for (step in 1..whole.steps) for (isBefore in listOf(true, false)) {
                val label = "${if (returns) "back" else "there"}, step $step of ${whole.steps}, ${if (isBefore) "before" else "after"}"
                try {
                    Ops(step, isBefore, otherDrive).let { if (returns) back(it) else there(it) }
                    error("$label: did not die")
                } catch (_: Killed) {
                }
                val record = TransferJournal.read(log.lines)!!
                val last = runner(record.job, Ops(otherDrive = otherDrive), log, resumes = true).apply { run() }
                assertTrue(last.isComplete, label)
                assertEquals(3 to 0, last.result().run { succeeded to failed }, label)
                assertEquals(if (returns) before else there, tree(to), label)
                assertEquals(if (returns) source else stays, content(from), label)
                if (returns) continue
                // A folder made in the very last moment is not known, so only that one may stay.
                start(TransferJob.undoing(last.result().undoBatch!!, "u1", 3L), Ops(), MemoryLog())
                assertEquals(source, content(from), label)
                assertEquals(before["mine.txt"], tree(to)["mine.txt"], label)
                assertTrue(tree(to).keys.all { it == "mine.txt" || it.endsWith("/") }, label)
            }
        }
    }

    @Test fun toAnotherDrive() = everywhere(otherDrive = true)
    @Test fun withinADrive() = everywhere(otherDrive = false)

    @Test
    fun aFolderWithSomethingElseInItStays() = runBlocking {
        reset()
        val batch = start(job(copies = false, folders = sorted), Ops(otherDrive = false), MemoryLog()).result().undoBatch!!
        File(to, "2026/new.txt").writeText("new")
        start(TransferJob.undoing(batch, "u1", 3L), Ops(otherDrive = false), MemoryLog())
        assertEquals(mapOf("mine.txt" to hash("mine.txt"), "2026/" to 0, "2026/new.txt" to hash("new")), tree(to))
        assertEquals(source, content(from))
    }

    @Test
    fun aFileInTheWayOfAFolderOnlyStopsWhatGoesThere() = runBlocking {
        reset()
        File(to, "2026").writeText("a file")
        val result = start(job(copies = false, folders = sorted), Ops(), MemoryLog()).result()
        assertEquals(1 to 2, result.succeeded to result.failed)
        assertEquals(setOf("a.txt", "empty", "stays.txt"), content(from).keys)
        assertEquals("a file", File(to, "2026").readText())
    }

    @Test
    fun stoppingTakesEmptyFoldersAway() = runBlocking {
        reset()
        val log = MemoryLog()
        // It dies while the first file is being written to its new folder.
        assertFailsWith<Killed> { start(job(copies = false, folders = sorted), Ops(5), log) }
        assertTrue(File(to, "2026/07").isDirectory)
        val record = TransferJournal.read(log.lines)!!
        runner(record.job, Ops(), log, resumes = true).stop()
        assertEquals(mine, tree(to))
        assertEquals(source, content(from))
    }
}
