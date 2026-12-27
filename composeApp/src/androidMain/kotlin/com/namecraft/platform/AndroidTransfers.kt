package com.namecraft.platform

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.namecraft.engine.Comparison
import com.namecraft.engine.FileStamp
import com.namecraft.engine.NotResumableException
import com.namecraft.engine.PartWriter
import com.namecraft.engine.TransferOperations
import com.namecraft.model.Destination
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Transfers between folders the user has picked. Android has no way to set the date of a copy. */
internal class AndroidTransfers(
    private val context: Context,
    private val renames: AndroidRenameOperations,
    private val pickFolder: suspend () -> Destination?,
) : TransferOperations {
    private val resolver get() = context.contentResolver

    override suspend fun pickDestination(): Destination? {
        val picked = pickFolder() ?: return null
        val ref = folderRef(picked.ref)
        return Destination(ref, picked.label, namesIn(ref) ?: throw IOException("This folder cannot be read"))
    }

    override suspend fun folderRef(rootRef: String): String {
        val tree = Uri.parse(rootRef)
        if (!DocumentsContract.isTreeUri(tree)) return rootRef
        return DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)).toString()
    }

    /** Files that were picked one by one have no folder to look into, and none that could be away. */
    override suspend fun namesIn(ref: String): Set<String>? = withContext(Dispatchers.IO) {
        if (!ref.startsWith("content://")) return@withContext emptySet()
        try {
            list(ref).keys
        } catch (_: Exception) {
            null
        }
    }

    /** The document ids in a folder, by name. */
    private fun list(folderRef: String): Map<String, String> {
        val folder = Uri.parse(folderRef)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getDocumentId(folder))
        val cursor = resolver.query(children, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?: throw IOException("the folder cannot be read")
        return cursor.use {
            buildMap { while (it.moveToNext()) put(it.getString(1) ?: continue, it.getString(0) ?: continue) }
        }
    }

    /** Lets files that were picked one by one be read after a restart. Folders already can. */
    override suspend fun keepAccess(refs: List<String>) {
        val files = singleFiles(refs)
        // The system keeps a limited number and would forget folders for more of these.
        if (files.size > MAX_SINGLE_FILES) return
        for (uri in files) runCatching { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    override suspend fun releaseAccess(refs: List<String>) {
        for (uri in singleFiles(refs)) {
            runCatching { resolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
    }

    private fun singleFiles(refs: List<String>) =
        refs.filter { it.startsWith("content://") }.map(Uri::parse).filter { !DocumentsContract.isTreeUri(it) }

    override suspend fun stat(itemRef: String): FileStamp? = storage {
        val cursor = try {
            resolver.query(Uri.parse(itemRef), arrayOf(Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED), null, null, null)
        } catch (e: SecurityException) {
            throw e
        } catch (_: IllegalArgumentException) {
            // How the system's own provider says that a file does not exist.
            null
        } catch (_: FileNotFoundException) {
            null
        }
        cursor?.use {
            if (!it.moveToFirst()) null
            else FileStamp(if (it.isNull(0)) null else it.getLong(0), if (it.isNull(1)) 0L else it.getLong(1))
        }
    }

    override suspend fun child(folderRef: String, name: String): String? = storage {
        list(folderRef)[name]?.let { DocumentsContract.buildDocumentUriUsingTree(Uri.parse(folderRef), it).toString() }
    }

    override suspend fun subfolder(folderRef: String, name: String): String? =
        child(folderRef, name)?.takeIf { ref -> storage { fieldOf(ref, Document.COLUMN_MIME_TYPE) } == Document.MIME_TYPE_DIR }

    override suspend fun createFolder(folderRef: String, name: String): String = storage {
        val created = DocumentsContract.createDocument(resolver, Uri.parse(folderRef), Document.MIME_TYPE_DIR, name)
            ?: throw IOException("the folder does not take new folders")
        if (nameOf(created.toString()) != name) {
            // The system made one with another name, because this one is taken or not allowed.
            removeEmptyFolder(created.toString(), folderRef)
            throw IOException("a folder cannot be named \"$name\" here")
        }
        created.toString()
    }

    /** Android deletes folders with all that is in them, so it is only asked to when there is nothing. */
    override suspend fun removeEmptyFolder(ref: String, parentRef: String) = storage {
        if (list(ref).isEmpty()) DocumentsContract.deleteDocument(resolver, Uri.parse(ref))
        Unit
    }

    /** Within a volume the system only changes the folder a file is in, so that even large videos move at once. */
    override suspend fun moveDirectly(itemRef: String, itemFolderRef: String, folderRef: String, newName: String): String? = storage {
        val volume = volumeOf(itemRef)
        if (volume == null || volume != volumeOf(folderRef) || volume != volumeOf(itemFolderRef)) return@storage null
        val name = nameOf(itemRef) ?: return@storage null
        if (DocumentsContract.getDocumentId(Uri.parse(itemFolderRef)) == DocumentsContract.getDocumentId(Uri.parse(folderRef))) {
            return@storage renames.rename(itemRef, newName).getOrThrow()
        }
        // It arrives under its old name, which must be free there as well.
        val moved = relocate(itemRef, itemFolderRef, folderRef) ?: return@storage null
        if (name == newName) return@storage moved
        renames.rename(moved, newName).getOrElse { e ->
            relocate(moved, folderRef, itemFolderRef)
            throw e
        }
    }

    /** Null when it did not work, which leaves the file where it is. */
    private fun relocate(itemRef: String, fromRef: String, toRef: String): String? = try {
        DocumentsContract.moveDocument(resolver, Uri.parse(itemRef), Uri.parse(fromRef), Uri.parse(toRef))?.let {
            DocumentsContract.buildDocumentUriUsingTree(Uri.parse(toRef), DocumentsContract.getDocumentId(it)).toString()
        }
    } catch (_: Exception) {
        null
    }

    private fun volumeOf(ref: String): String? {
        val uri = Uri.parse(ref)
        if (uri.authority != "com.android.externalstorage.documents" || !DocumentsContract.isTreeUri(uri)) return null
        return DocumentsContract.getDocumentId(uri).substringBefore(':', "").ifEmpty { null }
    }

    private fun nameOf(ref: String): String? = fieldOf(ref, Document.COLUMN_DISPLAY_NAME)

    private fun fieldOf(ref: String, column: String): String? =
        resolver.query(Uri.parse(ref), arrayOf(column), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }

    override suspend fun createPart(folderRef: String, name: String): String = storage {
        val created = DocumentsContract.createDocument(resolver, Uri.parse(folderRef), "application/octet-stream", name)?.toString()
            ?: throw IOException("the folder does not take new files")
        // Some versions add an extension of their own.
        if (nameOf(created) == name) created else renames.rename(created, name).getOrThrow()
    }

    override suspend fun openWriter(itemRef: String, partRef: String, offset: Long): PartWriter = storage {
        val from = open(itemRef)
        try {
            if (offset > 0) {
                if (from.size < 0) throw NotResumableException()
                from.stream.channel.position(offset)
            }
            val part = Uri.parse(partRef)
            val seekable = try {
                resolver.openFileDescriptor(part, "rw")
            } catch (_: Exception) {
                null
            }
            // Folders in the cloud take a file in one go or not at all.
            if (seekable == null && offset > 0) throw NotResumableException()
            val to = seekable ?: resolver.openFileDescriptor(part, "wt") ?: throw IOException("the copy cannot be written")
            val out = ParcelFileDescriptor.AutoCloseOutputStream(to)
            if (seekable != null) out.channel.truncate(offset).position(offset)
            object : PartWriter {
                private var buffer = ByteBuffer.allocate(0)

                override suspend fun copy(length: Int): Int = storage {
                    if (buffer.capacity() != length) buffer = ByteBuffer.allocate(length)
                    buffer.clear()
                    from.stream.channel.fill(buffer)
                    buffer.flip()
                    val count = buffer.remaining()
                    while (buffer.hasRemaining()) out.channel.write(buffer)
                    count
                }

                override suspend fun commit() = storage {
                    if (seekable != null) to.fileDescriptor.sync()
                }

                override suspend fun close() = storage {
                    from.stream.close()
                    out.close()
                }
            }
        } catch (e: Exception) {
            from.stream.close()
            throw e
        }
    }

    override suspend fun openComparison(firstRef: String, secondRef: String, offset: Long): Comparison = storage {
        val first = open(firstRef).stream
        val second = try {
            open(secondRef).stream
        } catch (e: Exception) {
            first.close()
            throw e
        }
        if (offset > 0) {
            first.channel.position(offset)
            second.channel.position(offset)
        }
        object : Comparison {
            private var a = ByteBuffer.allocate(0)
            private var b = a

            override suspend fun next(length: Int): Int = storage {
                if (a.capacity() != length) {
                    a = ByteBuffer.allocate(length)
                    b = ByteBuffer.allocate(length)
                }
                a.clear()
                b.clear()
                first.channel.fill(a)
                second.channel.fill(b)
                a.flip()
                b.flip()
                if (a == b) a.remaining() else -1
            }

            override suspend fun close() = storage {
                first.close()
                second.close()
            }
        }
    }

    /** Its size is negative for streams that can only be read from start to end. */
    private class Source(val stream: FileInputStream, val size: Long)

    private fun open(ref: String): Source {
        val descriptor = resolver.openFileDescriptor(Uri.parse(ref), "r") ?: throw IOException("the file cannot be read")
        return Source(ParcelFileDescriptor.AutoCloseInputStream(descriptor), descriptor.statSize)
    }

    override suspend fun publish(partRef: String, folderRef: String, newName: String): String =
        renames.rename(partRef, newName).getOrThrow()

    override suspend fun delete(itemRef: String, folderRef: String) = storage {
        if (!DocumentsContract.deleteDocument(resolver, Uri.parse(itemRef))) throw IOException("the file cannot be deleted")
    }

    /** The system's own errors often come without words. */
    private suspend fun <T> storage(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: NotResumableException) {
            throw e
        } catch (e: SecurityException) {
            throw IOException("Android does not allow access to it any more", e)
        } catch (e: Exception) {
            throw IOException(e.message ?: e::class.simpleName, e)
        }
    }

    private companion object {
        const val MAX_SINGLE_FILES = 60

        fun FileChannel.fill(buffer: ByteBuffer) {
            while (buffer.hasRemaining()) if (read(buffer) < 0) break
        }
    }
}
