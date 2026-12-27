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
    /** The folder with all those above it, as people read it. Set where refs are no readable paths. */
    val parentPath: String = parentRef,
    val author: String? = null,
    val shot: Shot? = null,
    /** Fingerprints of the contents by their token, once a rule has asked for them. */
    val hashes: Map<String, String> = emptyMap(),
) {
    /** The name of the folder [level] steps up: 1 is the one the item is in. Null above the last one that is known. */
    fun folderName(level: Int): String? {
        val folders = parentPath.split('/', '\\').filter { it.isNotEmpty() && !it.endsWith(':') }
        return folders.getOrNull(folders.size - level)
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
    /** Who wrote a document. */
    val author: String? = null,
    val shot: Shot? = null,
)

/** How a photo was taken, written so that it can be part of a name. */
@Serializable
data class Shot(
    val camera: String? = null,
    val lens: String? = null,
    val iso: String? = null,
    /** `f2.8` */
    val aperture: String? = null,
    /** `1-250s`, since a name cannot hold a slash. */
    val exposure: String? = null,
    /** `50mm` */
    val focalLength: String? = null,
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
    author = details.author,
    shot = details.shot,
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
