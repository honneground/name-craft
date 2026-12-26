package com.namecraft.platform

import com.namecraft.engine.FileChangeOperations
import com.namecraft.engine.RenameOperations
import com.namecraft.model.FileDetails
import com.namecraft.model.FileItem

enum class PlatformKind {
    DESKTOP,
    ANDROID,
    WEB,
}

data class PlatformInfo(
    val kind: PlatformKind,
    val name: String,
    val supportsDragAndDrop: Boolean = false,
    val supportsFilePicking: Boolean = true,
    val isDemoSandbox: Boolean = false,
    /** False where the system offers no access to folders and only samples can be shown. */
    val canOpenFolders: Boolean = true,
    val restrictionNote: String? = null,
    /** Whether dates, attributes and other folders are within reach. */
    val canChangeFiles: Boolean = false,
    val canChangeWindowsAttributes: Boolean = false,
)

/** Where the sample files of a sandbox live. */
const val SAMPLE_ROOT = "/Workspace"

data class PickedSource(
    val rootRef: String,
    val label: String,
    val items: List<FileItem>,
    /** Set when the user picked individual items rather than a whole folder. */
    val selectionRefs: List<String>? = null,
    /** Names per parentRef that exist on disk but are not part of [items]. */
    val occupiedNames: Map<String, Set<String>> = emptyMap(),
    /** Something to know about these items, shown for as long as they are open. */
    val note: String? = null,
    /** Some systems can only rename files. */
    val canRenameFolders: Boolean = true,
)

interface PlatformFileSystem {
    val info: PlatformInfo
    val renameOperations: RenameOperations

    /** Null where files can be renamed but not changed in other ways. */
    val fileChanges: FileChangeOperations? get() = null

    /** What is written inside the file [item]; null when there is nothing or it cannot be read. */
    suspend fun readDetails(item: FileItem): FileDetails? = null

    suspend fun pickDirectory(
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): PickedSource?

    suspend fun pickFiles(
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): PickedSource?

    suspend fun scanRoot(
        rootRef: String,
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): List<FileItem>

    /** Re-reads individually picked items. Never widens the scope to their parent folder. */
    suspend fun scanSelection(
        refs: List<String>,
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): PickedSource?

    suspend fun resetDemo(): PickedSource? = null
}

/** Append-only log that is exclusively owned by one running batch. */
interface AppendLog {
    /** Hands [line] to the operating system before returning, so it survives a process crash. */
    fun append(line: String)

    /** Releases ownership and keeps the content for recovery. */
    fun close()

    /** Releases ownership and deletes the content. */
    fun discard()
}

class LogBusyException : Exception("Another Name Craft window is renaming files right now. Try again when it is done.")

interface PlatformStorage {
    fun readText(key: String): String?

    /** Replaces the value atomically. Returns false when it could not be stored. */
    fun writeText(key: String, value: String): Boolean

    /** Starts an empty log. Returns null when unsupported or unavailable; throws [LogBusyException]. */
    fun openLog(key: String): AppendLog? = null

    /** Lines of a log left behind by a dead process; null when there is none or it is in use. */
    fun readLeftoverLog(key: String): List<String>? = null
    fun deleteLeftoverLog(key: String) = Unit

    fun copyToClipboard(text: String)
}

expect fun createPlatformFileSystem(): PlatformFileSystem
expect fun createPlatformStorage(): PlatformStorage
expect fun currentTimeMillis(): Long

/** Local time minus UTC at [epochMillis], daylight saving included. */
expect fun utcOffsetMillis(epochMillis: Long): Long
