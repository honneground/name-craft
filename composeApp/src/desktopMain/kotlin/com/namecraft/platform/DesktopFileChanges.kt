package com.namecraft.platform

import com.namecraft.engine.ByteSource
import com.namecraft.engine.FileChangeOperations
import com.namecraft.model.Destination
import com.namecraft.model.FileState
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributeView
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.DosFileAttributeView
import java.nio.file.attribute.FileTime
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermission
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val isWindows = System.getProperty("os.name").orEmpty().startsWith("Windows")

/** Reads an open file in pieces. */
internal class PathByteSource(private val file: RandomAccessFile) : ByteSource {
    override val size: Long = file.length()

    override suspend fun read(offset: Long, length: Int): ByteArray {
        file.seek(offset)
        val buffer = ByteArray(minOf(length.toLong(), size - offset).coerceAtLeast(0).toInt())
        var filled = 0
        while (filled < buffer.size) {
            val count = file.read(buffer, filled, buffer.size - filled)
            if (count < 0) break
            filled += count
        }
        return if (filled == buffer.size) buffer else buffer.copyOf(filled)
    }
}

class DesktopFileChanges(private val chooseFolder: suspend () -> Path?) : FileChangeOperations {
    override val canChangeWindowsAttributes = isWindows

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

    override suspend fun copy(itemRef: String, folderRef: String, newName: String) = into(folderRef, newName) { target ->
        copyWithoutReplacing(Paths.get(itemRef), target)
    }

    override suspend fun move(itemRef: String, folderRef: String, newName: String) = into(folderRef, newName) { target ->
        val source = Paths.get(itemRef)
        if (Files.getFileStore(source) == Files.getFileStore(target.parent)) {
            moveWithoutReplacing(source, target)
        } else {
            // Another drive: the original goes only once the copy is complete.
            copyWithoutReplacing(source, target)
            try {
                deleteEvenIfReadOnly(source)
            } catch (e: IOException) {
                deleteEvenIfReadOnly(target)
                throw e
            }
        }
    }

    private suspend fun into(folderRef: String, newName: String, transfer: (Path) -> Unit): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val target = plainChild(Paths.get(folderRef).normalize(), newName)
            transfer(target)
            target.toString()
        }.recoverCatching { throw IOException(describeFileError(it, newName), it) }
    }

    /** Appears under its final name only when it is complete. */
    private fun copyWithoutReplacing(source: Path, target: Path) {
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) throw java.nio.file.FileAlreadyExistsException(target.toString())
        val partial = target.resolveSibling("__nc_copy_${UUID.randomUUID()}")
        try {
            Files.copy(source, partial, StandardCopyOption.COPY_ATTRIBUTES, LinkOption.NOFOLLOW_LINKS)
            if (Files.size(partial) != Files.size(source)) throw IOException("the copy is not complete")
            moveWithoutReplacing(partial, target)
        } catch (e: Throwable) {
            runCatching { if (Files.exists(partial, LinkOption.NOFOLLOW_LINKS)) deleteEvenIfReadOnly(partial) }
            throw e
        }
    }

    private fun deleteEvenIfReadOnly(path: Path) {
        try {
            Files.delete(path)
        } catch (e: java.nio.file.AccessDeniedException) {
            val dos = Files.getFileAttributeView(path, DosFileAttributeView::class.java, LinkOption.NOFOLLOW_LINKS)
            if (dos == null || !dos.readAttributes().isReadOnly) throw e
            dos.setReadOnly(false)
            try {
                Files.delete(path)
            } catch (e: IOException) {
                dos.setReadOnly(true)
                throw e
            }
        }
    }

    override suspend fun read(itemRef: String): FileState? = withContext(Dispatchers.IO) {
        try {
            val path = Paths.get(itemRef)
            val basic = Files.readAttributes(path, BasicFileAttributes::class.java)
            FileState(
                modifiedMillis = basic.lastModifiedTime().toMillis(),
                createdMillis = basic.creationTime().toMillis(),
                readOnly = isReadOnly(path),
                hidden = isWindows && dosView(path).readAttributes().isHidden,
            )
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun write(itemRef: String, state: FileState): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val path = Paths.get(itemRef)
            val now = read(itemRef) ?: throw IOException("the item no longer exists")
            if (now.modifiedMillis != state.modifiedMillis || (isWindows && now.createdMillis != state.createdMillis)) {
                val created = if (isWindows) FileTime.fromMillis(state.createdMillis) else null
                Files.getFileAttributeView(path, BasicFileAttributeView::class.java)
                    .setTimes(FileTime.fromMillis(state.modifiedMillis), null, created)
            }
            if (isWindows) {
                val view = dosView(path)
                if (now.hidden != state.hidden) view.setHidden(state.hidden)
                if (now.readOnly != state.readOnly) view.setReadOnly(state.readOnly)
            } else if (now.readOnly != state.readOnly) {
                val view = Files.getFileAttributeView(path, PosixFileAttributeView::class.java)
                    ?: throw IOException("this drive has no read-only files")
                val permissions = view.readAttributes().permissions().toMutableSet()
                if (state.readOnly) permissions.removeAll(writers) else permissions += PosixFilePermission.OWNER_WRITE
                view.setPermissions(permissions)
            }
        }.recoverCatching { throw IOException(describeFileError(it, Paths.get(itemRef).fileName.toString()), it) }
    }

    private fun dosView(path: Path) = Files.getFileAttributeView(path, DosFileAttributeView::class.java)

    internal companion object {
        private val writers = setOf(PosixFilePermission.OWNER_WRITE, PosixFilePermission.GROUP_WRITE, PosixFilePermission.OTHERS_WRITE)

        fun isReadOnly(path: Path): Boolean = try {
            if (isWindows) Files.getFileAttributeView(path, DosFileAttributeView::class.java).readAttributes().isReadOnly
            else writers.none { it in Files.getPosixFilePermissions(path) }
        } catch (_: Exception) {
            false
        }
    }
}
