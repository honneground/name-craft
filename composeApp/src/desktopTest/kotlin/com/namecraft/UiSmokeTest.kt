package com.namecraft

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.namecraft.model.AppSettings
import com.namecraft.model.ChangePalette
import com.namecraft.model.CornerStyle
import com.namecraft.model.DarkStyle
import com.namecraft.model.EditorMode
import com.namecraft.model.FileItem
import com.namecraft.model.SurfaceTint
import com.namecraft.model.ThemeMode
import com.namecraft.model.UiDensity
import com.namecraft.platform.DesktopFileSystem
import com.namecraft.platform.DesktopStorage
import com.namecraft.platform.PickedSource
import com.namecraft.state.NameCraftController
import com.namecraft.state.RuleKind
import com.namecraft.state.SidePanel
import com.namecraft.ui.components.AppearanceTab
import com.namecraft.ui.components.SettingsTab
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jetbrains.skia.EncodedImageFormat

/**
 * Renders every main screen offscreen, so a crash in composition fails the build. The images land
 * in `composeApp/build/ui-snapshots` for a visual check.
 */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalComposeUiApi::class)
class UiSmokeTest {
    private val root = Files.createTempDirectory("namecraft-ui-").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val output = File(System.getProperty("user.dir"), "build/ui-snapshots").apply { mkdirs() }

    @AfterTest
    fun cleanUp() {
        scope.cancel()
        root.deleteRecursively()
    }

    private fun controller(name: String) =
        NameCraftController(scope, DesktopFileSystem(), DesktopStorage(File(root, name)))

    private suspend fun NameCraftController.settle() =
        withTimeout(10_000) { state.first { !it.isPreviewStale && !it.isScanning && !it.isExecuting } }

    private suspend fun render(
        name: String,
        controller: NameCraftController,
        width: Int = 1180,
        height: Int = 780,
        dropping: Boolean = false,
        clicks: List<Offset> = emptyList(),
        appearanceTab: AppearanceTab = AppearanceTab.THEME,
        settingsTab: SettingsTab = SettingsTab.RENAMING,
    ) {
        val density = 1.5f
        val scene = ImageComposeScene((width * density).toInt(), (height * density).toInt(), Density(density)) {
            App(controller, isDropTargetActive = dropping, initialAppearanceTab = appearanceTab, initialSettingsTab = settingsTab)
        }
        try {
            var time = 0L
            suspend fun frames(count: Int) = repeat(count) {
                scene.render(time)
                time += 50_000_000L
                delay(2)
            }
            frames(12)
            for (click in clicks) {
                val at = click * density
                scene.sendPointerEvent(PointerEventType.Press, at)
                scene.sendPointerEvent(PointerEventType.Release, at)
                frames(12)
            }
            val png = scene.render(time).encodeToData(EncodedImageFormat.PNG)!!.bytes
            File(output, "$name.png").writeBytes(png)
            assertTrue(png.size > 5_000, "$name rendered blank")
        } finally {
            scene.close()
        }
    }

    private fun NameCraftController.loadSample() = loadSource { _, _ ->
        val names = listOf("IMG_1.JPG", "IMG_2.JPG", "IMG_10.JPG", "Vacation  Draft (Final).png", "notes.txt", "Report 2026.pdf")
        PickedSource("/w", "Holiday 2026", (names + List(60) { "scan $it.png" }).map { FileItem("/w/$it", it, "/w", sizeBytes = 1_234_567, lastModifiedMillis = 1_783_160_100_000) })
    }

    @Test
    fun everyScreenRenders() = runBlocking {
        for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            val tag = theme.name.lowercase()
            val empty = controller("empty-$tag").apply { setThemeMode(theme) }
            render("wide-$tag-empty", empty)
            render("wide-$tag-drop", empty, dropping = true)

            val c = controller("loaded-$tag").apply { setThemeMode(theme) }
            c.loadSample()
            c.updateSimpleConfig { it.copy(find = "IMG_", replace = "Trip_", numberingEnabled = true) }
            c.settle()
            render("wide-$tag-loaded", c)
            render("wide-$tag-mode", c, clicks = listOf(Offset(290f, 70f)))
            assertTrue(c.state.value.editorMode == EditorMode.ADVANCED, "the mode button does nothing")
            c.setEditorMode(EditorMode.SIMPLE)
            render("narrow-$tag-rules", c, 420, 820)
            render("narrow-$tag-preview", c, 420, 820, clicks = listOf(Offset(315f, 780f)))

            c.updateSimpleConfig { it.copy(find = "IMG_10", replace = "notes", numberingEnabled = false) }
            c.updateSimpleConfig { it.copy(find = "IMG_1", replace = "IMG_2") }
            c.settle()
            c.setIssuesOnly(true)
            render("wide-$tag-issues", c)
            render("narrow-$tag-issues", c, 380, 820, clicks = listOf(Offset(285f, 780f)))

            c.setEditorMode(EditorMode.ADVANCED)
            RuleKind.entries.forEach(c::addRule)
            c.savePreset("Camera cleanup")
            c.settle()
            render("wide-$tag-advanced", c, height = 1500)
        }
    }

    @Test
    fun settingsRenderAndApply() = runBlocking {
        val c = controller("settings")
        c.loadSample()
        c.updateSimpleConfig { it.copy(find = "IMG_", replace = "Trip_") }
        c.settle()
        for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            c.setThemeMode(theme)
            c.openPanel(SidePanel.SETTINGS)
            for (tab in SettingsTab.entries) render("settings-${tab.name.lowercase()}-${theme.name.lowercase()}", c, settingsTab = tab)
            c.openPanel(SidePanel.APPEARANCE)
            for (tab in AppearanceTab.entries) render("appearance-${tab.name.lowercase()}-${theme.name.lowercase()}", c, appearanceTab = tab)
        }
        render("appearance-narrow", c, 400, 860)
        // Opens the fine-tuning options and the custom color, then picks another palette.
        c.setThemeMode(ThemeMode.LIGHT)
        render("appearance-custom", c, height = 1000, clicks = listOf(Offset(962f, 672f), Offset(1097f, 577f)))
        val before = c.state.value.settings.accent
        render("appearance-lagoon", c, clicks = listOf(Offset(962f, 353f)))
        assertTrue(c.state.value.settings.accent != before, "picking a palette does nothing")
        assertTrue(c.state.value.sidePanel == SidePanel.APPEARANCE, "a click inside the sheet closed it")
        // Text that forgets its color turns black, which nobody can read on a dark background.
        val dark = ImageIO.read(File(output, "appearance-theme-dark.png"))
        val title = (1170..1280).flatMap { x -> (44..76).map { y -> dark.getRGB(x, y) and 0xFF } }
        assertTrue(title.max() > 180, "the title of the sheet is not visible in the dark theme")

        c.openPanel(null)
        c.updateSettings {
            it.copy(
                themeMode = ThemeMode.DARK, darkStyle = DarkStyle.BLACK, accent = 0x0F766E, corners = CornerStyle.ROUND,
                density = UiDensity.COMPACT, monospacedNames = true, stripedRows = true, showGridLines = false,
                changePalette = ChangePalette.BLUE_ORANGE, highContrast = true,
            )
        }
        render("custom-black-compact", c)
        c.updateSettings {
            AppSettings(themeMode = ThemeMode.LIGHT, accent = 0xBE185D, surfaceTint = SurfaceTint.STRONG, corners = CornerStyle.SQUARE,
                density = UiDensity.SPACIOUS, zoomPercent = 125, changePalette = ChangePalette.ACCENT, confirmRename = true)
        }
        render("custom-pink-large", c)
        c.updateSettings { AppSettings(themeMode = ThemeMode.LIGHT, confirmRename = true) }
        c.settle()
        c.requestRename()
        render("confirm-rename", c)
    }

    @Test
    fun panelsOpenFromTheTopBarAndCloseBesideThem() = runBlocking {
        val c = controller("panels")
        c.loadSample()
        c.settle()
        val history = Offset(1062f, 26f)
        val palette = Offset(1106f, 26f)
        val gear = Offset(1150f, 26f)
        val besideTheSheet = Offset(300f, 740f)
        render("activity-empty", c, clicks = listOf(history))
        assertTrue(c.state.value.sidePanel == SidePanel.ACTIVITY, "the activity button does nothing")
        render("panel-closed", c, clicks = listOf(besideTheSheet))
        assertTrue(c.state.value.sidePanel == null, "a click beside the sheet does not close it")
        render("panel-appearance", c, clicks = listOf(palette))
        assertTrue(c.state.value.sidePanel == SidePanel.APPEARANCE, "the appearance button does nothing")
        c.openPanel(null)
        render("panel-settings", c, clicks = listOf(gear))
        assertTrue(c.state.value.sidePanel == SidePanel.SETTINGS, "the settings button does nothing")
    }

    @Test
    fun clickingRenameRenamesFilesOnDisk() = runBlocking {
        val files = File(root, "files").apply { mkdirs() }
        listOf("a.txt", "b.txt").forEach { File(files, it).writeText(it) }
        val c = controller("click")
        c.setThemeMode(ThemeMode.LIGHT)
        c.loadSource { sub, progress -> DesktopFileSystem().loadDroppedFiles(listOf(files), sub, progress) }
        c.updateSimpleConfig { it.copy(prefix = "new_") }
        c.settle()
        render("wide-light-clicked", c, clicks = listOf(Offset(1100f, 755f)))
        withTimeout(5_000) { c.state.first { it.undoStack.isNotEmpty() } }
        c.settle()
        assertTrue(File(files, "new_a.txt").exists() && File(files, "new_b.txt").exists())
        render("wide-light-applied", c)
        c.undoLastBatch()
        c.settle()
        c.openPanel(SidePanel.ACTIVITY)
        render("activity-light", c)
        c.setThemeMode(ThemeMode.DARK)
        render("activity-dark", c)
        render("activity-narrow", c, 400, 820)
    }
}
