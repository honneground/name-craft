package com.namecraft.platform

import androidx.compose.ui.graphics.ImageBitmap
import com.namecraft.engine.FileChangeOperations
import com.namecraft.engine.RenameOperations
import com.namecraft.engine.TransferOperations
import com.namecraft.model.FileDetails
import com.namecraft.model.FileItem

enum class PlatformKind {
    DESKTOP,
    ANDROID,
    WEB,
}

/** An optional per-user integration. Its state belongs to the file manager, outside app preferences. */
interface FolderMenu {
    suspend fun enabled(): Boolean
    suspend fun setEnabled(enabled: Boolean)
}

data class PlatformInfo(
    val kind: PlatformKind,
    val name: String,
    val supportsDragAndDrop: Boolean = false,
    val supportsFilePicking: Boolean = true,
    /** True in a browser, where files cannot be found again once the page is closed. */
    val forgetsFiles: Boolean = false,
    /** False where the system offers no access to folders, which leaves the samples. */
    val canOpenFolders: Boolean = true,
    val restrictionNote: String? = null,
    /** Whether dates and attributes can be changed. */
    val canChangeFiles: Boolean = false,
    /** Whether files can go to another folder. */
    val canTransfer: Boolean = false,
    val canChangeWindowsAttributes: Boolean = false,
    val folderMenu: FolderMenu? = null,
)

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
    /** Samples have nothing to copy or move. */
    val canTransfer: Boolean = true,
    /** False where files could not be moved back, because their folder is not known. */
    val canMoveAway: Boolean = true,
)

interface PlatformFileSystem {
    val info: PlatformInfo
    val renameOperations: RenameOperations

    /** Null where dates and attributes cannot be changed. */
    val fileChanges: FileChangeOperations? get() = null

    /** Null where files have to stay in their folder. */
    val transfers: TransferOperations? get() = null

    /** What is written inside the file [item]; null when there is nothing or it cannot be read. */
    suspend fun readDetails(item: FileItem): FileDetails? = null

    /**
     * The first [limit] bytes of the file [item], or all of it when it is shorter. Null when it
     * cannot be read. Never keeps the file from being renamed meanwhile.
     */
    suspend fun readStart(item: FileItem, limit: Int): ByteArray? = null

    /** Hands out all of the file [item] in pieces, of which only the first `length` bytes count. False when it cannot be read. */
    suspend fun readAll(item: FileItem, onPart: suspend (bytes: ByteArray, length: Int) -> Unit): Boolean = false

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
}

/** Append-only log that is exclusively owned by one running batch. */
interface AppendLog {
    /**
     * Hands [line] to the operating system before returning, so it survives a process crash. A
     * [durable] line is on the disk by then and survives a power cut too.
     */
    suspend fun append(line: String, durable: Boolean = false)

    /** Releases ownership and keeps the content for recovery. */
    suspend fun close()

    /** Releases ownership and deletes the content. */
    suspend fun discard()
}

class LogBusyException : Exception("Another Name Craft window is working on files right now. Try again when it is done.")

interface PlatformStorage {
    fun readText(key: String): String?

    /** Replaces the value atomically. Returns false when it could not be stored. */
    fun writeText(key: String, value: String): Boolean

    /**
     * Starts an empty log, or adds to the one that is there when [keep] is set. Returns null when
     * unsupported or unavailable; throws [LogBusyException].
     */
    suspend fun openLog(key: String, keep: Boolean = false): AppendLog? = null

    /** Lines of a log left behind by a dead process; null when there is none or it is in use. */
    suspend fun readLeftoverLog(key: String): List<String>? = null
    suspend fun deleteLeftoverLog(key: String) = Unit

    fun copyToClipboard(text: String)
}

/** A picture scaled down for the screen, with the size it has in its file. */
class Picture(val bitmap: ImageBitmap, val width: Int, val height: Int)

/** Few bytes can hold a picture that would fill the memory. */
const val MAX_PICTURE_PIXELS = 120_000_000L

/** Upright and not much larger than [maxSide] pixels. Null when this system cannot show it. */
expect fun decodePicture(bytes: ByteArray, maxSide: Int): Picture?

/** [text] with letters like "é" taken apart into the plain letter and its mark. */
expect fun decomposed(text: String): String

class HttpReply(val status: Int, val body: String)

/** Asks [url] once, for ten seconds at most. Throws when there is no answer. */
expect suspend fun httpGet(url: String): HttpReply

/** Loads the page again in a browser. Nothing happens elsewhere. */
expect fun reloadApp()

expect fun createPlatformFileSystem(): PlatformFileSystem
expect fun createPlatformStorage(): PlatformStorage
expect fun currentTimeMillis(): Long

/** Local time minus UTC at [epochMillis], daylight saving included. */
expect fun utcOffsetMillis(epochMillis: Long): Long
