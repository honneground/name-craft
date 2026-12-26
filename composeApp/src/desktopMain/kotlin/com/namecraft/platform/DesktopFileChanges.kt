package com.namecraft.platform

import com.namecraft.engine.ByteSource
import com.namecraft.engine.FileChangeOperations
import com.namecraft.model.FileState
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.attribute.BasicFileAttributeView
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.DosFileAttributeView
import java.nio.file.attribute.FileTime
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermission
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

/** Works on read-only files too, which only Windows protects from this. */
internal fun deleteEvenIfReadOnly(path: Path) {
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

class DesktopFileChanges : FileChangeOperations {
    override val canChangeWindowsAttributes = isWindows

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
