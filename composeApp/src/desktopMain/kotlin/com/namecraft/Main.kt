package com.namecraft

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.namecraft.model.ThemeMode
import com.namecraft.platform.DesktopFileSystem
import com.namecraft.platform.DesktopStorage
import com.namecraft.state.NameCraftController
import java.awt.Color
import java.awt.Dimension
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetAdapter
import java.awt.dnd.DropTargetDragEvent
import java.awt.dnd.DropTargetDropEvent
import java.awt.dnd.DropTargetEvent
import java.io.File

fun main() = application {
    val windowState = rememberWindowState(width = 1180.dp, height = 780.dp)
    val scope = rememberCoroutineScope()
    val desktopFs = remember { DesktopFileSystem() }
    val storage = remember { DesktopStorage() }
    val controller = remember {
        NameCraftController(
            scope = scope,
            fileSystem = desktopFs,
            storage = storage,
        )
    }
    val uiState by controller.state.collectAsState()

    var isDropTargetActive by remember { mutableStateOf(false) }

    // Closing ends the process, so let a running batch finish first.
    var closeRequested by remember { mutableStateOf(false) }
    LaunchedEffect(closeRequested, uiState.isExecuting) {
        if (closeRequested && !uiState.isExecuting) exitApplication()
    }

    Window(
        onCloseRequest = { closeRequested = true },
        title = "Name Craft",
        state = windowState,
        onPreviewKeyEvent = { event ->
            val ctrl = event.isCtrlPressed || event.isMetaPressed
            when {
                event.type != KeyEventType.KeyDown || !ctrl -> false
                event.key == Key.O -> {
                    controller.openFolder()
                    true
                }
                event.key == Key.Enter -> {
                    controller.executeRename()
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
        val systemDark = isSystemInDarkTheme()
        val bgColor = when (uiState.themeMode) {
            ThemeMode.DARK -> Color(0x10, 0x12, 0x18)
            ThemeMode.LIGHT -> Color(0xF2, 0xF4, 0xFA)
            ThemeMode.SYSTEM -> if (systemDark) Color(0x10, 0x12, 0x18) else Color(0xF2, 0xF4, 0xFA)
        }

        DisposableEffect(window) {
            window.minimumSize = Dimension(780, 560)
            window.background = bgColor
            window.contentPane?.background = bgColor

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
                window.dropTarget = null
            }
        }

        DisposableEffect(bgColor) {
            window.background = bgColor
            window.contentPane?.background = bgColor
            onDispose {}
        }

        App(controller = controller, isDropTargetActive = isDropTargetActive)
    }
}
