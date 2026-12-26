package com.namecraft.platform

import com.namecraft.engine.NaturalOrder
import com.namecraft.engine.RenameOperations
import com.namecraft.engine.TransferOperations
import com.namecraft.model.FileDetails
import com.namecraft.model.FileItem
import kotlinx.browser.window

@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
@JsFun("() => Date.now()")
private external fun jsDateNow(): Double

@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
@JsFun("(ms) => -new Date(ms).getTimezoneOffset() * 60000")
private external fun jsUtcOffsetMillis(epochMillis: Double): Double

private class VirtualRenameOperations(
    private val nodes: MutableMap<String, FileItem>,
) : RenameOperations {
    override suspend fun rename(itemRef: String, newName: String): Result<String> = runCatching {
        val current = nodes[itemRef] ?: error("Item not found: $itemRef")
        val parent = current.parentRef
        val siblingExists = nodes.values.any {
            it.id != current.id && it.parentRef == parent && it.name.equals(newName, ignoreCase = true)
        }
        if (siblingExists) error("Target '$newName' already exists")

        val newRef = if (parent == "/") "/$newName" else "$parent/$newName"
        nodes.remove(itemRef)
        val updated = current.copy(
            id = newRef,
            name = newName,
            platformRef = newRef,
        )
        nodes[newRef] = updated

        if (current.isDirectory) {
            val oldPrefix = "$itemRef/"
            val childrenToMove = nodes.entries.filter { it.key.startsWith(oldPrefix) }.toList()
            for ((oldChildKey, childItem) in childrenToMove) {
                nodes.remove(oldChildKey)
                val suffix = oldChildKey.removePrefix(oldPrefix)
                val newChildRef = "$newRef/$suffix"
                val newParent = newChildRef.substringBeforeLast('/').ifEmpty { "/" }
                val newRelParent = newParent.removePrefix("/").let { if (it == "Workspace") "" else it.removePrefix("Workspace/") }
                nodes[newChildRef] = childItem.copy(
                    id = newChildRef,
                    parentRef = newParent,
                    relativeParentPath = newRelParent,
                    platformRef = newChildRef,
                )
            }
        }
        newRef
    }

    override suspend fun exists(itemRef: String): Boolean = nodes.containsKey(itemRef)

    override suspend fun resolveChildRef(parentRef: String, name: String): String? {
        val candidate = if (parentRef == "/") "/$name" else "$parentRef/$name"
        return if (nodes.containsKey(candidate)) candidate else null
    }

    override suspend fun parentRefOf(itemRef: String): String? = nodes[itemRef]?.parentRef
}

class WasmFileSystem : PlatformFileSystem {
    private val nodes = LinkedHashMap<String, FileItem>()
    private val localFolders = LocalFolders()

    init {
        seedDemoWorkspace()
    }

    override val info = PlatformInfo(
        kind = PlatformKind.WEB,
        name = "Web (Kotlin/Wasm)",
        supportsDragAndDrop = false,
        supportsFilePicking = false,
        isDemoSandbox = true,
        canOpenFolders = localFolders.isSupported,
        canTransfer = localFolders.isSupported,
    )

    override val transfers: TransferOperations? = if (localFolders.isSupported) WebTransfers(localFolders) else null

    private val sample = VirtualRenameOperations(nodes)

    /** The undo history can hold batches of both kinds, so every ref goes to where it came from. */
    override val renameOperations: RenameOperations = object : RenameOperations {
        private fun owner(ref: String) = if (localFolders.owns(ref)) localFolders else sample
        override suspend fun rename(itemRef: String, newName: String) = owner(itemRef).rename(itemRef, newName)
        override suspend fun exists(itemRef: String) = owner(itemRef).exists(itemRef)
        override suspend fun resolveChildRef(parentRef: String, name: String) = owner(parentRef).resolveChildRef(parentRef, name)
        override suspend fun parentRefOf(itemRef: String) = owner(itemRef).parentRefOf(itemRef)
    }

    override suspend fun readDetails(item: FileItem): FileDetails? =
        if (localFolders.owns(item.platformRef)) localFolders.readDetails(item)
        else FileDetails(takenAt = item.exifDate, width = item.imageWidth, height = item.imageHeight)

    override suspend fun pickDirectory(
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): PickedSource? = localFolders.pick(includeSubfolders, onProgress)

    override suspend fun pickFiles(
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): PickedSource = resetDemo(includeSubfolders)

    override suspend fun scanRoot(
        rootRef: String,
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): List<FileItem> {
        if (localFolders.owns(rootRef)) return localFolders.scan(rootRef, includeSubfolders, onProgress)
        val items = nodes.values
            .filter { includeSubfolders || it.depth == 0 }
            .sortedWith(NaturalOrder.fileItems)
        onProgress(items.size)
        return items
    }

    override suspend fun scanSelection(
        refs: List<String>,
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): PickedSource? = null

    override suspend fun resetDemo(): PickedSource = resetDemo(includeSubfolders = false)

    private fun resetDemo(includeSubfolders: Boolean): PickedSource {
        seedDemoWorkspace()
        return PickedSource(
            rootRef = SAMPLE_ROOT,
            label = "Sample Workspace",
            canTransfer = false,
            items = nodes.values
                .filter { includeSubfolders || it.depth == 0 }
                .sortedWith(NaturalOrder.fileItems),
            note = if (localFolders.isSupported) "These are sample files. Open a folder to rename your own."
            else "These are sample files. To rename your own, use Chrome or Edge on a computer, or install the app.",
        )
    }

    private fun seedDemoWorkspace() {
        nodes.clear()
        val sampleItems = listOf(
            FileItem("/Workspace/IMG_20260704_1015.JPG", "IMG_20260704_1015.JPG", "/Workspace", "", false, false, 4_200_000, 1783160100000L, 1783160100000L, "2026-07-04T10:15:00", 4032, 3024, "/Workspace/IMG_20260704_1015.JPG", 0),
            FileItem("/Workspace/IMG_20260704_1432.JPG", "IMG_20260704_1432.JPG", "/Workspace", "", false, false, 3_800_000, 1783175520000L, 1783175520000L, "2026-07-04T14:32:00", 4032, 3024, "/Workspace/IMG_20260704_1432.JPG", 0),
            FileItem("/Workspace/Vacation  Draft (Final) [v2].png", "Vacation  Draft (Final) [v2].png", "/Workspace", "", false, false, 1_900_000, 1783260000000L, 1783260000000L, "2026-07-05", 1920, 1080, "/Workspace/Vacation  Draft (Final) [v2].png", 0),
            FileItem("/Workspace/a.jpg", "a.jpg", "/Workspace", "", false, false, 512_000, 1783300000000L, 1783300000000L, "2026-07-06", 1280, 720, "/Workspace/a.jpg", 0),
            FileItem("/Workspace/b.jpg", "b.jpg", "/Workspace", "", false, false, 640_000, 1783300600000L, 1783300600000L, "2026-07-06", 1280, 720, "/Workspace/b.jpg", 0),
            FileItem("/Workspace/Project Report  2026.PDF", "Project Report  2026.PDF", "/Workspace", "", false, false, 240_000, 1783400000000L, 1783400000000L, null, null, null, "/Workspace/Project Report  2026.PDF", 0),
            FileItem("/Workspace/meeting_notes_draft.txt", "meeting_notes_draft.txt", "/Workspace", "", false, false, 12_400, 1783450000000L, 1783450000000L, null, null, null, "/Workspace/meeting_notes_draft.txt", 0),
            FileItem("/Workspace/.DS_Store", ".DS_Store", "/Workspace", "", false, true, 6_148, 1783450000000L, 1783450000000L, null, null, null, "/Workspace/.DS_Store", 0),
            FileItem("/Workspace/Archive", "Archive", "/Workspace", "", true, false, 0, 1783450000000L, 1783450000000L, null, null, null, "/Workspace/Archive", 0),
            FileItem("/Workspace/Archive/scan_001.png", "scan_001.png", "/Workspace/Archive", "Archive", false, false, 890_000, 1782800000000L, 1782800000000L, "2026-06-30", 2480, 3508, "/Workspace/Archive/scan_001.png", 1),
            FileItem("/Workspace/Archive/scan_002.png", "scan_002.png", "/Workspace/Archive", "Archive", false, false, 920_000, 1782803600000L, 1782803600000L, "2026-06-30", 2480, 3508, "/Workspace/Archive/scan_002.png", 1),
            FileItem("/Workspace/Archive/old_invoice (copy).pdf", "old_invoice (copy).pdf", "/Workspace/Archive", "Archive", false, false, 145_000, 1782900000000L, 1782900000000L, null, null, null, "/Workspace/Archive/old_invoice (copy).pdf", 1),
        )
        for (item in sampleItems) {
            nodes[item.id] = item
        }
    }
}

class WasmStorage : PlatformStorage {
    private val prefix = "namecraft_"

    override fun readText(key: String): String? = try {
        window.localStorage.getItem(prefix + key)
    } catch (_: Throwable) {
        null
    }

    override fun writeText(key: String, value: String): Boolean = try {
        window.localStorage.setItem(prefix + key, value)
        true
    } catch (_: Throwable) {
        // Storage quota or private browsing restriction.
        false
    }

    override suspend fun openLog(key: String, keep: Boolean) = WebDatabase.openLog(key, keep)
    override suspend fun readLeftoverLog(key: String) = WebDatabase.readLeftoverLog(key)
    override suspend fun deleteLeftoverLog(key: String) = WebDatabase.deleteLeftoverLog(key)

    override fun copyToClipboard(text: String) {
        try {
            window.navigator.clipboard.writeText(text)
        } catch (_: Throwable) {
            // Clipboard API requires secure context/gesture.
        }
    }
}

actual fun createPlatformFileSystem(): PlatformFileSystem = WasmFileSystem()
actual fun createPlatformStorage(): PlatformStorage = WasmStorage()
@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
actual fun currentTimeMillis(): Long = jsDateNow().toLong()

@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
actual fun utcOffsetMillis(epochMillis: Long): Long = jsUtcOffsetMillis(epochMillis.toDouble()).toLong()
