package com.namecraft.engine

/** Finds the title, the author and the date of a PDF file. Only what is not encrypted can be read. */
internal class PdfDetails(private val bytes: Window, private val found: Found) {
    /** Where an object is: its place in the file, or the packed object it is in and its number there. */
    private class Place(val offset: Long, val container: Int = 0)

    private val places = HashMap<Int, Place>()

    suspend fun read() {
        val tail = bytes.take(maxOf(0, bytes.size - TAIL), TAIL).latin()
        var table = tail.substringAfterLast("startxref", "").trim().takeWhile { it in '0'..'9' }.toLongOrNull()
        var info: Int? = null
        var isLocked = false
        val seen = HashSet<Long>()
        // A file that was changed has one table for each change, the newest first.
        while (table != null && seen.add(table) && seen.size < 50) {
            val trailer = if (bytes.take(table, 4).latin() == "xref") plainTable(table) else packedTable(table)
            trailer ?: break
            if (info == null) info = INFO.find(trailer)?.groupValues?.get(1)?.toIntOrNull()
            if ("/Encrypt" in trailer) isLocked = true
            table = PREVIOUS.find(trailer)?.groupValues?.get(1)?.toLongOrNull()
        }
        if (isLocked) return
        val text = info?.let { contentOf(it) } ?: return
        found.title = stringAt(text, "/Title")
        found.author = stringAt(text, "/Author")
        found.takenAt = stringAt(text, "/CreationDate")?.removePrefix("D:")?.let { date ->
            val digits = date.takeWhile { it in '0'..'9' }.padEnd(14, '0').take(14)
            DetailsReader.normalizeDate(
                "${digits.take(4)}-${digits.substring(4, 6)}-${digits.substring(6, 8)} " +
                    "${digits.substring(8, 10)}:${digits.substring(10, 12)}:${digits.substring(12, 14)}",
            )
        }
    }

    private fun ByteArray.latin() = text(0, size)

    /** The readable kind of table. Returns what follows it, which names the object with the details. */
    private suspend fun plainTable(start: Long): String? {
        var at = start + 4
        repeat(10_000) {
            val head = bytes.take(at, 64).latin()
            val begin = head.length - head.trimStart().length
            if (head.startsWith("trailer", begin)) return bytes.take(at + begin, DICTIONARY).latin().substringBefore("startxref")
            val match = SECTION.find(head, begin)?.takeIf { it.range.first == begin } ?: return null
            val first = match.groupValues[1].toIntOrNull() ?: return null
            val count = match.groupValues[2].toIntOrNull()?.takeIf { it <= MAX_OBJECTS } ?: return null
            at += match.range.last + 1
            // Every line has 20 characters.
            for (from in 0 until count step LINES) {
                val lines = bytes.take(at + from * 20L, minOf(LINES, count - from) * 20)
                for (n in 0 until lines.size / 20) {
                    if (lines.at(n * 20 + 17) != 'n'.code) continue
                    lines.text(n * 20, 10).toLongOrNull()?.let { places.getOrPut(first + from + n) { Place(it) } }
                }
            }
            at += count * 20L
        }
        return null
    }

    /** The packed kind of table, which newer files have. */
    private suspend fun packedTable(start: Long): String? {
        val (dictionary, data) = streamAt(start) ?: return null
        val widths = numbersAt(dictionary, "/W")
        if (widths.size < 3 || widths.any { it !in 0..8 }) return null
        val sections = numbersAt(dictionary, "/Index").ifEmpty { listOf(0, Int.MAX_VALUE) }
        val length = widths.sum()
        if (length == 0) return null
        var at = 0
        for ((first, count) in sections.chunked(2).filter { it.size == 2 }) {
            for (n in 0 until count) {
                if (at + length > data.size) return dictionary
                var from = at
                val fields = widths.take(3).map { width -> (0 until width).fold(0L) { sum, _ -> (sum shl 8) or data.at(from++).toLong() } }
                at += length
                when (if (widths[0] == 0) 1L else fields[0]) {
                    1L -> places.getOrPut(first + n) { Place(fields[1]) }
                    2L -> places.getOrPut(first + n) { Place(fields[2], container = fields[1].toInt()) }
                }
            }
        }
        return dictionary
    }

    private suspend fun contentOf(id: Int): String? {
        val place = places[id] ?: return null
        if (place.container == 0) {
            val text = bytes.take(place.offset, DICTIONARY).latin()
            return text.substringAfter("obj", "").substringBefore("endobj")
        }
        val container = places[place.container]?.takeIf { it.container == 0 } ?: return null
        val (dictionary, data) = streamAt(container.offset) ?: return null
        val first = numberAt(dictionary, "/First") ?: return null
        val offsets = data.text(0, first).trim().split(SPACE).mapNotNull { it.toIntOrNull() }.chunked(2).filter { it.size == 2 }
        val at = offsets.indexOfFirst { it[0] == id }.takeIf { it >= 0 } ?: return null
        val from = first + offsets[at][1]
        val to = offsets.getOrNull(at + 1)?.let { first + it[1] } ?: data.size
        return data.text(from, to - from)
    }

    private suspend fun streamAt(offset: Long): Pair<String, ByteArray>? {
        val head = bytes.take(offset, DICTIONARY).latin()
        val end = head.indexOf("stream").takeIf { it >= 0 } ?: return null
        val dictionary = head.substring(0, end)
        val length = numberAt(dictionary, "/Length")?.takeIf { it in 1..MAX_STREAM } ?: return null
        var from = end + "stream".length
        if (head.getOrNull(from) == '\r') from++
        if (head.getOrNull(from) == '\n') from++
        // The length may be written elsewhere: "12 0 R".
        val real = if (REFERENCE.matchesAt(dictionary, dictionary.indexOf("/Length") + 7)) {
            places[length]?.takeIf { it.container == 0 }?.let { place ->
                bytes.take(place.offset, 64).latin().substringAfter("obj", "").trim().takeWhile { it in '0'..'9' }.toIntOrNull()
            }?.takeIf { it <= MAX_STREAM } ?: return null
        } else length
        val packed = bytes.take(offset + from, real)
        if ("/Filter" !in dictionary) return dictionary to packed
        if ("/FlateDecode" !in dictionary) return null
        val data = inflate(packed, MAX_STREAM) ?: return null
        val predictor = numberAt(dictionary, "/Predictor") ?: 1
        return dictionary to if (predictor < 10) data else unfiltered(data, numberAt(dictionary, "/Columns") ?: 1)
    }

    /** Each line only holds the difference to the one above, as in a PNG picture. */
    private fun unfiltered(data: ByteArray, columns: Int): ByteArray {
        if (columns !in 1..64) return ByteArray(0)
        val rows = data.size / (columns + 1)
        val out = ByteArray(rows * columns)
        for (row in 0 until rows) for (i in 0 until columns) {
            val value = data.at(row * (columns + 1) + 1 + i)
            val left = if (i == 0) 0 else out.at(row * columns + i - 1)
            val above = if (row == 0) 0 else out.at((row - 1) * columns + i)
            val corner = if (i == 0 || row == 0) 0 else out.at((row - 1) * columns + i - 1)
            val guess = when (data.at(row * (columns + 1))) {
                1 -> left
                2 -> above
                3 -> (left + above) / 2
                4 -> {
                    val p = left + above - corner
                    val (a, b, c) = listOf(left, above, corner).map { kotlin.math.abs(p - it) }
                    if (a <= b && a <= c) left else if (b <= c) above else corner
                }
                else -> 0
            }
            out[row * columns + i] = (value + guess).toByte()
        }
        return out
    }

    private fun numberAt(text: String, key: String): Int? =
        Regex(Regex.escape(key) + """\s+(\d+)|""" + Regex.escape(key) + """(\d+)""").find(text)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.toIntOrNull()

    private fun numbersAt(text: String, key: String): List<Int> =
        Regex(Regex.escape(key) + """\s*\[([\d\s]*)\]""").find(text)?.groupValues?.get(1)?.trim()?.split(SPACE)?.mapNotNull { it.toIntOrNull() } ?: emptyList()

    /** The text after [key]: `(Title)` or `<FEFF0041>`. */
    private fun stringAt(text: String, key: String): String? {
        var at = text.indexOf(key).takeIf { it >= 0 }?.plus(key.length) ?: return null
        while (at < text.length && text[at].isWhitespace()) at++
        val raw = StringBuilder()
        when (text.getOrNull(at)) {
            '<' -> {
                val digits = text.substring(at + 1).substringBefore('>').filterNot { it.isWhitespace() }
                for (pair in digits.chunked(2)) raw.append((pair.padEnd(2, '0').toIntOrNull(16) ?: return null).toChar())
            }
            '(' -> {
                var depth = 1
                at++
                while (at < text.length) {
                    val char = text[at++]
                    if (char == '\\') {
                        val next = text.getOrNull(at++) ?: break
                        when (next) {
                            'n', 'r', 't', 'b', 'f' -> raw.append(' ')
                            '\r' -> if (text.getOrNull(at) == '\n') at++
                            '\n' -> {}
                            in '0'..'7' -> {
                                var value = next - '0'
                                repeat(2) { if (text.getOrNull(at) in '0'..'7') value = value * 8 + (text[at++] - '0') }
                                raw.append((value and 0xFF).toChar())
                            }
                            else -> raw.append(next)
                        }
                        continue
                    }
                    if (char == '(') depth++
                    if (char == ')' && --depth == 0) break
                    raw.append(char)
                }
            }
            else -> return null
        }
        val data = ByteArray(raw.length) { raw[it].code.toByte() }
        return when {
            data.at(0) == 0xFE && data.at(1) == 0xFF -> buildString { for (i in 2 until data.size - 1 step 2) append(data.be16(i).toChar()) }
            data.at(0) == 0xEF && data.at(1) == 0xBB && data.at(2) == 0xBF -> data.utf8(3, data.size)
            else -> raw.toString()
        }.trim().ifEmpty { null }
    }

    private companion object {
        const val TAIL = 2_048
        const val DICTIONARY = 16 * 1024
        const val LINES = 1_000
        const val MAX_OBJECTS = 5_000_000
        const val MAX_STREAM = 4 * 1024 * 1024
        val SPACE = Regex("""\s+""")
        val SECTION = Regex("""(\d+)[ \t]+(\d+)[ \t]*(?:\r\n|\r|\n)""")
        val INFO = Regex("""/Info\s+(\d+)\s+\d+\s+R""")
        val PREVIOUS = Regex("""/Prev\s+(\d+)""")
        val REFERENCE = Regex("""\s*\d+\s+\d+\s+R""")
    }
}
