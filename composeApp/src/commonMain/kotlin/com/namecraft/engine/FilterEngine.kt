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
                return { item ->
                    !item.isDirectory && parts.any { part ->
                        if (part == ".") splitName(item.name, false).second.isEmpty()
                        else item.name.endsWith(part, ignoreCase = true)
                    }
                }
            }
        }

        return { item ->
            parts.any { part ->
                if (part.contains('*') || part.contains('?')) matchesWildcard(item.name, part)
                else item.name.contains(part, ignoreCase = true)
            }
        }
    }

    /** Linear-space wildcard match; unlike a regex it cannot backtrack exponentially. */
    private fun matchesWildcard(name: String, pattern: String): Boolean {
        var n = 0
        var p = 0
        var star = -1
        var resume = 0
        while (n < name.length) {
            when {
                p < pattern.length && pattern[p] == '*' -> {
                    star = p++
                    resume = n
                }
                p < pattern.length && (pattern[p] == '?' || pattern[p].equals(name[n], ignoreCase = true)) -> {
                    p++
                    n++
                }
                star >= 0 -> {
                    p = star + 1
                    n = ++resume
                }
                else -> return false
            }
        }
        while (p < pattern.length && pattern[p] == '*') p++
        return p == pattern.length
    }
}
