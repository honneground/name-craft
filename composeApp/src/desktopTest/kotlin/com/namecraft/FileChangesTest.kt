package com.namecraft

import com.namecraft.engine.TransferJob
import com.namecraft.engine.TransferJournal
import com.namecraft.engine.TransferOperations
import com.namecraft.engine.TransferRun
import com.namecraft.engine.TransferState
import com.namecraft.engine.TransferStep
import com.namecraft.model.Destination
import com.namecraft.model.FileChanges
import com.namecraft.model.FileState
import com.namecraft.model.SortKey
import com.namecraft.model.TimeSource
import com.namecraft.model.TransferMode
import com.namecraft.platform.AppendLog
import com.namecraft.platform.DesktopFileSystem
import com.namecraft.platform.DesktopStorage
import com.namecraft.platform.LogBusyException
import com.namecraft.platform.PlatformFileSystem
import com.namecraft.platform.PlatformStorage
import com.namecraft.state.NameCraftController
import com.namecraft.state.NameCraftUiState
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
        override val transfers = object : TransferOperations by DesktopFileSystem().transfers {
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

    /** Looking for something left behind takes a while, and nobody else gets at the journal meanwhile. */
    private inner class SlowStorage(private val real: DesktopStorage) : PlatformStorage by real {
        private val busy = ConcurrentHashMap.newKeySet<String>()

        override suspend fun readLeftoverLog(key: String): List<String>? {
            if (!busy.add(key)) return null
            delay(150)
            return real.readLeftoverLog(key).also { busy -= key }
        }

        override suspend fun openLog(key: String, keep: Boolean): AppendLog? {
            delay(50)
            if (key in busy) throw LogBusyException()
            return real.openLog(key, keep)
        }
    }

    @Test
    fun aCopyRightAfterTheStartIsNotTurnedAway() = runBlocking {
        create("a.txt", "b.txt")
        val c = NameCraftController(scope, Disk(), SlowStorage(DesktopStorage(File(root, "config"))))
        c.updateSettings { it.copy(allowTransfer = true) }
        c.open()
        c.setTransferMode(TransferMode.COPY)
        c.settled { it.activeTransfer != null && it.summary.changedCount == 2 }
        c.executeRename()
        // As Android does whenever the app comes to the front.
        repeat(5) { scope.launch { c.continueInterrupted() } }
        val done = c.settled { it.statusBanner != null }
        assertEquals("Copied 2 items", done.statusBanner)
        assertEquals(2, out.list()!!.size)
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

    /** As if [out] were on another, slow drive. */
    private inner class SlowDisk : PlatformFileSystem by DesktopFileSystem() {
        override val transfers = object : TransferOperations by DesktopFileSystem().transfers {
            override suspend fun pickDestination() = Destination(out.path, "out", namesIn(out.path)!!)
            override suspend fun moveDirectly(itemRef: String, itemFolderRef: String, folderRef: String, newName: String): String? {
                delay(20)
                if (--stepsToLive == 0) throw Error("process died")
                return null
            }
        }
    }

    /** How many files are left until everything breaks down; never for 0. */
    private var stepsToLive = 0

    private fun slowController() = NameCraftController(scope, SlowDisk(), DesktopStorage(File(root, "config"))).apply {
        updateSettings { it.copy(allowTransfer = true) }
    }

    private suspend fun runningMove(): NameCraftController {
        create(*Array(20) { "f$it.txt" })
        val c = slowController()
        c.open()
        c.updateSimpleConfig { it.copy(prefix = "n_") }
        c.setTransferMode(TransferMode.MOVE)
        c.settled { it.activeTransfer != null && it.summary.changedCount == 20 }
        c.executeRename()
        withTimeout(10_000) { c.state.first { it.executionDone >= 5 } }
        return c
    }

    private suspend fun pausedMove(): NameCraftController {
        val c = runningMove()
        c.pauseTransfer()
        val paused = c.settled { it.unfinished != null }
        assertTrue(paused.unfinished!!.done in 5..19)
        assertFalse(paused.canExecute || paused.rulesApplied)
        assertEquals(20, files.list()!!.size + out.list()!!.count { it.startsWith("n_") })
        return c
    }

    private suspend fun everythingArrives(c: NameCraftController) {
        withTimeout(10_000) { c.state.first { it.undoStack.isNotEmpty() && !it.isExecuting } }
        assertEquals(null, c.state.value.unfinished)
        assertEquals(20, out.list()!!.count { it.startsWith("n_") })
        assertEquals(0, files.list()!!.size)
    }

    @Test
    fun anInterruptedMoveGoesOnByItself() = runBlocking {
        val c = runningMove()
        c.interruptTransfer()
        c.settled { it.unfinished != null }
        assertTrue(c.continueInterrupted())
        assertTrue(c.state.value.isExecuting)
        everythingArrives(c)
    }

    /** The next one to look after it may come before the last one has put everything down. */
    @Test
    fun anInterruptedMoveGoesOnEvenWhenAskedAtOnce() = runBlocking {
        val c = runningMove()
        c.interruptTransfer()
        assertTrue(c.state.value.isExecuting)
        assertTrue(c.continueInterrupted())
        everythingArrives(c)
    }

    @Test
    fun aMovePausedByTheUserStaysPausedWhenAskedAtOnce() = runBlocking {
        val c = runningMove()
        c.pauseTransfer()
        assertFalse(c.continueInterrupted())
        assertFalse(c.state.value.isExecuting)
        assertTrue(c.state.value.unfinished != null)
    }

    @Test
    fun aMoveGoesOnByItselfAfterACrash() = runBlocking {
        stepsToLive = 9
        val dead = runningMove()
        dead.settled { it.unfinished != null }
        assertTrue(files.list()!!.isNotEmpty())
        everythingArrives(slowController())
    }

    @Test
    fun whateverCrashesEveryTimeIsNotRepeatedForever() = runBlocking {
        stepsToLive = 9
        runningMove().settled { it.unfinished != null }
        repeat(3) {
            stepsToLive = 1
            val c = slowController()
            withTimeout(5_000) { c.state.first { it.statusBanner != null && !it.isExecuting } }
        }
        stepsToLive = 0
        val c = slowController()
        val found = withTimeout(5_000) { c.state.first { it.unfinished != null } }
        assertFalse(found.unfinished!!.goesOnByItself)
        assertFalse(c.continueInterrupted())
        c.continueTransfer()
        everythingArrives(c)
    }

    @Test
    fun aStoppedMoveDoesNotGoOnAfterACrash() = runBlocking {
        pausedMove()
        val storage = DesktopStorage(File(root, "config"))
        val log = storage.openWhenFree("transfer_journal", keep = true)
        TransferJournal(log).goOn(TransferRun.USER)
        TransferJournal(log).pause()
        log.close()
        val c = slowController()
        assertFalse(c.continueInterrupted())
        assertFalse(c.state.value.unfinished!!.goesOnByItself)
    }

    @Test
    fun aPausedMoveGoesOnAfterARestart() = runBlocking {
        pausedMove()
        val c = slowController()
        val found = withTimeout(5_000) { c.state.first { it.unfinished != null } }
        assertEquals(20, found.unfinished!!.total)
        // Nothing else may come in between.
        c.undoLastBatch()
        assertFalse(c.state.value.isExecuting)
        c.continueTransfer()
        withTimeout(10_000) { c.state.first { it.undoStack.isNotEmpty() && !it.isExecuting } }
        assertEquals(null, c.state.value.unfinished)
        assertEquals(20, out.list()!!.count { it.startsWith("n_") })
        assertEquals(0, files.list()!!.size)
        assertFalse(File(root, "config/transfer_journal.log").exists())
        c.undoLastBatch()
        withTimeout(10_000) { c.state.first { it.undoStack.isEmpty() && !it.isExecuting } }
        assertEquals(20, files.list()!!.size)
        assertEquals(0, out.list()!!.size)
    }

    @Test
    fun aPausedMoveCanGoOnOrEndHere() = runBlocking {
        val c = pausedMove()
        c.stopTransfer()
        val stopped = c.settled { it.unfinished == null && it.undoStack.size == 1 }
        val done = stopped.undoStack.single().mappings.size
        assertEquals(done to 20 - done, out.list()!!.size to files.list()!!.size)
        c.undoLastBatch()
        c.settled { it.undoStack.isEmpty() }
        assertEquals(20, files.list()!!.size)
    }

    /** A controller that has just started may still be looking into the log. */
    private suspend fun DesktopStorage.openWhenFree(key: String, keep: Boolean = false): AppendLog = withTimeout(5_000) {
        var log: AppendLog? = null
        while (log == null) {
            log = try {
                openLog(key, keep)
            } catch (_: LogBusyException) {
                null
            }
            if (log == null) delay(10)
        }
        log
    }

    @Test
    fun aTransferWhoseHistoryWasNotStoredIsNotOfferedAgain() = runBlocking {
        create("a.txt")
        val c = controller()
        c.open()
        c.setTransferMode(TransferMode.MOVE)
        c.settled { it.summary.changedCount == 1 && it.activeTransfer != null }
        val job = TransferJob.of(c.state.value.previewItems, Destination(out.path, "out"), false, null, "files", "t9", 1L)
        File(files, "a.txt").renameTo(File(out, "a.txt"))
        val storage = DesktopStorage(File(root, "config"))
        val log = storage.openWhenFree("transfer_journal")
        TransferJournal(log).begin(job)
        TransferJournal(log).mark(TransferStep(0, TransferState.DONE, File(out, "a.txt").path))
        log.close()
        val next = controller()
        val state = withTimeout(5_000) { next.state.first { it.undoStack.isNotEmpty() } }
        assertEquals(null, state.unfinished)
        next.undoLastBatch()
        withTimeout(5_000) { next.state.first { it.undoStack.isEmpty() && !it.isExecuting } }
        assertTrue(File(files, "a.txt").exists())
    }

    @Test
    fun nothingIsReplacedInTheOtherFolder() = runBlocking {
        create("a.txt")
        File(out, "a.txt").writeText("mine")
        val ops = DesktopFileSystem().transfers
        val a = File(files, "a.txt").path
        val taken = assertFailsWith<IOException> { ops.moveDirectly(a, files.path, out.path, "a.txt") }
        assertEquals("'a.txt' already exists", taken.message)
        assertFailsWith<IOException> { ops.publish(a, out.path, "a.txt") }
        assertFailsWith<IOException> { ops.moveDirectly(a, files.path, out.path, "../b.txt") }
        assertFailsWith<IOException> { ops.createPart(out.path, "a.txt") }
        assertEquals("mine", File(out, "a.txt").readText())
        assertEquals("a.txt", File(files, "a.txt").readText())
        assertEquals(listOf("a.txt"), out.list()!!.toList())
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
