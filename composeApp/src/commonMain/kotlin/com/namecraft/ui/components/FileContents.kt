package com.namecraft.ui.components

import com.namecraft.engine.DetailsReader
import com.namecraft.model.FileDetails
import com.namecraft.model.FileItem
import com.namecraft.platform.Picture
import com.namecraft.platform.PlatformFileSystem
import com.namecraft.platform.SAMPLE_ROOT
import com.namecraft.platform.decodePicture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** What the viewer shows of a file. */
internal sealed interface FileContents {
    class Image(val picture: Picture) : FileContents
    class Text(val text: String, val isCut: Boolean) : FileContents
    /** A folder, or a kind of file that cannot be shown here. */
    data object Unknown : FileContents
    data object Empty : FileContents
    data object TooLarge : FileContents
    data object Unreadable : FileContents
    data object Sample : FileContents
}

internal class Looked(val contents: FileContents, val details: FileDetails?)

private const val PICTURE_BYTES = 48 * 1024 * 1024
private const val PICTURE_SIDE = 1200
private const val TEXT_BYTES = 16 * 1024

/** Reads as much of [item] as it takes to show it. Changes nothing and never fails. */
internal suspend fun PlatformFileSystem.look(item: FileItem): Looked = withContext(Dispatchers.Default) {
    val details = if (item.hasDetails || item.isDirectory || !DetailsReader.canRead(item.name)) null else readable { readDetails(item) }
    ensureActive()
    Looked(readable { contentsOf(item) } ?: FileContents.Unreadable, details)
}

private suspend fun <T> readable(read: suspend () -> T): T? = try {
    read()
} catch (e: CancellationException) {
    throw e
} catch (_: Throwable) {
    // Locked, gone or damaged.
    null
}

private suspend fun PlatformFileSystem.contentsOf(item: FileItem): FileContents {
    if (item.isDirectory) return FileContents.Unknown
    if (info.isDemoSandbox && item.platformRef.startsWith("$SAMPLE_ROOT/")) return FileContents.Sample
    if (item.sizeBytes == 0L) return FileContents.Empty
    val isPicture = FileKind.of(item) == FileKind.IMAGE && !item.name.endsWith(".svg", ignoreCase = true)
    if (isPicture) {
        if (item.sizeBytes > PICTURE_BYTES) return FileContents.TooLarge
        val bytes = readStart(item, PICTURE_BYTES) ?: return FileContents.Unreadable
        return decodePicture(bytes, PICTURE_SIDE)?.let { FileContents.Image(it) } ?: FileContents.Unknown
    }
    when (FileKind.of(item)) {
        FileKind.VIDEO, FileKind.AUDIO, FileKind.PDF, FileKind.ARCHIVE -> return FileContents.Unknown
        else -> {}
    }
    val bytes = readStart(item, TEXT_BYTES) ?: return FileContents.Unreadable
    val isCut = bytes.size < item.sizeBytes
    return decodeText(bytes, isCut)?.let { FileContents.Text(it, isCut) } ?: FileContents.Unknown
}

/** Null when [bytes] are no text. The end of a text that [isCut] may be in the middle of a character. */
internal fun decodeText(bytes: ByteArray, isCut: Boolean): String? {
    fun at(index: Int) = bytes.getOrNull(index)?.toInt()?.and(0xFF)
    val text = when {
        at(0) == 0xFF && at(1) == 0xFE -> utf16(bytes, low = 0)
        at(0) == 0xFE && at(1) == 0xFF -> utf16(bytes, low = 1)
        else -> {
            val start = if (at(0) == 0xEF && at(1) == 0xBB && at(2) == 0xBF) 3 else 0
            (0..if (isCut) 3 else 0).firstNotNullOfOrNull { missing ->
                try {
                    bytes.decodeToString(start, maxOf(start, bytes.size - missing), throwOnInvalidSequence = true)
                } catch (_: CharacterCodingException) {
                    null
                }
            }
        }
    } ?: return null
    if (text.any { it < ' ' && it !in "\n\r\t\u000C\u001B" }) return null
    return text.replace("\r\n", "\n").replace('\r', '\n').replace("\t", "    ")
}

private fun utf16(bytes: ByteArray, low: Int): String = buildString {
    for (i in 2 until bytes.size - 1 step 2) {
        append((((bytes[i + 1 - low].toInt() and 0xFF) shl 8) or (bytes[i + low].toInt() and 0xFF)).toChar())
    }
}
