package com.namecraft

import com.namecraft.engine.RenameOperations
import com.namecraft.model.EditorMode
import com.namecraft.model.RenameTarget
import com.namecraft.platform.DesktopFileSystem
import com.namecraft.platform.DesktopStorage
import com.namecraft.platform.PlatformFileSystem
import com.namecraft.state.NameCraftController
import com.namecraft.state.NameCraftUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ControllerTest {
    private val root = Files.createTempDirectory("namecraft-ctl-").toFile()
    private val files = File(root, "files").apply { mkdirs() }
    private val config = File(root, "config")

    /** Single-threaded like the UI dispatcher. */
    private val scope = CoroutineScope(SupervisorJob() as Job + Dispatchers.Default.limitedParallelism(1))

    @AfterTest
    fun cleanUp() {
        scope.cancel()
        root.deleteRecursively()
    }

    private fun create(vararg names: String) = names.forEach { File(files, it).writeText(it) }
    private fun names() = files.list()!!.sorted()

    private fun controller(fs: PlatformFileSystem = DesktopFileSystem(), scope: CoroutineScope = this.scope) =
        NameCraftController(scope, fs, DesktopStorage(config))

    private fun NameCraftController.drop(vararg names: String) = loadSource { sub, progress ->
        DesktopFileSystem().loadDroppedFiles(names.map { File(files, it) }, sub, progress)
    }

    private suspend fun NameCraftController.settled(check: (NameCraftUiState) -> Boolean = { true }) =
        withTimeout(10_000) {
            state.first { !it.isPreviewStale && !it.isScanning && !it.isExecuting && check(it) }
        }

    @Test
    fun droppedFilesStayTheOnlyItemsAfterRenameAndUndo() = runBlocking {
        create("a.txt", "b.txt", "private1.txt", "private2.txt")
        val c = controller()
        c.drop("a.txt", "b.txt")
        c.updateSimpleConfig { it.copy(prefix = "new_") }
        c.settled { it.summary.changedCount == 2 }
        c.executeRename()
        val done = c.settled { it.undoStack.size == 1 }
        assertEquals(listOf("new_a.txt", "new_b.txt"), done.allItems.map { it.name })
        assertEquals(listOf("new_a.txt", "new_b.txt", "private1.txt", "private2.txt"), names())

        c.undoLastBatch()
        val undone = c.settled { it.undoStack.isEmpty() }
        assertEquals(listOf("a.txt", "b.txt"), undone.allItems.map { it.name })
        assertEquals(listOf("a.txt", "b.txt", "private1.txt", "private2.txt"), names())
    }

    @Test
    fun collisionWithAFileThatWasNotDroppedBlocksTheRename() = runBlocking {
        create("a.txt", "x.txt")
        val c = controller()
        c.drop("a.txt")
        c.updateSimpleConfig { it.copy(find = "a", replace = "x") }
        val state = c.settled { it.summary.changedCount == 1 }
        assertEquals(1, state.summary.blockingCount)
        assertFalse(state.canExecute)
    }

    @Test
    fun repeatedClicksRenameOnlyOnce() = runBlocking {
        create("a.txt", "b.txt")
        val c = controller()
        c.loadSource { sub, progress -> DesktopFileSystem().loadDroppedFiles(listOf(files), sub, progress) }
        c.updateSimpleConfig { it.copy(prefix = "p_") }
        c.settled { it.summary.changedCount == 2 }
        repeat(5) { c.executeRename() }
        c.settled { it.undoStack.isNotEmpty() }
        c.executeRename()
        delay(200)
        assertEquals(listOf("p_a.txt", "p_b.txt"), names())

        c.reapplyRules()
        c.settled { it.canExecute }
        c.executeRename()
        c.settled { it.undoStack.size == 2 }
        assertEquals(listOf("p_p_a.txt", "p_p_b.txt"), names())
    }

    @Test
    fun rulesTypedAfterTheVisiblePreviewAreNotExecuted() = runBlocking {
        create("a.txt")
        val c = controller()
        c.drop("a.txt")
        c.updateSimpleConfig { it.copy(prefix = "p") }
        c.settled { it.summary.changedCount == 1 }
        c.updateSimpleConfig { it.copy(prefix = "pq") }
        c.executeRename()
        c.settled()
        assertEquals(listOf("a.txt"), names())
    }

    @Test
    fun closingTheWindowMidBatchFinishesItAndHistorySurvivesRestart() = runBlocking {
        create(*Array(40) { "f$it.txt" })
        val before = names()
        val slow = object : PlatformFileSystem by DesktopFileSystem() {
            private val real = DesktopFileSystem().renameOperations
            override val renameOperations = object : RenameOperations by real {
                override suspend fun rename(itemRef: String, newName: String): Result<String> {
                    delay(5)
                    return real.rename(itemRef, newName)
                }
            }
        }
        val windowScope = CoroutineScope(Job() + Dispatchers.Default.limitedParallelism(1))
        val c = controller(slow, windowScope)
        c.loadSource { sub, progress -> DesktopFileSystem().loadDroppedFiles(listOf(files), sub, progress) }
        c.updateSimpleConfig { it.copy(suffix = "_x") }
        c.settled { it.summary.changedCount == 40 }
        c.executeRename()
        withTimeout(5_000) { c.state.first { it.executionDone > 3 } }
        windowScope.cancel()
        withTimeout(10_000) { c.state.first { !it.isExecuting } }
        assertTrue(names().all { it.endsWith("_x.txt") })

        val restarted = controller()
        assertEquals(1, restarted.state.value.undoStack.size)
        restarted.undoLastBatch()
        restarted.settled { it.undoStack.isEmpty() }
        assertEquals(before, names())
    }

    @Test
    fun killedProcessIsRecoveredOnNextStart() = runBlocking {
        create("a.txt", "b.txt")
        // What a killed swap leaves behind: a.txt is staged, b.txt untouched, journal still there.
        File(files, "a.txt").renameTo(File(files, "__nc_tmp_1_0"))
        val a = File(files, "a.txt").path.replace("\\", "\\\\")
        val b = File(files, "b.txt").path.replace("\\", "\\\\")
        val dir = files.path.replace("\\", "\\\\")
        config.mkdirs()
        File(config, "rename_journal.log").writeText(
            """
            {"id":"undo_1","timestampMillis":1,"rootLabel":"files","mappings":[{"oldRef":"$a","newRef":"$a","oldName":"a.txt","newName":"a.txt","parentRef":"$dir","depth":0,"isDirectory":false},{"oldRef":"$b","newRef":"$b","oldName":"b.txt","newName":"b.txt","parentRef":"$dir","depth":0,"isDirectory":false}]}
            {"entry":0,"state":"try","to":"__nc_tmp_1_0"}
            """.trimIndent() + "\n",
        )
        val c = controller()
        val state = withTimeout(5_000) { c.state.first { it.undoStack.isNotEmpty() } }
        assertTrue(state.bannerOffersUndo)
        c.undoLastBatch()
        withTimeout(5_000) { c.state.first { it.undoStack.isEmpty() && !it.isExecuting } }
        assertEquals(listOf("a.txt", "b.txt"), names())
        assertEquals("a.txt", File(files, "a.txt").readText())
    }

    @Test
    fun unreadablePresetsAreKeptAside() = runBlocking {
        config.mkdirs()
        File(config, "presets.json").writeText("{broken")
        controller().savePreset("New")
        assertEquals("{broken", File(config, "presets_unreadable.json").readText())
    }

    @Test
    fun foldersAreLeftAloneWhereTheyCannotBeRenamed() = runBlocking {
        create("a.txt")
        File(files, "sub").mkdirs()
        val c = controller()
        c.setTarget(RenameTarget.BOTH)
        c.loadSource { sub, progress ->
            DesktopFileSystem().loadDroppedFiles(listOf(files), sub, progress)?.copy(note = "Files only", canRenameFolders = false)
        }
        c.updateSimpleConfig { it.copy(prefix = "p_") }
        val ready = c.settled { it.summary.changedCount > 0 }
        assertEquals(listOf("a.txt"), ready.previewItems.map { it.item.name })
        c.executeRename()
        val done = c.settled { it.undoStack.size == 1 }
        assertEquals(listOf("p_a.txt", "sub"), names())
        // Both belong to the open folder and must survive the rescan and a change of its options.
        assertEquals("Files only" to false, done.sourceNote to done.canRenameFolders)
        c.setIncludeSubfolders(true)
        assertEquals("Files only" to false, c.settled().let { it.sourceNote to it.canRenameFolders })

        c.loadSource { sub, progress -> DesktopFileSystem().loadDroppedFiles(listOf(files), sub, progress) }
        assertEquals(2, c.settled { it.canRenameFolders }.previewItems.size)
    }

    @Test
    fun samplesNeverMixWithRealFiles() = runBlocking {
        create("a.txt")
        val c = controller()
        c.updateSettings { it.copy(reopenLastFolder = true, includeSubfolders = true, undoLimit = 5, allowFileChanges = true) }
        c.setTarget(RenameTarget.BOTH)
        c.updateFileChanges { it.copy(readOnly = true) }
        c.updateSimpleConfig { it.copy(prefix = "p_") }
        c.loadSource { sub, progress -> DesktopFileSystem().loadDroppedFiles(listOf(files), sub, progress) }
        c.settled { it.canExecute }
        c.executeRename()
        c.settled { it.undoStack.size == 1 }

        c.openSamples()
        val opened = c.settled { it.hasSamples && it.canExecute }
        assertEquals(11, opened.allItems.count { !it.isHidden })
        assertTrue(opened.previewItems.none { it.change != null }, "samples have no attributes")
        // More often than the history is long.
        repeat(7) {
            c.executeRename()
            c.settled { it.rulesApplied }
            c.reapplyRules()
            c.settled { it.canExecute }
        }
        val renamed = c.settled { it.undoStack.size == 6 }
        assertTrue("p_".repeat(7) + "Archive/" + "p_".repeat(7) + "scan_001.png" in renamed.allItems.map { it.relativeDisplayPath })
        assertEquals(listOf("p_a.txt"), names())
        assertFalse("sample:" in File(config, "undo_history.json").readText())

        c.undoLastBatch()
        val undone = c.settled { it.undoStack.size == 5 }
        assertTrue("p_".repeat(6) + "Archive/" + "p_".repeat(6) + "scan_001.png" in undone.allItems.map { it.relativeDisplayPath })

        // They start over, and what was done to them goes with them.
        c.openSamples()
        assertEquals(1, c.settled { it.undoStack.size == 1 && it.allItems.any { item -> item.name == "Archive" } }.undoStack.size)
        c.flush()

        // The next start knows the real folder and its history only.
        val next = controller()
        assertEquals(files.name, next.settled { it.rootRef != null }.rootLabel)
        next.undoLastBatch()
        next.settled { it.undoStack.isEmpty() }
        assertEquals(listOf("a.txt"), names())
    }

    /** An older preview that finishes late must not pass for the current one. */
    @Test
    fun aSettledPreviewAlwaysShowsTheCurrentRules() = runBlocking {
        create("a.txt", "b.txt", "c.txt")
        val c = controller()
        c.drop("a.txt", "b.txt", "c.txt")
        c.updateSimpleConfig { it.copy(prefix = "p_") }
        c.settled { it.summary.changedCount == 3 }
        val random = Random(1)
        repeat(20_000) {
            c.setEditorMode(EditorMode.SIMPLE)
            // The next change comes while this one is being computed, at any point of that.
            val next = System.nanoTime() + random.nextLong(200_000)
            while (System.nanoTime() < next) Thread.onSpinWait()
            c.setEditorMode(EditorMode.ADVANCED)
            assertEquals("a.txt", c.settled().previewItems.first().newName)
        }
    }
}
