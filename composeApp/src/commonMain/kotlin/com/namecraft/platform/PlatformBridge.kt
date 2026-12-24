package com.namecraft.platform

import com.namecraft.engine.RenameOperations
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
    val restrictionNote: String? = null,
    val restrictionNoteZh: String? = null,
)

data class PickedSource(
    val rootRef: String,
    val label: String,
    val items: List<FileItem>,
)

interface PlatformFileSystem {
    val info: PlatformInfo
    val renameOperations: RenameOperations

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

    suspend fun resetDemo(): PickedSource? = null
}

interface PlatformStorage {
    fun readText(key: String): String?
    fun writeText(key: String, value: String)
    fun copyToClipboard(text: String)
}

expect fun createPlatformFileSystem(): PlatformFileSystem
expect fun createPlatformStorage(): PlatformStorage
expect fun currentTimeMillis(): Long
expect fun isSystemLanguageChinese(): Boolean
