package com.namecraft.platform

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import com.namecraft.engine.ByteSource
import com.namecraft.engine.DetailsReader
import com.namecraft.engine.NaturalOrder
import com.namecraft.engine.RenameOperations
import com.namecraft.engine.TransferOperations
import com.namecraft.model.Destination
import com.namecraft.model.FileDetails
import com.namecraft.model.FileItem
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

object AndroidPlatformContext {
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun requireContext(): Context =
        appContext ?: error("AndroidPlatformContext not initialized")
}

class AndroidRenameOperations(
    private val context: Context,
) : RenameOperations {
    override suspend fun rename(itemRef: String, newName: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (itemRef.startsWith("content://")) {
                    val uri = Uri.parse(itemRef)
                    val originalName = displayNameOf(uri)
                    val renamedUri = DocumentsContract.renameDocument(
                        context.contentResolver,
                        uri,
                        newName,
                    ) ?: error("SAF provider returned null for '$newName'")
                    // On a name clash providers do not fail, they pick a name like "photo (1).jpg".
                    val actualName = runCatching { displayNameOf(renamedUri) }.getOrNull()
                    if (actualName != null && actualName != newName) {
                        if (originalName != null) {
                            DocumentsContract.renameDocument(context.contentResolver, renamedUri, originalName)
                        }
                        error("'$newName' already exists or is not allowed here")
                    }
                    renamedUri.toString()
                } else {
                    val source = File(itemRef)
                    val parent = source.parentFile ?: error("Item has no parent: $itemRef")
                    val target = File(parent, newName)
                    // renameTo silently replaces an existing file.
                    if (target.exists() && !source.name.equals(newName, ignoreCase = true)) {
                        error("'$newName' already exists")
                    }
                    if (!source.renameTo(target)) {
                        error("Failed to rename '${source.name}' to '$newName'")
                    }
                    target.absolutePath
                }
            }
        }

    private fun displayNameOf(uri: Uri): String? = context.contentResolver.query(
        uri,
        arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
        null,
        null,
        null,
    )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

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

/** The system dialogs, which only an activity can open. */
interface AndroidPickers {
    fun openTree()
    fun openFiles()
    fun requestLegacyStoragePermission()
}

private class ChannelByteSource(private val channel: FileChannel, override val size: Long) : ByteSource {
    override suspend fun read(offset: Long, length: Int): ByteArray {
        val buffer = ByteBuffer.allocate(length)
        while (buffer.hasRemaining()) {
            if (channel.read(buffer, offset + buffer.position()) < 0) break
        }
        return buffer.array().copyOf(buffer.position())
    }
}

private class MemoryByteSource(private val bytes: ByteArray) : ByteSource {
    override val size = bytes.size.toLong()
    override suspend fun read(offset: Long, length: Int): ByteArray =
        bytes.copyOfRange(offset.toInt(), minOf(offset + length, size).toInt())
}

class AndroidFileSystemBridge(private val context: Context) : PlatformFileSystem {
    /** Set by the activity on screen; its answers arrive through the `deliver` functions. */
    var pickers: AndroidPickers? = null

    override val info = PlatformInfo(
        kind = PlatformKind.ANDROID,
        name = "Android (API ${Build.VERSION.SDK_INT})",
        supportsDragAndDrop = false,
        supportsFilePicking = true,
        canTransfer = true,
        restrictionNote = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            "Uses Storage Access Framework (no all-files permission). Android restricts selecting internal storage root, Android/data, and Android/obb."
        } else {
            null
        },
    )

    private val renames = AndroidRenameOperations(context)
    override val renameOperations: RenameOperations = renames

    override val transfers: TransferOperations = AndroidTransfers(context, renames) {
        pickTree()?.let { Destination(it.toString(), resolveTreeLabel(it)) }
    }

    override suspend fun readDetails(item: FileItem): FileDetails? = withContext(Dispatchers.IO) {
        val uri = Uri.parse(item.platformRef)
        val descriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return@withContext null
        val size = descriptor.statSize
        if (size >= 0) {
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { stream ->
                DetailsReader.read(ChannelByteSource(stream.channel, size), ::utcOffsetMillis)
            }
        } else {
            // A stream from the cloud can only be read from its start, which is where most details are.
            val start = ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readStart(1024 * 1024) }
            DetailsReader.read(MemoryByteSource(start), ::utcOffsetMillis)
        }
    }

    override suspend fun readStart(item: FileItem, limit: Int): ByteArray? = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(Uri.parse(item.platformRef))?.use { it.readStart(limit) }
    }

    override suspend fun readAll(item: FileItem, onPart: suspend (bytes: ByteArray, length: Int) -> Unit): Boolean = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openInputStream(Uri.parse(item.platformRef)) ?: return@withContext false
        stream.use { it.readParts(onPart) }
        true
    }

    private fun InputStream.readStart(limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (out.size() < limit) {
            val count = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (count < 0) break
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }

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
        val treeUri = pickTree() ?: return null
        val items = scanTreeUri(treeUri, includeSubfolders, onProgress)
        val label = resolveTreeLabel(treeUri)
        return PickedSource(
            rootRef = treeUri.toString(),
            label = label,
            items = items,
        )
    }

    private suspend fun pickTree(): Uri? {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
            val permDeferred = CompletableDeferred<Boolean>()
            pendingPermission = permDeferred
            (pickers ?: return null).requestLegacyStoragePermission()
            permDeferred.await()
        }
        val deferred = CompletableDeferred<Uri?>()
        pendingTree = deferred
        (pickers ?: return null).openTree()
        return deferred.await()
    }

    override suspend fun pickFiles(
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): PickedSource? {
        val deferred = CompletableDeferred<List<Uri>>()
        pendingFiles = deferred
        (pickers ?: return null).openFiles()
        return readDocuments(deferred.await(), onProgress)
    }

    override suspend fun scanSelection(
        refs: List<String>,
        includeSubfolders: Boolean,
        onProgress: (scannedCount: Int) -> Unit,
    ): PickedSource? = readDocuments(refs.map(Uri::parse), onProgress)

    private suspend fun readDocuments(
        uris: List<Uri>,
        onProgress: (scannedCount: Int) -> Unit,
    ): PickedSource? {
        if (uris.isEmpty()) return null
        val items = withContext(Dispatchers.IO) {
            val out = mutableListOf<FileItem>()
            for ((idx, uri) in uris.withIndex()) {
                coroutineContext.ensureActive()
                readDocumentMetadata(uri)?.let { out += it }
                if ((idx + 1) % 25 == 0) onProgress(out.size)
            }
            onProgress(out.size)
            out.distinctBy { it.id }.sortedWith(NaturalOrder.fileItems)
        }
        return PickedSource(
            rootRef = uris.first().toString(),
            label = if (items.size == 1) items.first().name else "${items.size} selected items",
            items = items,
            selectionRefs = uris.map { it.toString() },
            canMoveAway = false,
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
        val rootPath = resolveTreeLabel(treeUri)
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
                            parentPath = if (current.relPath.isEmpty()) rootPath else "$rootPath/${current.relPath}",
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
        collected.sortedWith(NaturalOrder.fileItems)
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
                    parentPath = parentPathOf(uri),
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

    /** Only the storage of the device itself puts readable paths into its ids: `primary:Documents/Trip/a.jpg`. */
    private fun parentPathOf(document: Uri): String =
        if (document.authority != "com.android.externalstorage.documents") ""
        else runCatching { DocumentsContract.getDocumentId(document) }.getOrDefault("").substringAfter(':').substringBeforeLast('/', "")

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

    @Synchronized
    override fun writeText(key: String, value: String): Boolean {
        return try {
            val file = File(context.filesDir, "$key.json")
            val tmp = File(context.filesDir, "$key.json.tmp")
            tmp.writeText(value, Charsets.UTF_8)
            // Within one directory this replaces the target atomically.
            tmp.renameTo(file)
        } catch (_: Throwable) {
            false
        }
    }

    override suspend fun openLog(key: String, keep: Boolean): AppendLog? {
        if (!liveLogs.add(key)) throw LogBusyException()
        return try {
            FileAppendLog(key, logFile(key), keep)
        } catch (_: IOException) {
            liveLogs.remove(key)
            null
        }
    }

    override suspend fun readLeftoverLog(key: String): List<String>? = try {
        logFile(key).takeIf { key !in liveLogs && it.isFile }?.readLines(Charsets.UTF_8)
    } catch (_: IOException) {
        null
    }

    override suspend fun deleteLeftoverLog(key: String) {
        if (key !in liveLogs) logFile(key).delete()
    }

    private fun logFile(key: String) = File(context.filesDir, "$key.log")

    private class FileAppendLog(private val key: String, private val file: File, keep: Boolean) : AppendLog {
        private val out = FileOutputStream(file, keep)

        init {
            // The last line may have been cut off.
            if (keep) out.write('\n'.code)
        }

        override suspend fun append(line: String, durable: Boolean) {
            out.write((line + "\n").toByteArray(Charsets.UTF_8))
            if (durable) out.fd.sync()
        }

        override suspend fun close() {
            out.close()
            liveLogs.remove(key)
        }

        override suspend fun discard() {
            out.close()
            file.delete()
            liveLogs.remove(key)
        }
    }

    private companion object {
        /** A recreated activity must not mistake a batch that is still running for a crashed one. */
        val liveLogs: MutableSet<String> = ConcurrentHashMap.newKeySet()
    }

    override fun copyToClipboard(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Name Craft Log", text))
    }
}

actual fun createPlatformFileSystem(): PlatformFileSystem = AndroidFileSystemBridge(AndroidPlatformContext.requireContext())

actual fun createPlatformStorage(): PlatformStorage = AndroidStorage(AndroidPlatformContext.requireContext())
actual fun currentTimeMillis(): Long = System.currentTimeMillis()
actual fun utcOffsetMillis(epochMillis: Long): Long = TimeZone.getDefault().getOffset(epochMillis).toLong()
