package com.namecraft

import com.namecraft.model.AppSettings
import com.namecraft.model.CopySuffixStyle
import com.namecraft.model.EditorMode
import com.namecraft.model.SortKey
import com.namecraft.model.TakenNamePolicy
import com.namecraft.model.ThemeMode
import com.namecraft.platform.DesktopFileSystem
import com.namecraft.platform.DesktopStorage
import com.namecraft.state.NameCraftController
import com.namecraft.state.NameCraftUiState
import com.namecraft.state.RuleKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsTest {
    private val root = Files.createTempDirectory("namecraft-settings-").toFile()
    private val files = File(root, "files").apply { mkdirs() }
    private val config = File(root, "config").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))

    @AfterTest
    fun cleanUp() {
        scope.cancel()
        root.deleteRecursively()
    }

    private fun controller() = NameCraftController(scope, DesktopFileSystem(), DesktopStorage(config))
    private fun create(vararg names: String) = names.forEach { File(files, it).writeText(it) }
    private fun names() = files.list()!!.sorted()

    private fun NameCraftController.load(vararg dropped: File = arrayOf(files)) = loadSource { sub, progress ->
        DesktopFileSystem().loadDroppedFiles(dropped.toList(), sub, progress)
    }

    private suspend fun NameCraftController.settled(check: (NameCraftUiState) -> Boolean = { true }) =
        withTimeout(10_000) {
            state.first { !it.isPreviewStale && !it.isScanning && !it.isExecuting && check(it) }
        }

    @Test
    fun theRequestedFolderWinsOverThePreviousOne() = runBlocking {
        create("old.txt")
        val first = controller()
        first.updateSettings { it.copy(reopenLastFolder = true) }
        first.load()
        first.settled { it.allItems.isNotEmpty() }
        first.flush()
        val other = File(root, "New folder").apply { mkdir() }
        File(other, "here.txt").writeText("ok")
        val fs = DesktopFileSystem()
        val next = NameCraftController(scope, fs, DesktopStorage(config), initialSource = { recursive, progress ->
            fs.loadDroppedFiles(listOf(other), recursive, progress)
        })
        val state = next.settled { it.allItems.isNotEmpty() }
        assertEquals("here.txt", state.allItems.single().name)
        assertEquals(other.path, state.rootRef)
    }

    @Test
    fun settingsSurviveRestartAndDamage() {
        controller().updateSettings { it.copy(themeMode = ThemeMode.DARK, accent = 0x123456, zoomPercent = 125) }
        with(controller().state.value.settings) {
            assertEquals(ThemeMode.DARK, themeMode)
            assertEquals(0x123456, accent)
            assertEquals(125, zoomPercent)
        }
        // Written by the previous version, by a newer one, and by hand.
        File(config, "settings.json").writeText("""{"themeMode":"LIGHT","includeHidden":true}""")
        assertEquals(AppSettings(themeMode = ThemeMode.LIGHT, includeHidden = true), controller().state.value.settings)
        File(config, "settings.json").writeText("""{"themeMode":"SEPIA","corners":"ROUND","zoomPercent":9000,"new":1}""")
        with(controller().state.value.settings) {
            assertEquals(ThemeMode.SYSTEM, themeMode)
            assertEquals(150, zoomPercent)
        }
        File(config, "settings.json").writeText("""{"accent":${0x0F766E}}""")
        assertEquals(0x12685C, controller().state.value.settings.accent)
        File(config, "settings.json").writeText("not json")
        assertEquals(AppSettings(), controller().state.value.settings)
    }

    @Test
    fun resetKeepsWindowAndToolbar() {
        val c = controller()
        c.updateSettings { it.copy(accent = 1, windowWidth = 900, includeHidden = true, undoLimit = 5) }
        c.resetSettings()
        assertEquals(AppSettings(accent = 1, windowWidth = 900, includeHidden = true), c.state.value.settings)
        c.updateSettings { it.copy(undoLimit = 5) }
        c.resetAppearance()
        assertEquals(AppSettings(windowWidth = 900, includeHidden = true, undoLimit = 5), c.state.value.settings)
    }

    @Test
    fun takenNamesGetTheNextFreeNumber() = runBlocking {
        create("a.txt", "b.txt", "c.txt", "new.txt", "new_2.txt", "untouched.md")
        val c = controller()
        // Only three files are picked; new.txt and new_2.txt sit next to them unseen.
        c.load(File(files, "a.txt"), File(files, "b.txt"), File(files, "c.txt"))
        c.setEditorMode(EditorMode.ADVANCED)
        c.addRule(RuleKind.REGEX)
        c.updateRule((c.state.value.advancedRules.single() as com.namecraft.model.RegexRule).copy(pattern = "^.*$", replacement = "new", replaceAll = false))
        assertEquals(3, c.settled { it.allItems.size == 3 }.summary.blockingCount)

        c.updateSettings { it.copy(takenNames = TakenNamePolicy.ADD_NUMBER) }
        val ready = c.settled { it.summary.blockingCount == 0 }
        assertEquals(listOf("new_1.txt", "new_3.txt", "new_4.txt"), ready.previewItems.map { it.newName })
        c.requestRename()
        c.settled { it.undoStack.isNotEmpty() }
        assertEquals(listOf("new.txt", "new_1.txt", "new_2.txt", "new_3.txt", "new_4.txt", "untouched.md"), names())
        assertEquals("new.txt", File(files, "new.txt").readText())

        c.updateSettings { it.copy(copySuffix = CopySuffixStyle.PARENTHESES) }
        c.undoLastBatch()
        c.settled { it.undoStack.isEmpty() }
        assertTrue(listOf("a.txt", "b.txt", "c.txt").all { File(files, it).readText() == it })
    }

    @Test
    fun sortingDecidesNumbering() = runBlocking {
        create("IMG_10.jpg", "IMG_2.jpg")
        File(files, "IMG_2.jpg").writeText("larger than the other one")
        val c = controller()
        c.load()
        c.updateSimpleConfig { it.copy(numberingEnabled = true) }
        suspend fun order() = c.settled { it.previewItems.size == 2 }.previewItems.map { it.item.name }
        assertEquals(listOf("IMG_2.jpg", "IMG_10.jpg"), order())
        c.updateSettings { it.copy(naturalSort = false) }
        assertEquals(listOf("IMG_10.jpg", "IMG_2.jpg"), order())
        c.sortBy(SortKey.SIZE)
        assertEquals(listOf("IMG_10.jpg", "IMG_2.jpg"), order())
        c.sortBy(SortKey.SIZE)
        assertEquals("IMG_2_001.jpg", c.settled { it.previewItems.first().item.name == "IMG_2.jpg" }.previewItems.first().newName)
    }

    @Test
    fun numberingContinuesAndConfirmationIsRequired() = runBlocking {
        create("a.txt", "b.txt")
        val c = controller()
        c.updateSettings { it.copy(continueNumbering = true, confirmRename = true, showResultMessage = false) }
        c.load()
        c.updateSimpleConfig { it.copy(numberingEnabled = true) }
        c.settled { it.canExecute }
        c.requestRename()
        assertTrue(c.state.value.isConfirmingRename)
        assertFalse(c.state.value.isExecuting)
        c.dismissRenameConfirmation()
        assertEquals(listOf("a.txt", "b.txt"), names())

        c.requestRename()
        c.executeRename()
        val done = c.settled { it.undoStack.isNotEmpty() }
        assertEquals(listOf("a_001.txt", "b_002.txt"), names())
        assertEquals(3, done.simpleConfig.numberStart)
        assertNull(done.statusBanner)
    }

    @Test
    fun undoLimitApplies() = runBlocking {
        create("a.txt")
        val c = controller()
        c.updateSettings { it.copy(undoLimit = 5) }
        c.load()
        c.updateSimpleConfig { it.copy(prefix = "x") }
        repeat(7) { round ->
            c.settled { it.canExecute }
            c.requestRename()
            c.settled { it.rulesApplied && File(files, "x".repeat(round + 1) + "a.txt").exists() }
            c.reapplyRules()
        }
        assertEquals(5, c.settled().undoStack.size)
    }

    @Test
    fun sessionComesBackOnlyWhenAskedFor() = runBlocking {
        create("a.txt")
        val first = controller()
        first.load()
        first.updateSimpleConfig { it.copy(prefix = "secret_") }
        first.settled { it.allItems.size == 1 }
        first.flush()
        assertNull(DesktopStorage(config).readText("session"))

        first.updateSettings { it.copy(reopenLastFolder = true, restoreRules = true) }
        first.flush()
        val second = controller().settled { it.allItems.size == 1 }
        assertEquals("secret_a.txt", second.previewItems.single().newName)
        assertEquals(files.name, second.rootLabel)

        first.updateSettings { it.copy(reopenLastFolder = false, restoreRules = false) }
        assertFalse("secret_" in DesktopStorage(config).readText("session")!!)

        // Individually picked files must never come back as their whole folder.
        val third = controller()
        third.updateSettings { it.copy(reopenLastFolder = true) }
        third.load(File(files, "a.txt"))
        third.settled { it.allItems.size == 1 }
        third.flush()
        assertFalse("rootRef\": \"" in DesktopStorage(config).readText("session")!!)
    }
}
