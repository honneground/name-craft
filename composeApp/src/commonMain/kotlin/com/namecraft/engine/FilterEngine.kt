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
     * - Exclusion with an exclamation mark: `!draft` or `*.jpg, !IMG_*`
     * - Length of the name: `length>60`
     * - Regular expression, for the whole query: `/IMG_\\d+/` or `!/IMG_\\d+/`
     */
    fun filter(
        items: List<FileItem>,
        includeHidden: Boolean,
        target: RenameTarget,
        query: String,
    ): List<FileItem> {
        val trimmed = query.trim()
        if (isRegex(trimmed)) {
            val regex = regexOf(trimmed) ?: return emptyList()
            val isWanted = !trimmed.startsWith('!')
            return try {
                items.filter { it.isShown(includeHidden, target) && regex.containsMatchIn(BudgetedInput(it.name)) == isWanted }
            } catch (_: RegexTooComplexException) {
                emptyList()
            }
        }
        val (sized, others) = trimmed.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }.partition { lengthRegex.matches(it) }
        val lengths = sized.map(::lengthMatcher)
        val (unwanted, wanted) = others.partition { it.startsWith('!') }
        val matcher = if (wanted.isEmpty()) null else buildMatcher(wanted.joinToString(","))
        val excluding = unwanted.map { it.drop(1).trim() }.filter { it.isNotEmpty() }.map(::buildMatcher)

        return items.filter { item ->
            item.isShown(includeHidden, target) && lengths.all { it(item.name.length) } && (matcher?.invoke(item) ?: true) && excluding.none { it(item) }
        }
    }

    private fun FileItem.isShown(includeHidden: Boolean, target: RenameTarget) = (includeHidden || !isHidden) && when (target) {
        RenameTarget.FILES_ONLY -> !isDirectory
        RenameTarget.FOLDERS_ONLY -> isDirectory
        RenameTarget.BOTH -> true
    }

    // No name has a slash in it, so nothing else can begin like this.
    private fun isRegex(query: String) = query.startsWith("/") || query.startsWith("!/")

    private fun regexOf(query: String): Regex? = try {
        Regex(query.removePrefix("!").drop(1).removeSuffix("/"), RegexOption.IGNORE_CASE)
    } catch (_: Throwable) {
        null
    }

    /** Whether [query] is a regular expression that does not work, or not yet. */
    fun isBroken(query: String): Boolean = query.trim().let { isRegex(it) && regexOf(it) == null }

    private val lengthRegex = Regex("""length\s*(<=|>=|<|>|=)\s*(\d{1,5})""", RegexOption.IGNORE_CASE)

    private fun lengthMatcher(text: String): (Int) -> Boolean {
        val (sign, digits) = lengthRegex.matchEntire(text)!!.destructured
        val limit = digits.toInt()
        return when (sign) {
            "<" -> { length -> length < limit }
            "<=" -> { length -> length <= limit }
            ">" -> { length -> length > limit }
            ">=" -> { length -> length >= limit }
            else -> { length -> length == limit }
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
