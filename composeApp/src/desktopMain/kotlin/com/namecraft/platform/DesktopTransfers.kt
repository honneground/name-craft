package com.namecraft.platform

import com.namecraft.engine.Comparison
import com.namecraft.engine.FileStamp
import com.namecraft.engine.PartWriter
import com.namecraft.engine.TransferOperations
import com.namecraft.model.Destination
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributeView
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.DosFileAttributeView
import java.nio.file.attribute.PosixFileAttributeView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DesktopTransfers(private val chooseFolder: suspend () -> Path?) : TransferOperations {
    override suspend fun pickDestination(): Destination? {
        val folder = chooseFolder()?.toAbsolutePath()?.normalize() ?: return null
        val taken = namesIn(folder.toString()) ?: throw IOException("This folder cannot be read")
        return Destination(folder.toString(), folder.fileName?.toString() ?: folder.toString(), taken)
    }

    override suspend fun namesIn(ref: String): Set<String>? = withContext(Dispatchers.IO) {
        try {
            Files.list(Paths.get(ref)).use { stream -> stream.toList().mapTo(HashSet()) { it.fileName.toString() } }
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun stat(itemRef: String): FileStamp? = disk(itemRef) {
        try {
            var attributes = Files.readAttributes(it, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            // Of a link, the contents are what is copied and compared.
            if (attributes.isSymbolicLink) attributes = runCatching { Files.readAttributes(it, BasicFileAttributes::class.java) }.getOrDefault(attributes)
            FileStamp(attributes.size(), attributes.lastModifiedTime().toMillis())
        } catch (_: NoSuchFileException) {
            null
        }
    }

    override suspend fun child(folderRef: String, name: String): String? = disk(folderRef) {
        plainChild(it.normalize(), name).takeIf { child -> Files.exists(child, LinkOption.NOFOLLOW_LINKS) }?.toString()
    }

    override suspend fun subfolder(folderRef: String, name: String): String? = disk(folderRef) {
        plainChild(it.normalize(), name).takeIf { child -> Files.isDirectory(child) }?.toString()
    }

    override suspend fun createFolder(folderRef: String, name: String): String = disk(name) {
        val folder = Files.createDirectory(plainChild(Paths.get(folderRef).normalize(), name))
        syncFolder(folder.parent)
        folder.toString()
    }

    override suspend fun removeEmptyFolder(ref: String, parentRef: String) = disk(ref) {
        // The system itself refuses when anything is in it.
        if (Files.isDirectory(it, LinkOption.NOFOLLOW_LINKS)) Files.delete(it)
    }

    override suspend fun moveDirectly(itemRef: String, itemFolderRef: String, folderRef: String, newName: String): String? = disk(newName) {
        val source = Paths.get(itemRef)
        val target = plainChild(Paths.get(folderRef).normalize(), newName)
        if (Files.getFileStore(source) != Files.getFileStore(target.parent)) return@disk null
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) throw FileAlreadyExistsException(target.toString())
        try {
            // Without ATOMIC_MOVE, Java may quietly copy and delete, which is not safe to interrupt.
            // It would replace a file that appeared this very moment, except on Windows, where the
            // plain move is a single step within a drive.
            if (isWindows) Files.move(source, target) else Files.move(source, target, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: java.nio.file.AtomicMoveNotSupportedException) {
            return@disk null
        }
        syncFolder(target.parent)
        target.toString()
    }

    override suspend fun createPart(folderRef: String, name: String): String = disk(name) {
        Files.createFile(plainChild(Paths.get(folderRef).normalize(), name)).toString()
    }

    override suspend fun openWriter(itemRef: String, partRef: String, offset: Long): PartWriter = disk(itemRef) { source ->
        val from = FileChannel.open(source, StandardOpenOption.READ)
        try {
            from.position(offset)
            val to = FileChannel.open(Paths.get(partRef), StandardOpenOption.WRITE)
            to.truncate(offset).position(offset)
            Writer(from, to)
        } catch (e: IOException) {
            from.close()
            throw e
        }
    }

    private class Writer(private val from: FileChannel, private val to: FileChannel) : PartWriter {
        private var buffer = ByteBuffer.allocateDirect(0)

        override suspend fun copy(length: Int): Int = withContext(Dispatchers.IO) {
            if (buffer.capacity() != length) buffer = ByteBuffer.allocateDirect(length)
            buffer.clear()
            from.fill(buffer)
            buffer.flip()
            val count = buffer.remaining()
            while (buffer.hasRemaining()) to.write(buffer)
            count
        }

        override suspend fun commit() = withContext(Dispatchers.IO) { to.force(true) }

        override suspend fun close() {
            from.close()
            to.close()
        }
    }

    override suspend fun seal(itemRef: String, partRef: String) = disk(partRef) { part ->
        val source = Paths.get(itemRef)
        val basic = Files.readAttributes(source, BasicFileAttributes::class.java)
        // Drives differ in what they can hold. None of this is worth giving up a good copy.
        runCatching {
            val from = Files.getFileAttributeView(source, PosixFileAttributeView::class.java)?.readAttributes()
            if (from != null) Files.getFileAttributeView(part, PosixFileAttributeView::class.java)?.setPermissions(from.permissions())
        }
        runCatching {
            Files.getFileAttributeView(part, BasicFileAttributeView::class.java)
                .setTimes(basic.lastModifiedTime(), null, basic.creationTime())
        }
        if (isWindows) runCatching {
            val from = Files.getFileAttributeView(source, DosFileAttributeView::class.java).readAttributes()
            val view = Files.getFileAttributeView(part, DosFileAttributeView::class.java)
            view.setHidden(from.isHidden)
            view.setReadOnly(from.isReadOnly)
        }
        Unit
    }

    override suspend fun openComparison(firstRef: String, secondRef: String, offset: Long): Comparison = disk(firstRef) {
        val first = FileChannel.open(it, StandardOpenOption.READ)
        val second = try {
            FileChannel.open(Paths.get(secondRef), StandardOpenOption.READ)
        } catch (e: IOException) {
            first.close()
            throw e
        }
        first.position(offset)
        second.position(offset)
        object : Comparison {
            private var a = ByteBuffer.allocateDirect(0)
            private var b = a

            override suspend fun next(length: Int): Int = withContext(Dispatchers.IO) {
                if (a.capacity() != length) {
                    a = ByteBuffer.allocateDirect(length)
                    b = ByteBuffer.allocateDirect(length)
                }
                a.clear()
                b.clear()
                first.fill(a)
                second.fill(b)
                a.flip()
                b.flip()
                if (a == b) a.remaining() else -1
            }

            override suspend fun close() {
                first.close()
                second.close()
            }
        }
    }

    override suspend fun publish(partRef: String, folderRef: String, newName: String): String = disk(newName) {
        val target = plainChild(Paths.get(folderRef).normalize(), newName)
        moveWithoutReplacing(Paths.get(partRef), target)
        // The original may go next, so the new name has to be on the disk by then.
        syncFolder(target.parent)
        target.toString()
    }

    override suspend fun delete(itemRef: String, folderRef: String) = disk(itemRef) { deleteEvenIfReadOnly(it) }

    /** Windows neither allows nor needs this. */
    private fun syncFolder(folder: Path) {
        if (!isWindows) runCatching { FileChannel.open(folder, StandardOpenOption.READ).use { it.force(true) } }
    }

    /** [ref] is a path or just a name, whatever an error is about. */
    private suspend fun <T> disk(ref: String, block: (Path) -> T): T = withContext(Dispatchers.IO) {
        try {
            block(Paths.get(ref))
        } catch (e: Exception) {
            throw IOException(describeFileError(e, ref.substringAfterLast(java.io.File.separatorChar)), e)
        }
    }

    private companion object {
        fun FileChannel.fill(buffer: ByteBuffer) {
            while (buffer.hasRemaining()) if (read(buffer) < 0) break
        }
    }
}
