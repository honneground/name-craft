package com.namecraft

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.namecraft.model.FileItem
import com.namecraft.platform.DesktopFileSystem
import com.namecraft.platform.DesktopStorage
import com.namecraft.platform.HttpReply
import com.namecraft.platform.PickedSource
import com.namecraft.platform.UpdateInstaller
import com.namecraft.state.NameCraftController
import com.namecraft.ui.components.AppearanceTab
import com.namecraft.ui.components.SettingsTab
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.jetbrains.skia.EncodedImageFormat

/** Draws the app offscreen. The images land in `composeApp/build/ui-snapshots` for a visual check. */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalComposeUiApi::class)
abstract class UiRenderTest {
    protected val root = Files.createTempDirectory("namecraft-ui-").toFile()
    protected val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    protected val output = File(System.getProperty("user.dir"), "build/ui-snapshots").apply { mkdirs() }

    @AfterTest
    fun cleanUp() {
        scope.cancel()
        root.deleteRecursively()
    }

    /** Never connects to anything; [reply] is what the check for updates gets to hear. */
    protected fun controller(name: String, reply: HttpReply = HttpReply(404, ""), installer: UpdateInstaller? = null) =
        NameCraftController(scope, DesktopFileSystem(), DesktopStorage(File(root, name)), updateInstaller = installer) { reply }

    protected suspend fun NameCraftController.settle() =
        withTimeout(10_000) { state.first { !it.isPreviewStale && !it.isScanning && !it.isExecuting } }

    protected suspend fun render(
        name: String,
        controller: NameCraftController,
        width: Int = 1180,
        height: Int = 780,
        dropping: Boolean = false,
        clicks: List<Offset> = emptyList(),
        appearanceTab: AppearanceTab = AppearanceTab.THEME,
        settingsTab: SettingsTab = SettingsTab.RENAMING,
        /** Clicks follow each other fast enough to count as a double click. */
        quick: Boolean = false,
        drag: Pair<Offset, Offset>? = null,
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
                frames(if (quick) 1 else 12)
                if (quick) delay(80)
            }
            if (quick) frames(24)
            if (drag != null) {
                val (from, to) = drag
                scene.sendPointerEvent(PointerEventType.Press, from * density)
                for (step in 1..20) {
                    scene.sendPointerEvent(PointerEventType.Move, (from + (to - from) * (step / 20f)) * density)
                    frames(2)
                }
                val png = scene.render(time).encodeToData(EncodedImageFormat.PNG)!!.bytes
                File(output, "$name-during.png").writeBytes(png)
                scene.sendPointerEvent(PointerEventType.Release, to * density)
                frames(12)
            }
            val png = scene.render(time).encodeToData(EncodedImageFormat.PNG)!!.bytes
            File(output, "$name.png").writeBytes(png)
            assertTrue(png.size > 5_000, "$name rendered blank")
        } finally {
            scene.close()
        }
    }

    protected fun NameCraftController.loadSample() = loadSource { _, _ ->
        val names = listOf("IMG_1.JPG", "IMG_2.JPG", "IMG_10.JPG", "Vacation  Draft (Final).png", "notes.txt", "Report 2026.pdf")
        PickedSource("/w", "Holiday 2026", (names + List(60) { "scan $it.png" }).map { FileItem("/w/$it", it, "/w", sizeBytes = 1_234_567, lastModifiedMillis = 1_783_160_100_000) })
    }
}
