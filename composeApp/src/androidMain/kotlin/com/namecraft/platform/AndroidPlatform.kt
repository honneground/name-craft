package com.namecraft.platform

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import com.namecraft.engine.RenameOperations
import com.namecraft.model.FileItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.coroutines.coroutineContext

object AndroidPlatformContext {
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun requireContext(): Context =
        appContext ?: error("AndroidPlatformContext not initialized")
}

object AndroidSystemLocale {
    fun isChinese(context: Context): Boolean {
        val locale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            context.resources.configuration.locales[0]
        } else {
            @Suppress("DEPRECATION")
            context.resources.configuration.locale
        }
        return (locale ?: Locale.getDefault()).language.lowercase() == "zh"
    }
}

class AndroidRenameOperations(
    private val context: Context,
) : RenameOperations {
    override suspend fun rename(itemRef: String, newName: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (itemRef.startsWith("content://")) {
                    val uri = Uri.parse(itemRef)
                    val renamedUri = DocumentsContract.renameDocument(
                        context.contentResolver,
                        uri,
                        newName,
                    ) ?: error("SAF provider returned null for '$newName'")
                    renamedUri.toString()
                } else {
                    val source = File(itemRef)
                    val parent = source.parentFile ?: error("Item has no parent: $itemRef")
                    val target = File(parent, newName)
                    if (!source.renameTo(target)) {
                        error("Failed to rename '${source.name}' to '$newName'")
                    }
                    target.absolutePath
                }
            }
        }

    override suspend fun exists(itemRef: String): Boolean = withContext(Dispatchers.IO) {
        if (itemRef.startsWith("content://")) {
            val uri = Uri.parse(itemRef)
            try {
                context.contentResolver.query(
                    uri,
                    arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    cursor.moveToFirst()
                } ?: false
            } catch (_: Throwable) {
                false
            }
        } else {
            File(itemRef).exists()
        }
    }

    override suspend fun resolveChildRef(parentRef: String, name: String): String? =
        withContext(Dispatchers.IO) {
            if (parentRef.startsWith("content://")) {
                val treeUri = Uri.parse(parentRef)
                val parentDocId = try {
                    DocumentsContract.getDocumentId(treeUri)
                } catch (_: Throwable) {
                    DocumentsContract.getTreeDocumentId(treeUri)
                }
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
                try {
                    context.contentResolver.query(
                        childrenUri,
                        arrayOf(
                            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        ),
                        null,
                        null,
                        null,
                    )?.use { cursor ->
                        val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                        val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        while (cursor.moveToNext()) {
                            if (idIdx >= 0 && nameIdx >= 0 && cursor.getString(nameIdx) == name) {
                                val docId = cursor.getString(idIdx)
                                return@withContext DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString()
                            }
                        }
                    }
                } catch (_: Throwable) {
                    return@withContext null
                }
                null
            } else {
                File(parentRef, name).absolutePath
            }
        }

    override suspend fun parentRefOf(itemRef: String): String? =
        if (itemRef.startsWith("content://")) null else File(itemRef).parent
}

class AndroidFileSystemBridge(
    private val context: Context,
    private val launchOpenTree: () -> Unit,
    private val launchOpenFiles: () -> Unit,
    private val requestLegacyStoragePermission: () -> Unit,
) : PlatformFileSystem {

    override val info = PlatformInfo(
        kind = PlatformKind.ANDROID,
        name = "Android (API ${Build.VERSION.SDK_INT})",
        supportsDragAndDrop = false,
        supportsFilePicking = true,
        restrictionNote = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            "Uses Storage Access Framework (no all-files permission). Android restricts selecting the internal storage root, Android/data, and Android/obb."
        } else {
            null
        },
        restrictionNoteZh = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            "使用系统 SAF 授权（无需全盘文件权限）。受 Android 系统限制，无法选择内部存储根目录、Android/data 与 Android/obb。"
        } else {
            null
        },
    )

    override val renameOperations: RenameOperations = AndroidRenameOperations(context)

    private var pendingTree: CompletableDeferred<Uri?>? = null
    private var pendingFiles: CompletableDeferred<List<Uri>>? = null
    private var pendingPermission: CompletableDeferred<Boolean>? = null

    fun deliverPickedTree(uri: Uri?) {
        pendingTree?.complete(uri)
        pendingTree = null
    }

    fun deliverPickedDocuments(uris: List<Uri>) {
        pendingFiles?.complete(uris)
        pendingFiles = null
    }

    fun deliverPermissionResult(granted: Boolean) {
        pendingPermission?.complete(granted)
        pendingPermission = null
    }

    override suspend fun pickDirectory(
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): PickedSource? {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
            val permDeferred = CompletableDeferred<Boolean>()
            pendingPermission = permDeferred
            requestLegacyStoragePermission()
            permDeferred.await()
        }
        val deferred = CompletableDeferred<Uri?>()
        pendingTree = deferred
        launchOpenTree()
        val treeUri = deferred.await() ?: return null
        val items = scanTreeUri(treeUri, includeSubfolders, onProgress)
        val label = resolveTreeLabel(treeUri)
        return PickedSource(
            rootRef = treeUri.toString(),
            label = label,
            items = items,
        )
    }

    override suspend fun pickFiles(
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): PickedSource? {
        val deferred = CompletableDeferred<List<Uri>>()
        pendingFiles = deferred
        launchOpenFiles()
        val uris = deferred.await()
        if (uris.isEmpty()) return null
        val items = withContext(Dispatchers.IO) {
            val out = mutableListOf<FileItem>()
            for ((idx, uri) in uris.withIndex()) {
                coroutineContext.ensureActive()
                readDocumentMetadata(uri)?.let { out += it }
                if ((idx + 1) % 25 == 0) onProgress(out.size)
            }
            onProgress(out.size)
            out
        }
        return PickedSource(
            rootRef = uris.first().toString(),
            label = if (items.size == 1) items.first().name else "${items.size} selected items",
            items = items,
        )
    }

    override suspend fun scanRoot(
        rootRef: String,
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): List<FileItem> {
        return if (rootRef.startsWith("content://")) {
            val uri = Uri.parse(rootRef)
            if (DocumentsContract.isTreeUri(uri)) {
                scanTreeUri(uri, includeSubfolders, onProgress)
            } else {
                listOfNotNull(readDocumentMetadata(uri))
            }
        } else {
            emptyList()
        }
    }

    private suspend fun scanTreeUri(
        treeUri: Uri,
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val resolver = context.contentResolver
        val collected = mutableListOf<FileItem>()

        data class Node(val docId: String, val relPath: String, val depth: Int)
        val queue = ArrayDeque<Node>()
        queue.add(Node(rootDocId, "", 0))

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )

        var scanned = 0
        while (queue.isNotEmpty()) {
            coroutineContext.ensureActive()
            val current = queue.removeFirst()
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, current.docId)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, current.docId)

            try {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext()) {
                        coroutineContext.ensureActive()
                        if (idIdx < 0 || nameIdx < 0) continue
                        val childId = cursor.getString(idIdx) ?: continue
                        val displayName = cursor.getString(nameIdx) ?: continue
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                        val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                        val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                        val modified = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                        val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId).toString()

                        collected += FileItem(
                            id = childUri,
                            name = displayName,
                            parentRef = parentDocUri.toString(),
                            relativeParentPath = current.relPath,
                            isDirectory = isDir,
                            isHidden = displayName.startsWith('.'),
                            sizeBytes = size,
                            lastModifiedMillis = modified,
                            createdMillis = modified,
                            platformRef = childUri,
                            depth = current.depth,
                        )
                        scanned++
                        if (scanned % 25 == 0) {
                            onProgress(scanned)
                        }
                        if (isDir && includeSubfolders) {
                            val nextRel = if (current.relPath.isEmpty()) displayName else "${current.relPath}/$displayName"
                            queue.add(Node(childId, nextRel, current.depth + 1))
                        }
                    }
                }
            } catch (_: SecurityException) {
                // Skip unreadable subfolder gracefully.
            } catch (_: IllegalArgumentException) {
                // Skip malformed document nodes.
            }
        }
        onProgress(scanned)
        collected.sortedWith(compareBy({ !it.isDirectory }, { it.relativeDisplayPath.lowercase() }))
    }

    private fun readDocumentMetadata(uri: Uri): FileItem? {
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        return try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return null
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                val name = if (nameIdx >= 0) cursor.getString(nameIdx) else return null
                val isDir = mimeIdx >= 0 && cursor.getString(mimeIdx) == DocumentsContract.Document.MIME_TYPE_DIR
                val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                val mod = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                val ref = uri.toString()
                FileItem(
                    id = ref,
                    name = name,
                    parentRef = uri.authority ?: "saf",
                    relativeParentPath = "",
                    isDirectory = isDir,
                    isHidden = name.startsWith('.'),
                    sizeBytes = size,
                    lastModifiedMillis = mod,
                    createdMillis = mod,
                    platformRef = ref,
                    depth = 0,
                )
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun resolveTreeLabel(treeUri: Uri): String {
        val docId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Throwable) {
            return treeUri.lastPathSegment ?: "Selected Folder"
        }
        return docId.substringAfter(':').ifEmpty { docId }
    }
}

class AndroidStorage(
    private val context: Context,
) : PlatformStorage {
    override fun readText(key: String): String? {
        return try {
            val file = File(context.filesDir, "$key.json")
            if (file.isFile) file.readText(Charsets.UTF_8) else null
        } catch (_: Throwable) {
            null
        }
    }

    override fun writeText(key: String, value: String) {
        try {
            val file = File(context.filesDir, "$key.json")
            file.writeText(value, Charsets.UTF_8)
        } catch (_: Throwable) {
            // Non-fatal persistence failure.
        }
    }

    override fun copyToClipboard(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Name Craft Log", text))
    }
}

actual fun createPlatformFileSystem(): PlatformFileSystem {
    val ctx = AndroidPlatformContext.requireContext()
    return AndroidFileSystemBridge(
        context = ctx,
        launchOpenTree = {},
        launchOpenFiles = {},
        requestLegacyStoragePermission = {},
    )
}

actual fun createPlatformStorage(): PlatformStorage = AndroidStorage(AndroidPlatformContext.requireContext())
actual fun currentTimeMillis(): Long = System.currentTimeMillis()
actual fun isSystemLanguageChinese(): Boolean = AndroidSystemLocale.isChinese(AndroidPlatformContext.requireContext())
