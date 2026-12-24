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
    val exifDate: String? = null,
    val imageWidth: Int? = null,
    val imageHeight: Int? = null,
    val platformRef: String = id,
    val depth: Int = 0,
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

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class AppLanguage {
    SYSTEM,
    ENGLISH,
    CHINESE,
}
