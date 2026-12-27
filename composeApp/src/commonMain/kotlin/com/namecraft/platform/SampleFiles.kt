package com.namecraft.platform

import com.namecraft.engine.NaturalOrder
import com.namecraft.engine.RenameOperations
import com.namecraft.model.FileDetails
import com.namecraft.model.FileItem
import com.namecraft.model.Shot

/** Where the samples live. No system has a folder with such a name, so they never get mixed up with files. */
const val SAMPLE_ROOT = "sample:/Workspace"

fun isSampleRef(ref: String) = ref == SAMPLE_ROOT || ref.startsWith("$SAMPLE_ROOT/")

/** Made-up files to try the rules on. They are only in memory and start over whenever they are opened. */
class SampleFiles : RenameOperations {
    private val nodes = LinkedHashMap<String, FileItem>()

    fun open(includeSubfolders: Boolean, canOpenFolders: Boolean): PickedSource {
        nodes.clear()
        file("IMG_20260704_1015.JPG", 4_200_000, 1783160100000L, "2026-07-04T10:15:00", 4032, 3024)
        file("IMG_20260704_1432.JPG", 3_800_000, 1783175520000L, "2026-07-04T14:32:00", 4032, 3024)
        file("Vacation  Draft (Final) [v2].png", 1_900_000, 1783260000000L, "2026-07-05", 1920, 1080)
        file("a.jpg", 512_000, 1783300000000L, "2026-07-06", 1280, 720)
        file("b.jpg", 640_000, 1783300600000L, "2026-07-06", 1280, 720)
        file("Project Report  2026.PDF", 240_000, 1783400000000L)
        file("meeting_notes_draft.txt", 12_400, 1783450000000L)
        file(".DS_Store", 6_148, 1783450000000L)
        file("Archive", 0, 1783450000000L, isDirectory = true)
        file("scan_001.png", 890_000, 1782800000000L, "2026-06-30", 2480, 3508, folder = "Archive")
        file("scan_002.png", 920_000, 1782803600000L, "2026-06-30", 2480, 3508, folder = "Archive")
        file("old_invoice (copy).pdf", 145_000, 1782900000000L, folder = "Archive")
        return PickedSource(
            rootRef = SAMPLE_ROOT,
            label = LABEL,
            canTransfer = false,
            items = scan(includeSubfolders),
            note = if (canOpenFolders) "These are sample files. Open a folder to rename your own."
            else "These are sample files. To rename your own, use Chrome or Edge on a computer, or install the app.",
        )
    }

    fun scan(includeSubfolders: Boolean): List<FileItem> =
        nodes.values.filter { includeSubfolders || it.depth == 0 }.sortedWith(NaturalOrder.fileItems)

    private fun file(
        name: String,
        size: Long,
        modified: Long,
        taken: String? = null,
        width: Int? = null,
        height: Int? = null,
        folder: String = "",
        isDirectory: Boolean = false,
    ) {
        val parent = if (folder.isEmpty()) SAMPLE_ROOT else "$SAMPLE_ROOT/$folder"
        val ref = "$parent/$name"
        nodes[ref] = FileItem(
            id = ref,
            name = name,
            parentRef = parent,
            relativeParentPath = folder,
            parentPath = if (folder.isEmpty()) LABEL else "$LABEL/$folder",
            isDirectory = isDirectory,
            isHidden = name.startsWith('.'),
            sizeBytes = size,
            lastModifiedMillis = modified,
            createdMillis = modified,
            exifDate = taken,
            imageWidth = width,
            imageHeight = height,
            platformRef = ref,
            depth = if (folder.isEmpty()) 0 else 1,
            shot = if (taken == null) null else Shot("Sample X1", "35mm F2", "200", "f2.8", "1-250s", "35mm"),
            author = "Alex Morgan".takeIf { name.endsWith(".pdf", ignoreCase = true) },
        )
    }

    override suspend fun rename(itemRef: String, newName: String): Result<String> = runCatching {
        val current = nodes[itemRef] ?: error("Item not found: ${itemRef.substringAfterLast('/')}")
        val isTaken = nodes.values.any {
            it.id != current.id && it.parentRef == current.parentRef && it.name.equals(newName, ignoreCase = true)
        }
        if (isTaken) error("Target '$newName' already exists")

        val newRef = "${current.parentRef}/$newName"
        nodes.remove(itemRef)
        nodes[newRef] = current.copy(id = newRef, name = newName, platformRef = newRef)
        for ((ref, item) in nodes.entries.filter { it.key.startsWith("$itemRef/") }.map { it.key to it.value }) {
            nodes.remove(ref)
            val moved = newRef + ref.removePrefix(itemRef)
            val parent = moved.substringBeforeLast('/')
            nodes[moved] = item.copy(
                id = moved,
                parentRef = parent,
                relativeParentPath = parent.removePrefix(SAMPLE_ROOT).removePrefix("/"),
                parentPath = LABEL + parent.removePrefix(SAMPLE_ROOT),
                platformRef = moved,
            )
        }
        newRef
    }

    override suspend fun exists(itemRef: String) = itemRef in nodes

    override suspend fun resolveChildRef(parentRef: String, name: String) = "$parentRef/$name".takeIf { it in nodes }

    override suspend fun parentRefOf(itemRef: String) = nodes[itemRef]?.parentRef

    private companion object {
        const val LABEL = "Sample files"
    }
}

/** The files of a system, and the samples next to them. */
class FilesWithSamples(private val files: PlatformFileSystem) : PlatformFileSystem by files {
    private val samples = SampleFiles()

    fun openSamples(includeSubfolders: Boolean) = samples.open(includeSubfolders, files.info.canOpenFolders)

    /** The undo history can hold batches of both kinds, so every ref goes to where it came from. */
    override val renameOperations: RenameOperations = object : RenameOperations {
        private fun owner(ref: String) = if (isSampleRef(ref)) samples else files.renameOperations
        override suspend fun rename(itemRef: String, newName: String) = owner(itemRef).rename(itemRef, newName)
        override suspend fun exists(itemRef: String) = owner(itemRef).exists(itemRef)
        override suspend fun resolveChildRef(parentRef: String, name: String) = owner(parentRef).resolveChildRef(parentRef, name)
        override suspend fun parentRefOf(itemRef: String) = owner(itemRef).parentRefOf(itemRef)
    }

    override suspend fun readDetails(item: FileItem): FileDetails? =
        if (isSampleRef(item.platformRef)) FileDetails(takenAt = item.exifDate, width = item.imageWidth, height = item.imageHeight, shot = item.shot, author = item.author)
        else files.readDetails(item)

    override suspend fun readStart(item: FileItem, limit: Int): ByteArray? =
        if (isSampleRef(item.platformRef)) null else files.readStart(item, limit)

    override suspend fun readAll(item: FileItem, onPart: suspend (bytes: ByteArray, length: Int) -> Unit): Boolean =
        !isSampleRef(item.platformRef) && files.readAll(item, onPart)

    override suspend fun scanRoot(
        rootRef: String,
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): List<FileItem> =
        if (isSampleRef(rootRef)) samples.scan(includeSubfolders).also { onProgress(it.size) }
        else files.scanRoot(rootRef, includeSubfolders, onProgress)
}
