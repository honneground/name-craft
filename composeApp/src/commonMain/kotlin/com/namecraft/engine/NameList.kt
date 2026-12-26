package com.namecraft.engine

import com.namecraft.model.FileItem
import com.namecraft.model.splitName

/** New names by item id, and how much of the text could be used. */
data class NameListMatch(val names: Map<String, String>, val lineCount: Int, val isPairs: Boolean)

/** Reads new names from pasted text: one per line, or the old and the new name side by side. */
object NameList {
    fun match(text: String, items: List<FileItem>, keepExtensions: Boolean): NameListMatch {
        val lines = text.lineSequence().map { it.trimEnd('\r') }.toList().dropLastWhile { it.isBlank() }
        val rows = pairsOf(lines, items)
        val names = LinkedHashMap<String, String>()
        fun put(item: FileItem, name: String) {
            val clean = name.trim()
            if (clean.isNotEmpty()) names[item.id] = if (keepExtensions) withExtensionOf(item, clean) else clean
        }
        if (rows != null) {
            val waiting = items.groupBy { it.name }.mapValues { it.value.toMutableList() }
            for ((old, new) in rows) waiting[old.trim()]?.removeFirstOrNull()?.let { put(it, new) }
        } else {
            // An empty line leaves its item as it is, so the rest stays in step.
            items.zip(lines).forEach { (item, line) -> put(item, unquote(line)) }
        }
        return NameListMatch(names, lines.count { it.isNotBlank() }, rows != null)
    }

    private fun withExtensionOf(item: FileItem, name: String): String {
        val extension = splitName(item.name, item.isDirectory).second
        return if (extension.isEmpty() || name.endsWith(".$extension", ignoreCase = true)) name else "$name.$extension"
    }

    /** Two columns only count as such when the first one holds names from the list. */
    private fun pairsOf(lines: List<String>, items: List<FileItem>): List<Pair<String, String>>? {
        val known = items.mapTo(HashSet()) { it.name }
        for (separator in listOf('\t', ';', ',')) {
            val rows = lines.map { columns(it, separator) }.filter { it.size >= 2 }.map { it[0] to it[1] }
            if (rows.any { it.first.trim() in known }) return rows
        }
        return null
    }

    private fun unquote(line: String): String = columns(line, '\u0000').firstOrNull() ?: line

    /** Splits a line the way spreadsheets write it: quotes protect separators, doubled quotes are quotes. */
    private fun columns(line: String, separator: Char): List<String> {
        val out = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                quoted && ch == '"' && line.getOrNull(i + 1) == '"' -> {
                    field.append('"')
                    i++
                }
                quoted && ch == '"' -> quoted = false
                !quoted && ch == '"' && field.isEmpty() -> quoted = true
                !quoted && ch == separator -> {
                    out += field.toString()
                    field.clear()
                }
                else -> field.append(ch)
            }
            i++
        }
        return out + field.toString()
    }
}
