package com.namecraft

import androidx.compose.ui.geometry.Offset
import com.namecraft.engine.TransferEntry
import com.namecraft.engine.TransferJob
import com.namecraft.engine.TransferJournal
import com.namecraft.engine.TransferKind
import com.namecraft.engine.TransferState
import com.namecraft.engine.TransferStep
import com.namecraft.engine.UpdateStatus
import com.namecraft.model.EditorMode
import com.namecraft.model.FolderPlan
import com.namecraft.model.InsertRule
import com.namecraft.model.TransferMode
import com.namecraft.model.ScriptRule
import com.namecraft.model.ThemeMode
import com.namecraft.model.TimeSource
import com.namecraft.platform.DesktopFileSystem
import com.namecraft.platform.DesktopStorage
import com.namecraft.platform.HttpReply
import com.namecraft.platform.InstallFailure
import com.namecraft.platform.InstallStep
import com.namecraft.platform.UpdateInstaller
import com.namecraft.state.RuleKind
import com.namecraft.state.SidePanel
import com.namecraft.ui.components.SettingsTab
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The screens of everything beyond plain rules. */
class UiFeaturesTest : UiRenderTest() {
    @Test
    fun rowsCanBeUncheckedEditedAndMoved() = runBlocking {
        val c = controller("rows")
        c.setThemeMode(ThemeMode.LIGHT)
        c.loadSample()
        c.updateSimpleConfig { it.copy(numberingEnabled = true) }
        c.settle()
        // The box of the second row, then the one above all of them.
        render("list-unchecked", c, clicks = listOf(Offset(373f, 189f)))
        assertTrue(c.state.value.excluded == setOf("/w/IMG_2.JPG"), "the check box does nothing: ${c.state.value.excluded}")
        c.setManualName("/w/IMG_10.JPG", "Sunset over the lake.JPG")
        c.setManualOrder(true)
        c.settle()
        render("list-by-hand-light", c)
        render("list-by-hand-narrow", c, 420, 820)
        c.setThemeMode(ThemeMode.DARK)
        render("list-by-hand-dark", c)
        render("list-menu", c, clicks = listOf(Offset(1150f, 70f)))
        c.setThemeMode(ThemeMode.LIGHT)
        c.setManualOrder(false)
        c.settle()
        render("list-edit", c, clicks = listOf(Offset(700f, 148f), Offset(700f, 148f)), quick = true)
        render("list-paste", c, clicks = listOf(Offset(1150f, 70f), Offset(1040f, 105f)))
        render("wide-more-narrow", c, 420, 820, clicks = listOf(Offset(398f, 26f)))
        // From the header: some are checked, so the first click takes all.
        render("list-all", c, clicks = listOf(Offset(373f, 111f)))
        assertTrue(c.state.value.excluded.isEmpty(), "the box above the list does nothing")
    }

    @Test
    fun aClickShowsWhatIsInAFile() = runBlocking {
        val files = File(root, "Trip").apply { mkdirs() }
        for (name in listOf("exif.jpg", "exif.png")) File(files, name).writeBytes(javaClass.getResourceAsStream("/details/$name")!!.readAllBytes())
        File(files, "docs").mkdirs()
        File(files, "photo.png").writeBytes(File("../docs/screenshot.png").readBytes())
        File(files, "notes.txt").writeText("Things to pack\n\n- Tent\n- Lamp\n".repeat(60))
        File(files, "song.mp3").writeText("no song")
        val c = controller("look")
        c.setThemeMode(ThemeMode.LIGHT)
        c.loadSource { sub, progress -> DesktopFileSystem().loadDroppedFiles(listOf(files), sub, progress) }
        c.updateSimpleConfig { it.copy(prefix = "trip_") }
        c.settle()
        fun viewed() = c.state.value.viewedId?.let { File(it).name }

        val fourthRow = Offset(600f, 265f)
        render("look-picture", c, clicks = listOf(fourthRow))
        assertEquals("photo.png", viewed())
        render("look-closed", c, clicks = listOf(fourthRow))
        assertEquals(null, viewed(), "a second click does not close it")

        render("look-text", c, clicks = listOf(Offset(600f, 226f)))
        assertEquals("notes.txt", viewed())
        c.viewNext(-1)
        render("look-exif", c)
        assertEquals("exif.png", viewed())
        repeat(9) { c.viewNext(1) }
        render("look-unknown", c)
        assertEquals("song.mp3", viewed())
        render("look-medium", c, 900, 700)
        render("look-narrow", c, 400, 780)

        // The file keeps being shown under its new name.
        c.viewNext(-1)
        render("look-before-rename", c)
        c.executeRename()
        c.settle()
        assertEquals("trip_photo.png", viewed())
        c.setThemeMode(ThemeMode.DARK)
        render("look-renamed-dark", c)
        c.undoLastBatch()
        c.settle()
        assertEquals("photo.png", viewed())
        render("look-narrow-dark", c, 400, 780)
        c.loadSample()
        c.settle()
        assertEquals(null, viewed(), "another folder still shows the old file")
    }

    @Test
    fun draggingARowMovesIt() = runBlocking {
        val c = controller("drag")
        c.setThemeMode(ThemeMode.LIGHT)
        c.loadSample()
        c.settle()
        c.setManualOrder(true)
        c.settle()
        render("list-dragging", c, drag = Offset(371f, 148f) to Offset(371f, 310f))
        val names = c.state.value.allItems.map { it.name }
        assertTrue(names.indexOf("IMG_1.JPG") in 3..5, "dragging moved the row to ${names.indexOf("IMG_1.JPG")}")
    }

    @Test
    fun theSettingsOpenTheSamples() = runBlocking {
        val c = controller("samples")
        c.setThemeMode(ThemeMode.LIGHT)
        c.updateSettings { it.copy(allowTransfer = true, allowFileChanges = true) }
        c.updateSimpleConfig { it.copy(prefix = "Trip_") }
        c.openPanel(SidePanel.SETTINGS)
        render("samples", c, height = 1300, clicks = listOf(Offset(1107f, 421f)), settingsTab = SettingsTab.ADVANCED)
        assertTrue(c.state.value.hasSamples, "the button does nothing")
        assertTrue(c.state.value.sidePanel == null, "the settings stay in the way")
        render("samples-phone", c, 400, 860)
    }

    @Test
    fun advancedFeaturesAppearBelowTheRules() = runBlocking {
        val c = controller("extra")
        c.setThemeMode(ThemeMode.LIGHT)
        c.updateSettings { it.copy(allowTransfer = true, allowFileChanges = true) }
        c.loadSample()
        c.updateSimpleConfig { it.copy(newName = "Trip {n:001}") }
        c.updateFileChanges { it.copy(time = TimeSource.SHIFT, shiftHours = 2, readOnly = true) }
        c.settle()
        render("extra-simple", c, height = 1300)
        c.updateFileChanges { it.copy(time = TimeSource.FIXED, fixedTime = "2026-") }
        c.setEditorMode(EditorMode.ADVANCED)
        c.addRule(RuleKind.INSERT)
        c.updateRule((c.state.value.advancedRules.single() as InsertRule).copy(text = "{exif_date}_"))
        c.addRule(RuleKind.NUMBERING)
        c.settle()
        render("extra-advanced", c, height = 1300)
        c.setThemeMode(ThemeMode.DARK)
        render("extra-advanced-dark", c, height = 1300)
    }

    @Test
    fun sortingIntoNewFoldersShowsTheDestination() = runBlocking {
        val c = controller("sort")
        val folder = File(root, "Pictures").apply { mkdir() }
        File(folder, "Trip.jpg").writeText("photo")
        c.setThemeMode(ThemeMode.LIGHT)
        c.updateSettings { it.copy(allowTransfer = true) }
        c.setEditorMode(EditorMode.ADVANCED)
        c.loadSource { recursive, progress -> DesktopFileSystem().loadDroppedFiles(listOf(folder), recursive, progress) }
        withTimeout(10_000) { c.state.first { it.rootRef != null && !it.isScanning } }
        c.pickDestination(opened = true)
        withTimeout(10_000) { c.state.first { it.transfer.destination != null } }
        c.setTransferMode(TransferMode.MOVE)
        c.setFolderPlan(FolderPlan.TEMPLATE)
        c.setFolderTemplate("{ext}/{name:1}")
        c.settle()
        render("new-folders", c, height = 1000)
        c.addRule(RuleKind.SCRIPT)
        c.updateRule((c.state.value.advancedRules.single() as ScriptRule).copy(source = """return n + "_" + name.trim()"""))
        c.settle()
        render("script", c, height = 1200)
    }

    @Test
    fun anInterruptedTransferIsOfferedAgain() = runBlocking {
        val storage = DesktopStorage(File(root, "left"))
        val job = TransferJob(
            "1", 1L, TransferKind.MOVE, "Holiday 2026", "Backup 2026",
            List(40) { TransferEntry("/w/$it", "$it", "/w", "/b", "$it") },
        )
        val log = storage.openLog("transfer_journal")!!
        TransferJournal(log).begin(job)
        repeat(12) { TransferJournal(log).mark(TransferStep(it, TransferState.DONE, "/b/$it")) }
        TransferJournal(log).pause()
        log.close()
        val c = controller("left")
        withTimeout(5_000) { c.state.first { it.unfinished != null } }
        c.setThemeMode(ThemeMode.LIGHT)
        c.loadSample()
        c.updateSimpleConfig { it.copy(prefix = "p_") }
        c.settle()
        assertEquals(12, c.state.value.unfinished?.done)
        assertFalse(c.state.value.canExecute)
        render("unfinished", c)
        // The narrow window opens where the card is.
        render("unfinished-narrow", c, width = 400, height = 780)
        c.setThemeMode(ThemeMode.DARK)
        render("unfinished-dark", c)
    }

    @Test
    fun aNewVersionIsShown() = runBlocking {
        val notes = File("../RELEASE_NOTES.md").readText()
        val body = JsonObject(mapOf("tag_name" to JsonPrimitive("v99.0.0"), "published_at" to JsonPrimitive("2026-12-27T08:00:00Z"), "body" to JsonPrimitive(notes))).toString()
        val c = controller("update", HttpReply(200, body))
        c.setThemeMode(ThemeMode.LIGHT)
        c.updateSettings { it.copy(checkForUpdates = true) }
        c.loadSample()
        c.settle()
        // Switched on, so the start alone has to find it.
        render("update-announced", c)
        assertTrue(c.updates.state.value.isAnnounced)
        c.openPanel(SidePanel.SETTINGS)
        render("update-settings", c, height = 1000, settingsTab = SettingsTab.GENERAL)
        c.openPanel(null)
        c.updates.show()
        render("update-dialog", c)
        render("update-dialog-narrow", c, 400, 780)
        c.setThemeMode(ThemeMode.DARK)
        render("update-dialog-dark", c)

        for ((name, step) in listOf(
            "downloading" to InstallStep.Downloading(31_457_280, 78_643_200),
            "permission" to InstallStep.NeedsPermission,
            "by-hand" to InstallStep.ByHand("sudo apt install \"/home/anna/Downloads/NameCraft-99.0.0-linux-x64.deb\""),
            "failed" to InstallStep.Failed(InstallFailure.UNTRUSTED),
        )) {
            val other = controller("update-$name", HttpReply(200, body), Installer(step))
            other.setThemeMode(ThemeMode.LIGHT)
            other.updates.check()
            withTimeout(5_000) { other.updates.state.first { it.status is UpdateStatus.Available } }
            if (name == "downloading") {
                render("update-offer", other)
                render("update-offer-narrow", other, 400, 780)
            }
            other.updates.install()
            withTimeout(5_000) { other.updates.state.first { it.install == step } }
            render("update-$name", other)
            render("update-$name-narrow", other, 400, 780)
        }

        val none = controller("no-update")
        none.setThemeMode(ThemeMode.LIGHT)
        none.openPanel(SidePanel.SETTINGS)
        render("update-not-checked", none, height = 1000, settingsTab = SettingsTab.GENERAL)
        none.updates.check()
        withTimeout(5_000) { none.updates.state.first { it.status == UpdateStatus.NothingPublished } }
        render("update-unpublished", none, 400, 1000, settingsTab = SettingsTab.GENERAL)
    }

    private class Installer(private val step: InstallStep) : UpdateInstaller {
        override val canInstall = true
        override fun hasDownload(version: String) = false
        override fun cleanUp() = Unit
        override suspend fun install(version: String) = step
        override suspend fun download(version: String, onStep: (InstallStep) -> Unit) {
            onStep(step)
            if (step is InstallStep.Downloading) awaitCancellation()
        }
    }
}
