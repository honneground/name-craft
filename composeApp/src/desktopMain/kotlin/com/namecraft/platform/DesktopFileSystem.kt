package com.namecraft.platform

import com.namecraft.engine.RenameOperations
import com.namecraft.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.UIManager
import kotlin.coroutines.coroutineContext

class DesktopRenameOperations : RenameOperations {
    override suspend fun rename(itemRef: String, newName: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val source = Paths.get(itemRef).normalize()
                val parent = source.parent ?: error("Item has no parent directory: $itemRef")
                val target = parent.resolve(newName).normalize()
                try {
                    Files.move(source, target, StandardCopyOption.ATOMIC_MOVE)
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(source, target)
                }
                target.toString()
            }
        }

    override suspend fun exists(itemRef: String): Boolean = withContext(Dispatchers.IO) {
        Files.exists(Paths.get(itemRef).normalize(), LinkOption.NOFOLLOW_LINKS)
    }

    override suspend fun resolveChildRef(parentRef: String, name: String): String? =
        withContext(Dispatchers.IO) {
            Paths.get(parentRef).resolve(name).normalize().toString()
        }

    override suspend fun parentRefOf(itemRef: String): String? = withContext(Dispatchers.IO) {
        Paths.get(itemRef).normalize().parent?.toString()
    }
}

class DesktopFileSystem : PlatformFileSystem {
    override val info = PlatformInfo(
        kind = PlatformKind.DESKTOP,
        name = "Desktop (${System.getProperty("os.name") ?: "JVM"})",
        supportsDragAndDrop = true,
        supportsFilePicking = true,
    )

    override val renameOperations: RenameOperations = DesktopRenameOperations()

    override suspend fun pickDirectory(
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): PickedSource? {
        val selected = chooseOnEdt(
            directoriesOnly = true,
            multiSelection = false,
            title = "Select Folder",
        ).firstOrNull() ?: return null
        val rootPath = selected.toPath().toAbsolutePath().normalize()
        val items = scanPath(rootPath, includeSubfolders, onProgress)
        return PickedSource(
            rootRef = rootPath.toString(),
            label = rootPath.fileName?.toString() ?: rootPath.toString(),
            items = items,
        )
    }

    override suspend fun pickFiles(
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): PickedSource? {
        val selected = chooseOnEdt(
            directoriesOnly = false,
            multiSelection = true,
            title = "Select Files or Folders",
        )
        if (selected.isEmpty()) return null
        return loadDroppedFiles(selected, includeSubfolders, onProgress)
    }

    override suspend fun scanRoot(
        rootRef: String,
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): List<FileItem> {
        val path = Paths.get(rootRef).toAbsolutePath().normalize()
        if (!Files.exists(path)) return emptyList()
        return if (Files.isDirectory(path)) {
            scanPath(path, includeSubfolders, onProgress)
        } else {
            listOfNotNull(readItem(path, path.parent ?: path, 0))
        }
    }

    suspend fun loadDroppedFiles(
        files: List<File>,
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): PickedSource? {
        if (files.isEmpty()) return null
        if (files.size == 1 && files[0].isDirectory) {
            val rootPath = files[0].toPath().toAbsolutePath().normalize()
            val items = scanPath(rootPath, includeSubfolders, onProgress)
            return PickedSource(
                rootRef = rootPath.toString(),
                label = rootPath.fileName?.toString() ?: rootPath.toString(),
                items = items,
            )
        }
        val items = withContext(Dispatchers.IO) {
            val out = mutableListOf<FileItem>()
            var count = 0
            for (file in files) {
                coroutineContext.ensureActive()
                val p = file.toPath().toAbsolutePath().normalize()
                if (!Files.exists(p)) continue
                if (Files.isDirectory(p)) {
                    val parent = p.parent ?: p
                    readItem(p, parent, 0)?.let {
                        out += it
                        count++
                    }
                    if (includeSubfolders) {
                        out += scanDirectoryRecursive(
                            dir = p,
                            rootPath = parent,
                            depth = 1,
                            onProgress = { n -> onProgress(count + n) },
                            includeSubfolders = true,
                        )
                        count = out.size
                    }
                } else {
                    val parent = p.parent ?: p
                    readItem(p, parent, 0)?.let {
                        out += it
                        count++
                        if (count % 100 == 0) onProgress(count)
                    }
                }
            }
            onProgress(out.size)
            out.sortedBy { it.relativeDisplayPath.lowercase() }
        }
        val firstParent = files.first().toPath().toAbsolutePath().normalize().parent?.toString()
            ?: files.first().absolutePath
        return PickedSource(
            rootRef = firstParent,
            label = if (files.size == 1) files[0].name else "${files.size} selected items",
            items = items,
        )
    }

    private suspend fun scanPath(
        rootPath: Path,
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val result = scanDirectoryRecursive(rootPath, rootPath, 0, onProgress, includeSubfolders)
        result.sortedWith(compareBy({ !it.isDirectory }, { it.relativeDisplayPath.lowercase() }))
    }

    private suspend fun scanDirectoryRecursive(
        dir: Path,
        rootPath: Path,
        depth: Int,
        onProgress: (scannedCount: Int) -> Unit,
        includeSubfolders: Boolean = true,
    ): List<FileItem> {
        val collected = mutableListOf<FileItem>()
        val stack = ArrayDeque<Pair<Path, Int>>()
        stack.add(dir to depth)
        var scanned = 0

        while (stack.isNotEmpty()) {
            coroutineContext.ensureActive()
            val (currentDir, currentDepth) = stack.removeFirst()
            val children = try {
                Files.list(currentDir).use { stream -> stream.toList() }
            } catch (_: Throwable) {
                continue
            }

            for (child in children) {
                coroutineContext.ensureActive()
                val item = readItem(child, rootPath, currentDepth) ?: continue
                collected += item
                scanned++
                if (scanned % 100 == 0) {
                    onProgress(scanned)
                }
                if (item.isDirectory && includeSubfolders) {
                    stack.add(child to (currentDepth + 1))
                }
            }
        }
        onProgress(scanned)
        return collected
    }

    private fun readItem(path: Path, rootPath: Path, depth: Int): FileItem? {
        return try {
            val attrs = Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            val name = path.fileName?.toString() ?: return null
            val parent = path.parent?.normalize() ?: rootPath
            val relParent = try {
                if (parent == rootPath) ""
                else rootPath.relativize(parent).toString().replace('\\', '/')
            } catch (_: IllegalArgumentException) {
                ""
            }
            val isHidden = name.startsWith('.') || try {
                Files.isHidden(path)
            } catch (_: Throwable) {
                false
            }
            val meta = if (!attrs.isDirectory) DesktopMetadataExtractor.extract(path) else null
            val normalized = path.toAbsolutePath().normalize().toString()
            FileItem(
                id = normalized,
                name = name,
                parentRef = parent.toString(),
                relativeParentPath = relParent,
                isDirectory = attrs.isDirectory,
                isHidden = isHidden,
                sizeBytes = attrs.size(),
                lastModifiedMillis = attrs.lastModifiedTime().toMillis(),
                createdMillis = attrs.creationTime().toMillis(),
                exifDate = meta?.exifDate,
                imageWidth = meta?.width,
                imageHeight = meta?.height,
                platformRef = normalized,
                depth = depth,
            )
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun chooseOnEdt(
        directoriesOnly: Boolean,
        multiSelection: Boolean,
        title: String,
    ): List<File> = withContext(Dispatchers.Swing) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
        } catch (_: Throwable) {
            // Keep default Swing Look & Feel if native LAF cannot load.
        }
        val chooser = JFileChooser().apply {
            dialogTitle = title
            fileSelectionMode = if (directoriesOnly) {
                JFileChooser.DIRECTORIES_ONLY
            } else {
                JFileChooser.FILES_AND_DIRECTORIES
            }
            isMultiSelectionEnabled = multiSelection
            isAcceptAllFileFilterUsed = true
        }
        val result = chooser.showOpenDialog(null)
        if (result == JFileChooser.APPROVE_OPTION) {
            if (multiSelection) chooser.selectedFiles.toList()
            else listOfNotNull(chooser.selectedFile)
        } else {
            emptyList()
        }
    }
}
