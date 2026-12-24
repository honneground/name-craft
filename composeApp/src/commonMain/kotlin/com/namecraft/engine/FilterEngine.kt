package com.namecraft.engine

import com.namecraft.model.FileItem
import com.namecraft.model.RenameTarget
import com.namecraft.model.splitName

object FilterEngine {
    /**
     * Filters [items] by hidden status, target kind, and [query].
     *
     * Supported query formats:
     * - Plain substring (case-insensitive): `vacation`
     * - Wildcard (`*` and `?`): `IMG_*.jpg`
     * - Comma-separated extensions: `.jpg, .png` or `jpg, png` when prefixed with dot
     */
    fun filter(
        items: List<FileItem>,
        includeHidden: Boolean,
        target: RenameTarget,
        query: String,
    ): List<FileItem> {
        val trimmed = query.trim()
        val matcher = if (trimmed.isEmpty()) null else buildMatcher(trimmed)

        return items.filter { item ->
            if (!includeHidden && item.isHidden) return@filter false
            when (target) {
                RenameTarget.FILES_ONLY -> if (item.isDirectory) return@filter false
                RenameTarget.FOLDERS_ONLY -> if (!item.isDirectory) return@filter false
                RenameTarget.BOTH -> Unit
            }
            matcher?.invoke(item) ?: true
        }
    }

    private fun buildMatcher(query: String): (FileItem) -> Boolean {
        val parts = query.split(',', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (parts.size > 1 || (parts.size == 1 && parts[0].startsWith('.') && !parts[0].contains('*') && !parts[0].contains('?'))) {
            val allExtensions = parts.all { it.startsWith('.') && !it.contains('*') && !it.contains('?') }
            if (allExtensions) {
                val allowed = parts.map { it.removePrefix(".").lowercase() }.toSet()
                return { item ->
                    if (item.isDirectory) false
                    else {
                        val (_, ext) = splitName(item.name, false)
                        ext.lowercase() in allowed
                    }
                }
            }
        }

        val regexes = parts.map { part ->
            if (part.contains('*') || part.contains('?')) {
                wildcardToRegex(part) to true
            } else {
                null to false
            }
        }

        return { item ->
            val name = item.name
            parts.indices.any { i ->
                val (regex, isWildcard) = regexes[i]
                if (isWildcard && regex != null) {
                    regex.matches(name)
                } else {
                    name.contains(parts[i], ignoreCase = true)
                }
            }
        }
    }

    private fun wildcardToRegex(pattern: String): Regex {
        val sb = StringBuilder("^")
        for (ch in pattern) {
            when (ch) {
                '*' -> sb.append(".*")
                '?' -> sb.append('.')
                '.', '^', '$', '+', '{', '}', '[', ']', '\\', '|', '(', ')' -> {
                    sb.append('\\').append(ch)
                }
                else -> sb.append(ch)
            }
        }
        sb.append('$')
        return Regex(sb.toString(), RegexOption.IGNORE_CASE)
    }
}
