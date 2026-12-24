package com.namecraft

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.namecraft.model.ThemeMode
import com.namecraft.platform.DesktopFileSystem
import com.namecraft.platform.DesktopStorage
import com.namecraft.state.NameCraftController
import kotlinx.coroutines.launch
import java.awt.Color
import java.awt.Dimension
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetAdapter
import java.awt.dnd.DropTargetDropEvent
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

    Window(
        onCloseRequest = ::exitApplication,
        title = "Name Craft",
        state = windowState,
    ) {
        val bgColor = when (uiState.themeMode) {
            ThemeMode.DARK -> Color(0x10, 0x12, 0x18)
            ThemeMode.LIGHT -> Color(0xF2, 0xF4, 0xFA)
            ThemeMode.SYSTEM -> Color(0xF2, 0xF4, 0xFA)
        }

        DisposableEffect(window) {
            window.minimumSize = Dimension(780, 560)
            window.background = bgColor
            window.contentPane?.background = bgColor

            val dropTarget = DropTarget(
                window,
                DnDConstants.ACTION_COPY_OR_MOVE,
                object : DropTargetAdapter() {
                    override fun drop(dtde: DropTargetDropEvent) {
                        try {
                            dtde.acceptDrop(DnDConstants.ACTION_COPY_OR_MOVE)
                            val transferable = dtde.transferable
                            if (transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                                @Suppress("UNCHECKED_CAST")
                                val files = transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<File>
                                if (!files.isNullOrEmpty()) {
                                    scope.launch {
                                        val picked = desktopFs.loadDroppedFiles(
                                            files = files,
                                            includeSubfolders = controller.state.value.includeSubfolders,
                                            onProgress = {},
                                        )
                                        if (picked != null) {
                                            controller.applyLoadedSource(picked.rootRef, picked.label, picked.items)
                                        }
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

        App(controller = controller)
    }
}
