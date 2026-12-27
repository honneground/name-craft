package com.namecraft

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import com.namecraft.engine.UpdateSource
import com.namecraft.platform.DesktopFileSystem
import com.namecraft.platform.DesktopStorage
import com.namecraft.platform.DesktopUpdateInstaller
import com.namecraft.platform.InstallStep
import com.namecraft.platform.UpdateDownload
import com.namecraft.platform.WindowsTitleBar
import com.namecraft.platform.startArguments
import com.namecraft.state.NameCraftController
import com.namecraft.state.SidePanel
import com.namecraft.ui.theme.colorSchemeFor
import com.namecraft.ui.theme.isDarkTheme
import java.awt.Color
import java.awt.Desktop
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetAdapter
import java.awt.dnd.DropTargetDragEvent
import java.awt.dnd.DropTargetDropEvent
import java.awt.dnd.DropTargetEvent
import java.io.File

fun main(args: Array<String>) = application {
    val scope = rememberCoroutineScope()
    val requested = remember { startArguments(args) }
    val desktopFs = remember { DesktopFileSystem() }
    val storage = remember { DesktopStorage() }
    val controller = remember {
        // A test of the packaged program brings its own releases.
        val source = System.getProperty("namecraft.updateSource")?.let { UpdateSource.read(File(it).readText()) } ?: UpdateSource()
        val directory = File(storage.directory, "updates")
        NameCraftController(
            scope = scope,
            fileSystem = desktopFs,
            storage = storage,
            updateSource = source,
            initialSource = if (requested.isEmpty()) null else { recursive, progress ->
                desktopFs.loadDroppedFiles(requested.map(::File), recursive, progress)
            },
            updateInstaller = DesktopUpdateInstaller(directory, UpdateDownload(directory, source)),
        )
    }
    val uiState by controller.state.collectAsState()
    val updates by controller.updates.state.collectAsState()
    val windowState = remember {
        val saved = controller.state.value.settings
        val size = if (saved.rememberWindow) DpSize(saved.windowWidth.dp, saved.windowHeight.dp) else DpSize(1180.dp, 780.dp)
        // A smaller screen than last time must not push the window's buttons out of reach.
        val screen = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        val fits = size.width < screen.width.dp && size.height < screen.height.dp
        WindowState(
            placement = if (saved.rememberWindow && saved.windowMaximized) WindowPlacement.Maximized else WindowPlacement.Floating,
            // The system places new windows a bit lower and further right, which only works with room to spare.
            position = if (fits) WindowPosition.PlatformDefault else WindowPosition(Alignment.Center),
            size = DpSize(size.width.coerceAtMost(screen.width.dp), size.height.coerceAtMost(screen.height.dp)),
        )
    }
    val icon = remember {
        object {}.javaClass.getResourceAsStream("/icon.png")!!.use { BitmapPainter(it.readAllBytes().decodeToImageBitmap()) }
    }

    fun saveWindow() = controller.updateSettings {
        val maximized = windowState.placement == WindowPlacement.Maximized
        if (!it.rememberWindow || windowState.isMinimized) it
        else if (maximized) it.copy(windowMaximized = true)
        else it.copy(
            windowMaximized = false,
            windowWidth = windowState.size.width.value.toInt(),
            windowHeight = windowState.size.height.value.toInt(),
        )
    }

    var isDropTargetActive by remember { mutableStateOf(false) }

    // Closing ends the process, so let a running batch finish first. A transfer can take hours; it
    // is interrupted and goes on at the next start.
    var closeRequested by remember { mutableStateOf(false) }
    // The new version waits for this one to close.
    LaunchedEffect(updates.install) { if (updates.install == InstallStep.Restarting) closeRequested = true }
    LaunchedEffect(closeRequested, uiState.isExecuting) {
        if (closeRequested) controller.interruptTransfer()
        if (closeRequested && !uiState.isExecuting) {
            saveWindow()
            controller.flush()
            exitApplication()
        }
    }

    Window(
        onCloseRequest = { closeRequested = true },
        title = "Name Craft",
        state = windowState,
        icon = icon,
        alwaysOnTop = uiState.settings.alwaysOnTop,
        // Comes after dialogs, menus and fields, which have their own use for Escape.
        onKeyEvent = { event ->
            val closes = event.type == KeyEventType.KeyDown && event.key == Key.Escape &&
                (uiState.viewedId != null || uiState.sidePanel != null)
            if (closes) controller.closeSide()
            closes
        },
        onPreviewKeyEvent = { event ->
            val ctrl = event.isCtrlPressed || event.isMetaPressed
            when {
                event.type != KeyEventType.KeyDown -> false
                !ctrl -> false
                event.key == Key.Equals || event.key == Key.NumPadAdd -> {
                    controller.zoom(1)
                    true
                }
                event.key == Key.Minus || event.key == Key.NumPadSubtract -> {
                    controller.zoom(-1)
                    true
                }
                event.key == Key.Zero || event.key == Key.NumPad0 -> {
                    controller.zoom(0)
                    true
                }
                // The rest acts on the files behind an open dialog.
                uiState.isConfirmingRename -> false
                event.key == Key.Comma -> {
                    controller.togglePanel(SidePanel.SETTINGS)
                    true
                }
                event.key == Key.O -> {
                    controller.openFolder()
                    true
                }
                event.key == Key.Enter -> {
                    controller.requestRename()
                    true
                }
                // Plain Ctrl+Z stays with the text fields.
                event.key == Key.Z && event.isShiftPressed -> {
                    controller.undoLastBatch()
                    true
                }
                else -> false
            }
        },
    ) {
        val dark = isDarkTheme(uiState.settings)
        val (background, text) = remember(uiState.settings, dark) {
            colorSchemeFor(uiState.settings, dark).run { Color(surfaceContainer.toArgb()) to Color(onSurface.toArgb()) }
        }

        DisposableEffect(window) {
            val finder = if (System.getProperty("os.name").startsWith("Mac") && Desktop.isDesktopSupported()) {
                Desktop.getDesktop().takeIf { it.isSupported(Desktop.Action.APP_OPEN_FILE) }
            } else null
            finder?.setOpenFileHandler { event ->
                controller.loadSource { recursive, progress ->
                    desktopFs.loadDroppedFiles(event.files, recursive, progress)
                }
                window.toFront()
            }
            window.minimumSize = Dimension(480, 420)

            val dropTarget = DropTarget(
                window,
                DnDConstants.ACTION_COPY_OR_MOVE,
                object : DropTargetAdapter() {
                    override fun dragEnter(dtde: DropTargetDragEvent) {
                        isDropTargetActive = dtde.isDataFlavorSupported(DataFlavor.javaFileListFlavor)
                    }

                    override fun dragExit(dte: DropTargetEvent) {
                        isDropTargetActive = false
                    }

                    override fun drop(dtde: DropTargetDropEvent) {
                        isDropTargetActive = false
                        try {
                            dtde.acceptDrop(DnDConstants.ACTION_COPY_OR_MOVE)
                            val transferable = dtde.transferable
                            if (transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                                @Suppress("UNCHECKED_CAST")
                                val files = transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<File>
                                if (!files.isNullOrEmpty()) {
                                    controller.loadSource { includeSubfolders, onProgress ->
                                        desktopFs.loadDroppedFiles(files, includeSubfolders, onProgress)
                                    }
                                }
                                dtde.dropComplete(true)
                            } else {
                                dtde.dropComplete(false)
                            }
                        } catch (_: Throwable) {
                            dtde.dropComplete(false)
                        }
                    }
                },
                true,
            )
            window.dropTarget = dropTarget
            onDispose {
                finder?.setOpenFileHandler(null)
                window.dropTarget = null
            }
        }

        DisposableEffect(background, text, dark) {
            // Shows while the window is being resized and before the first frame.
            window.background = background
            window.contentPane?.background = background
            WindowsTitleBar.setColors(window.windowHandle, dark, background, text)
            onDispose {}
        }

        App(controller = controller, isDropTargetActive = isDropTargetActive)
    }
}
