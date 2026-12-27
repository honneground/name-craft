package com.namecraft.platform

import com.namecraft.engine.DetailsReader
import com.namecraft.engine.FileChangeOperations
import com.namecraft.engine.NaturalOrder
import com.namecraft.engine.RenameOperations
import com.namecraft.engine.TransferOperations
import com.namecraft.model.FileDetails
import com.namecraft.model.FileItem
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.AccessDeniedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import javax.swing.JFileChooser
import javax.swing.UIManager
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext

/**
 * Never uses ATOMIC_MOVE on a different entry: it silently replaces an existing target on
 * every platform, which would destroy the user's file.
 */
internal fun moveWithoutReplacing(source: Path, target: Path) {
    val sourceName = source.fileName.toString()
    val targetName = target.fileName.toString()
    val isCaseOnly = sourceName != targetName && sourceName.equals(targetName, ignoreCase = true)
    if (isCaseOnly && Files.exists(target, LinkOption.NOFOLLOW_LINKS) && Files.isSameFile(source, target)) {
        // Files.move treats this as "nothing to do" on case-insensitive filesystems.
        Files.move(source, target, StandardCopyOption.ATOMIC_MOVE)
        return
    }
    if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) throw FileAlreadyExistsException(target.toString())
    Files.move(source, target)
}

internal fun describeFileError(error: Throwable, newName: String): String = when (error) {
    is FileAlreadyExistsException -> "'$newName' already exists"
    is NoSuchFileException -> "the item no longer exists"
    is AccessDeniedException -> "access denied, or the item is open in another program"
    is FileSystemException -> error.reason?.trim() ?: "the system refused the rename"
    else -> error.message ?: error::class.simpleName ?: "unknown error"
}

/** The entry [name] in [folder]; refuses anything that would lead elsewhere. */
internal fun plainChild(folder: Path, name: String): Path {
    val target = folder.resolve(name)
    require(target.fileName?.toString() == name && target.normalize() == target) { "'$name' is not a plain file name" }
    return target
}

class DesktopRenameOperations : RenameOperations {
    override suspend fun rename(itemRef: String, newName: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val source = Paths.get(itemRef).normalize()
                val parent = source.parent ?: error("Item has no parent directory: $itemRef")
                val target = plainChild(parent, newName)
                moveWithoutReplacing(source, target)
                target.toString()
            }.recoverCatching { throw IOException(describeFileError(it, newName), it) }
        }

    // Stored refs may be invalid paths by now (edited history, removed drive): treat as missing.
    override suspend fun exists(itemRef: String): Boolean = withContext(Dispatchers.IO) {
        runCatching { Files.exists(Paths.get(itemRef).normalize(), LinkOption.NOFOLLOW_LINKS) }.getOrDefault(false)
    }

    override suspend fun resolveChildRef(parentRef: String, name: String): String? =
        withContext(Dispatchers.IO) {
            runCatching { Paths.get(parentRef).resolve(name).normalize().toString() }.getOrNull()
        }

    override suspend fun parentRefOf(itemRef: String): String? = withContext(Dispatchers.IO) {
        runCatching { Paths.get(itemRef).normalize().parent?.toString() }.getOrNull()
    }
}

class DesktopFileSystem : PlatformFileSystem {
    override val info = PlatformInfo(
        kind = PlatformKind.DESKTOP,
        name = "Desktop (${System.getProperty("os.name") ?: "JVM"})",
        supportsDragAndDrop = true,
        supportsFilePicking = true,
        canChangeFiles = true,
        canTransfer = true,
        canChangeWindowsAttributes = isWindows,
        folderMenu = desktopFolderMenu(),
    )

    override val renameOperations: RenameOperations = DesktopRenameOperations()

    override val fileChanges: FileChangeOperations = DesktopFileChanges()

    override val transfers: TransferOperations = DesktopTransfers {
        chooseOnEdt(directoriesOnly = true, multiSelection = false, title = "Select the folder to put them in").firstOrNull()?.toPath()
    }

    override suspend fun readDetails(item: FileItem): FileDetails? = withContext(Dispatchers.IO) {
        RandomAccessFile(item.platformRef, "r").use { DetailsReader.read(PathByteSource(it), ::utcOffsetMillis) }
    }

    override suspend fun readStart(item: FileItem, limit: Int): ByteArray? = withContext(Dispatchers.IO) {
        val path = Paths.get(item.platformRef)
        // Reading from a pipe or a device could wait forever.
        if (!Files.isRegularFile(path)) return@withContext null
        // Unlike a RandomAccessFile, this lets Windows rename the file while it is being read.
        Files.newInputStream(path).use { it.readNBytes(limit) }
    }

    override suspend fun readAll(item: FileItem, onPart: suspend (bytes: ByteArray, length: Int) -> Unit): Boolean = withContext(Dispatchers.IO) {
        val path = Paths.get(item.platformRef)
        if (!Files.isRegularFile(path)) return@withContext false
        Files.newInputStream(path).use { it.readParts(onPart) }
        true
    }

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
        return readSelection(files.map { it.toPath().toAbsolutePath().normalize() }, includeSubfolders, onProgress)
    }

    override suspend fun scanSelection(
        refs: List<String>,
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): PickedSource? = readSelection(refs.map { Paths.get(it) }, includeSubfolders, onProgress)

    private suspend fun readSelection(
        paths: List<Path>,
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): PickedSource? = withContext(Dispatchers.IO) {
        // Explorer search results can contain a folder and something inside it: keep each item once.
        val found = LinkedHashMap<String, FileItem>()
        val picked = paths.distinct().filter { Files.exists(it, LinkOption.NOFOLLOW_LINKS) }
        if (picked.isEmpty()) return@withContext null
        val baseDepth = picked.minOf { it.nameCount }

        for (path in picked) {
            coroutineContext.ensureActive()
            val parent = path.parent ?: continue
            // Real nesting depth, because folders must be renamed after whatever is inside them.
            val depth = path.nameCount - baseDepth
            val item = readItem(path, parent, depth) ?: continue
            found[item.id] = item
            if (item.isDirectory && includeSubfolders && !isLinkedDirectory(path)) {
                val before = found.size
                scanDirectoryRecursive(
                    dir = path,
                    rootPath = parent,
                    depth = depth + 1,
                    onProgress = { n -> onProgress(before + n) },
                ).forEach { found[it.id] = it }
            }
            if (found.size % 100 == 0) onProgress(found.size)
        }
        onProgress(found.size)

        PickedSource(
            rootRef = (picked.first().parent ?: picked.first()).toString(),
            label = if (picked.size == 1) picked.first().fileName.toString() else "${picked.size} selected items",
            items = found.values.sortedWith(NaturalOrder.fileItems),
            selectionRefs = picked.map { it.toString() },
            occupiedNames = unselectedNames(found),
        )
    }

    /** Names next to the picked items, so the preview can warn before a rename collides with them. */
    private fun unselectedNames(selected: Map<String, FileItem>): Map<String, Set<String>> =
        selected.values.map { it.parentRef }.distinct().associateWith { parentRef ->
            try {
                Files.list(Paths.get(parentRef)).use { stream ->
                    stream.toList()
                        .filter { it.toAbsolutePath().normalize().toString() !in selected }
                        .mapTo(HashSet()) { it.fileName.toString() }
                }
            } catch (_: Exception) {
                emptySet()
            }
        }

    private suspend fun scanPath(
        rootPath: Path,
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val result = scanDirectoryRecursive(rootPath, rootPath, 0, onProgress, includeSubfolders)
        result.sortedWith(NaturalOrder.fileItems)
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
                if (item.isDirectory && includeSubfolders && !isLinkedDirectory(child)) {
                    stack.add(child to (currentDepth + 1))
                }
            }
        }
        onProgress(scanned)
        return collected
    }

    /** Windows junctions report as plain directories and can point back at an ancestor. */
    private fun isLinkedDirectory(dir: Path): Boolean = try {
        Files.readAttributes(dir, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS).isOther &&
            dir.toRealPath() != dir.toRealPath(LinkOption.NOFOLLOW_LINKS)
    } catch (_: IOException) {
        true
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
                platformRef = normalized,
                depth = depth,
                isReadOnly = DesktopFileChanges.isReadOnly(path),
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
