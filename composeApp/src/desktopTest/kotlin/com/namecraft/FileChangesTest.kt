package com.namecraft

import com.namecraft.engine.FileChangeOperations
import com.namecraft.engine.JournalRecovery
import com.namecraft.model.Destination
import com.namecraft.model.FileChanges
import com.namecraft.model.FileState
import com.namecraft.model.SortKey
import com.namecraft.model.TimeSource
import com.namecraft.model.TransferMode
import com.namecraft.platform.DesktopFileSystem
import com.namecraft.platform.DesktopStorage
import com.namecraft.platform.PlatformFileSystem
import com.namecraft.state.NameCraftController
import com.namecraft.state.NameCraftUiState
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** The features that do more than rename, on a real disk. */
@OptIn(ExperimentalCoroutinesApi::class)
class FileChangesTest {
    private val root = Files.createTempDirectory("namecraft-chg-").toFile()
    private val files = File(root, "files").apply { mkdirs() }
    private val out = File(root, "out").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val july = 1_783_160_100_000L

    @AfterTest
    fun cleanUp() {
        scope.cancel()
        root.walk().forEach { it.setWritable(true) }
        root.deleteRecursively()
    }

    private fun create(vararg names: String) = names.forEach { name ->
        File(files, name).apply { parentFile.mkdirs(); writeText(name); setLastModified(july) }
    }

    /** Picks [out] without asking. */
    private inner class Disk : PlatformFileSystem by DesktopFileSystem() {
        override val fileChanges = object : FileChangeOperations by DesktopFileSystem().fileChanges {
            override suspend fun pickDestination() = Destination(out.path, "out", namesIn(out.path)!!)
        }
    }

    private fun controller() = NameCraftController(scope, Disk(), DesktopStorage(File(root, "config"))).apply {
        updateSettings { it.copy(allowTransfer = true, allowFileChanges = true) }
    }

    private fun NameCraftController.open(subfolders: Boolean = false) {
        updateSettings { it.copy(includeSubfolders = subfolders) }
        loadSource { sub, progress -> DesktopFileSystem().loadDroppedFiles(listOf(files), sub, progress) }
    }

    private suspend fun NameCraftController.settled(check: (NameCraftUiState) -> Boolean = { true }) =
        withTimeout(10_000) { state.first { !it.isPreviewStale && !it.isScanning && !it.isExecuting && it.rootRef != null && check(it) } }

    @Test
    fun copiesLeaveTheOriginalsAlone() = runBlocking {
        create("a.txt", "sub/b.txt")
        val c = controller()
        c.open(subfolders = true)
        c.updateSimpleConfig { it.copy(prefix = "new_") }
        c.setTransferMode(TransferMode.COPY)
        c.settled { it.activeTransfer != null && it.summary.changedCount == 2 }
        c.executeRename()
        val done = c.settled { it.rulesApplied }
        assertEquals(listOf("new_a.txt", "new_b.txt"), out.list()!!.sorted())
        assertEquals("a.txt", File(files, "a.txt").readText())
        assertEquals("sub/b.txt", File(out, "new_b.txt").readText())
        assertEquals(july, File(out, "new_a.txt").lastModified())
        assertTrue(done.undoStack.isEmpty())
        // A name typed now is a plain rename, as the preview says, and not another copy.
        c.setManualName(File(files, "a.txt").path, "typed.txt")
        assertEquals(1, c.settled { it.manualNames.isNotEmpty() }.summary.changedCount)
        c.executeRename()
        c.settled { it.undoStack.size == 1 }
        assertTrue(File(files, "typed.txt").exists() && !File(files, "a.txt").exists())
        assertEquals(2, out.list()!!.size)
        c.undoLastBatch()
        c.settled { it.undoStack.isEmpty() }
        // Again: the names are taken now.
        c.reapplyRules()
        assertEquals(2, c.settled { !it.rulesApplied }.summary.blockingCount)
    }

    @Test
    fun movesCanBeUndone() = runBlocking {
        create("a.txt", "sub/b.txt", "sub/keep.txt")
        File(out, "x.txt").writeText("x")
        val c = controller()
        c.open(subfolders = true)
        c.setTransferMode(TransferMode.MOVE)
        c.updateFileChanges { FileChanges(TimeSource.SHIFT, shiftHours = 1) }
        c.settled { it.summary.changedCount == 3 && it.activeTransfer != null }
        c.setIncluded(File(files, "sub/keep.txt").path, false)
        c.settled { it.summary.changedCount == 2 }
        c.executeRename()
        c.settled { it.undoStack.size == 1 }
        assertEquals(listOf("a.txt", "b.txt", "x.txt"), out.list()!!.sorted())
        assertEquals(july + 3_600_000, File(out, "b.txt").lastModified())
        assertEquals(listOf("keep.txt"), File(files, "sub").list()!!.toList())
        c.undoLastBatch()
        c.settled { it.undoStack.isEmpty() }
        assertEquals(listOf("x.txt"), out.list()!!.toList())
        assertEquals("sub/b.txt", File(files, "sub/b.txt").readText())
        assertEquals(july, File(files, "sub/b.txt").lastModified())
    }

    @Test
    fun nothingIsReplacedInTheOtherFolder() = runBlocking {
        create("a.txt")
        File(out, "a.txt").writeText("mine")
        val ops = DesktopFileSystem().fileChanges
        for (result in listOf(ops.copy(File(files, "a.txt").path, out.path, "a.txt"), ops.move(File(files, "a.txt").path, out.path, "a.txt"))) {
            assertEquals("'a.txt' already exists", result.exceptionOrNull()?.message)
        }
        assertTrue(ops.copy(File(files, "a.txt").path, out.path, "../b.txt").isFailure)
        assertEquals("mine", File(out, "a.txt").readText())
        assertEquals("a.txt", File(files, "a.txt").readText())
        assertEquals(listOf("a.txt"), out.list()!!.toList())
    }

    /** Linux keeps `/dev/shm` in memory, which makes it another drive. */
    @Test
    fun movesToAnotherDriveKeepContentsAndDate() = runBlocking {
        val memory = File("/dev/shm")
        if (!memory.canWrite() || Files.getFileStore(memory.toPath()) == Files.getFileStore(files.toPath())) return@runBlocking
        val far = Files.createTempDirectory(memory.toPath(), "namecraft-").toFile()
        try {
            create("a.txt")
            val ops = DesktopFileSystem().fileChanges
            val there = ops.move(File(files, "a.txt").path, far.path, "b.txt").getOrThrow()
            assertEquals("a.txt" to july, File(there).readText() to File(there).lastModified())
            assertFalse(File(files, "a.txt").exists())
            assertEquals(listOf("b.txt"), far.list()!!.toList())
            create("a.txt")
            assertTrue(ops.move(there, files.path, "a.txt").isFailure)
            assertTrue(File(there).exists())
            println("Moved between two drives")
        } finally {
            far.deleteRecursively()
        }
    }

    @Test
    fun datesAndAttributesChangeWithTheNameAndComeBack() = runBlocking {
        create("IMG_20260101_120000.txt", "plain.txt")
        val c = controller()
        c.open()
        c.updateSimpleConfig { it.copy(find = "IMG_", replace = "Trip_") }
        c.updateFileChanges { FileChanges(TimeSource.NAME, readOnly = true) }
        val ready = c.settled { it.summary.changedCount == 2 }
        assertEquals(1, ready.summary.warningCount)
        c.executeRename()
        c.settled { it.undoStack.size == 1 }
        val trip = File(files, "Trip_20260101_120000.txt")
        assertEquals("2026-01-01T12:00", java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(trip.lastModified()), java.time.ZoneId.systemDefault()).toString())
        assertFalse(trip.canWrite() || File(files, "plain.txt").canWrite())
        assertEquals(july, File(files, "plain.txt").lastModified())
        c.undoLastBatch()
        c.settled { it.undoStack.isEmpty() }
        val back = File(files, "IMG_20260101_120000.txt")
        assertEquals(july, back.lastModified())
        assertTrue(back.canWrite() && File(files, "plain.txt").canWrite())
    }

    @Test
    fun switchedOffFeaturesDoNothing() = runBlocking {
        create("a.txt")
        val c = controller()
        c.open()
        c.updateFileChanges { FileChanges(readOnly = true) }
        c.setTransferMode(TransferMode.MOVE)
        c.settled { it.summary.changedCount == 1 && it.activeTransfer != null }
        c.updateSettings { it.copy(allowTransfer = false, allowFileChanges = false) }
        val off = c.settled { it.summary.changedCount == 0 }
        assertFalse(off.canExecute)
        assertEquals(null, off.activeTransfer)
    }

    @Test
    fun aKilledMoveIsFoundInTheOtherFolder() = runBlocking {
        create("a.txt", "b.txt")
        fun mapping(name: String) = """{"oldRef":"${path(files, name)}","newRef":"${path(files, name)}","oldName":"$name","newName":"$name","parentRef":"${path(root, "files")}","depth":0,"isDirectory":false,"movedTo":"${path(root, "out")}"}"""
        File(files, "a.txt").renameTo(File(out, "z.txt"))
        val lines = listOf(
            """{"id":"undo_1","timestampMillis":1,"rootLabel":"files","mappings":[${mapping("a.txt")},${mapping("b.txt")}]}""",
            """{"entry":0,"state":"try","to":"z.txt"}""",
        )
        val batch = JournalRecovery.recover(lines, DesktopFileSystem().renameOperations)!!
        assertEquals(File(out, "z.txt").path, batch.mappings.single().newRef)
    }

    private fun path(folder: File, name: String) = File(folder, name).path.replace("\\", "\\\\")

    @Test
    fun theOrderByHandDecidesTheNumbersAndSurvivesTheRename() = runBlocking {
        create("a.txt", "b.txt", "c.txt")
        val c = controller()
        c.open()
        c.updateSimpleConfig { it.copy(numberingEnabled = true, numberPadding = 1) }
        c.settled { it.summary.changedCount == 3 }
        fun id(name: String) = File(files, name).path
        c.moveItem(id("c.txt"), id("a.txt"))
        c.settled()
        c.setManualName(id("b.txt"), "Lake.txt")
        c.settled { it.manualNames.isNotEmpty() }
        assertEquals(listOf("c_1.txt", "a_2.txt", "Lake.txt"), c.state.value.previewItems.map { it.newName })
        c.executeRename()
        val done = c.settled { it.undoStack.size == 1 }
        assertEquals(listOf("c_1.txt", "a_2.txt", "Lake.txt"), done.allItems.map { it.name })
        assertTrue(done.manualNames.isEmpty() && !done.canExecute)
        // One more name by hand must not run the rules again.
        c.setManualName(id("Lake.txt"), "Sea.txt")
        assertEquals(1, c.settled { it.manualNames.isNotEmpty() }.summary.changedCount)
        c.setManualName(id("Lake.txt"), null)
        c.settled { it.manualNames.isEmpty() }
        c.undoLastBatch()
        assertEquals(listOf("c.txt", "a.txt", "b.txt"), c.settled { it.undoStack.isEmpty() }.allItems.map { it.name })
        c.sortBy(SortKey.NAME)
        assertEquals(listOf("a.txt", "b.txt", "c.txt"), c.settled { it.manualOrder == null }.allItems.map { it.name })
    }

    @Test
    fun photoDatesAreReadWhenARuleNeedsThem() = runBlocking {
        create("b.txt")
        File(files, "a.jpg").writeBytes(javaClass.getResourceAsStream("/details/exif.jpg")!!.readAllBytes())
        val c = controller()
        c.open()
        assertEquals(null, c.settled().allItems.first { it.name == "a.jpg" }.exifDate)
        c.updateSimpleConfig { it.copy(newName = "{exif_date:yyyyMMdd_HHmmss} {width}") }
        val ready = c.settled { it.summary.changedCount == 2 }
        assertEquals("20260704_101530 640.jpg", ready.previewItems.first { it.item.name == "a.jpg" }.newName)
        assertEquals(0, ready.detailsTotal)
        c.clearCurrentRules()
        c.updateSettings { it.copy(sortKey = SortKey.TAKEN) }
        File(files, "b.txt").setLastModified(1_000_000_000_000)
        c.open()
        assertEquals(listOf("b.txt", "a.jpg"), c.settled { it.allItems.any { i -> i.hasDetails } }.allItems.map { it.name })
    }

    @Test
    fun windowsAttributesAndTheCreatedDateRoundTrip() = runBlocking {
        create("a.txt")
        val ops = DesktopFileSystem().fileChanges
        val path = File(files, "a.txt").path
        val before = ops.read(path)!!
        val wanted = FileState(1_000_000_000_000, if (ops.canChangeWindowsAttributes) 900_000_000_000 else before.createdMillis, readOnly = true, hidden = ops.canChangeWindowsAttributes)
        ops.write(path, wanted).getOrThrow()
        assertEquals(wanted.copy(createdMillis = 0), ops.read(path)!!.copy(createdMillis = 0))
        if (ops.canChangeWindowsAttributes) assertEquals(wanted.createdMillis, ops.read(path)!!.createdMillis)
        ops.write(path, before).getOrThrow()
        assertEquals(before.copy(createdMillis = 0), ops.read(path)!!.copy(createdMillis = 0))
        assertTrue(ops.write(File(files, "gone.txt").path, before).isFailure)
    }
}
