package com.namecraft.platform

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

@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
@JsFun("(text) => text.normalize('NFD')")
private external fun jsDecomposed(text: String): String

actual fun decomposed(text: String): String = jsDecomposed(text)

class WasmFileSystem : PlatformFileSystem {
    private val localFolders = LocalFolders()

    override val info = PlatformInfo(
        kind = PlatformKind.WEB,
        name = "Web (Kotlin/Wasm)",
        supportsDragAndDrop = false,
        supportsFilePicking = false,
        forgetsFiles = true,
        canOpenFolders = localFolders.isSupported,
        canTransfer = localFolders.isSupported,
    )

    override val transfers: TransferOperations? = if (localFolders.isSupported) WebTransfers(localFolders) else null

    override val renameOperations: RenameOperations get() = localFolders

    override suspend fun readDetails(item: FileItem): FileDetails? = localFolders.readDetails(item)

    override suspend fun readStart(item: FileItem, limit: Int): ByteArray? = localFolders.readStart(item, limit)

    override suspend fun readAll(item: FileItem, onPart: suspend (bytes: ByteArray, length: Int) -> Unit): Boolean =
        localFolders.readAll(item, onPart)

    override suspend fun pickDirectory(
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): PickedSource? = localFolders.pick(includeSubfolders, onProgress)

    override suspend fun pickFiles(
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): PickedSource? = null

    override suspend fun scanRoot(
        rootRef: String,
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): List<FileItem> = localFolders.scan(rootRef, includeSubfolders, onProgress)

    override suspend fun scanSelection(
        refs: List<String>,
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): PickedSource? = null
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
