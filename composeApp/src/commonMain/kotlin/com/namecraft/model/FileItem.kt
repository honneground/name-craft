package com.namecraft.model

import kotlinx.serialization.Serializable

@Serializable
data class FileItem(
    val id: String,
    val name: String,
    val parentRef: String,
    val relativeParentPath: String = "",
    val isDirectory: Boolean = false,
    val isHidden: Boolean = false,
    val sizeBytes: Long = 0L,
    val lastModifiedMillis: Long = 0L,
    val createdMillis: Long = 0L,
    /** When a photo or video was taken, in local time: `2026-07-04T10:15:00`, or only the day. */
    val exifDate: String? = null,
    val imageWidth: Int? = null,
    val imageHeight: Int? = null,
    val platformRef: String = id,
    val depth: Int = 0,
    val artist: String? = null,
    val title: String? = null,
    val album: String? = null,
    val track: Int? = null,
    val year: String? = null,
    val isReadOnly: Boolean = false,
    /** True once the details above were looked for, found or not. */
    val hasDetails: Boolean = false,
) {
    val parentName: String
        get() {
            val cleaned = relativeParentPath.trimEnd('/', '\\')
            if (cleaned.isNotEmpty()) {
                val sep = maxOf(cleaned.lastIndexOf('/'), cleaned.lastIndexOf('\\'))
                return if (sep >= 0) cleaned.substring(sep + 1) else cleaned
            }
            val ref = parentRef.trimEnd('/', '\\')
            val sep = maxOf(ref.lastIndexOf('/'), ref.lastIndexOf('\\'))
            return if (sep >= 0) ref.substring(sep + 1) else ref
        }

    val relativeDisplayPath: String
        get() = if (relativeParentPath.isEmpty()) name else "$relativeParentPath/$name"
}

/** What is written inside a photo, video or song. Read only when a rule or the order needs it. */
data class FileDetails(
    val takenAt: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val artist: String? = null,
    val title: String? = null,
    val album: String? = null,
    val track: Int? = null,
    val year: String? = null,
)

fun FileItem.with(details: FileDetails) = copy(
    exifDate = details.takenAt,
    imageWidth = details.width,
    imageHeight = details.height,
    artist = details.artist,
    title = details.title,
    album = details.album,
    track = details.track,
    year = details.year,
    hasDetails = true,
)

/**
 * Splits a file or directory name into `(stem, extensionWithoutDot)`.
 * Directories and leading-dot dotfiles without a secondary dot (e.g. `.gitignore`)
 * return an empty extension so rules operate on the full visible name.
 */
fun splitName(name: String, isDirectory: Boolean): Pair<String, String> {
    if (isDirectory || name.isEmpty()) return name to ""
    val dotIndex = name.lastIndexOf('.')
    return if (dotIndex <= 0 || dotIndex == name.lastIndex) {
        name to ""
    } else {
        name.substring(0, dotIndex) to name.substring(dotIndex + 1)
    }
}

fun joinName(stem: String, extension: String): String {
    return if (extension.isEmpty()) stem else "$stem.$extension"
}

enum class RenameTarget {
    FILES_ONLY,
    FOLDERS_ONLY,
    BOTH,
}

enum class EditorMode {
    SIMPLE,
    ADVANCED,
}
