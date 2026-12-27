package com.namecraft.engine

import com.namecraft.model.CharKind
import com.namecraft.model.PartMode
import com.namecraft.model.PartRule
import com.namecraft.model.ReplacePair
import com.namecraft.platform.decomposed

/** What the rules do to a piece of text, apart from any file. */
internal object TextTools {
    /** All pairs at once, so that swapping two words works. At each place the first pair that fits wins. */
    fun replace(input: String, pairs: List<ReplacePair>, caseSensitive: Boolean, everyMatch: Boolean): String {
        val waiting = pairs.filterTo(mutableListOf()) { it.find.isNotEmpty() }
        if (waiting.isEmpty()) return input
        return buildString(input.length) {
            var i = 0
            while (i < input.length) {
                val pair = waiting.firstOrNull { input.startsWith(it.find, i, ignoreCase = !caseSensitive) }
                if (pair == null) append(input[i++])
                else {
                    append(pair.replace)
                    i += pair.find.length
                    if (!everyMatch) waiting -= pair
                }
            }
        }
    }

    /** Without the characters of the given [kinds] and those in [chars]. */
    fun withoutChars(input: String, kinds: Set<CharKind>, chars: String, caseSensitive: Boolean): String = buildString(input.length) {
        input.forEachSymbol { symbol ->
            val isListed = chars.isNotEmpty() && chars.contains(symbol, ignoreCase = !caseSensitive)
            if (!isListed && kinds.none { symbol.isOf(it) }) append(symbol)
        }
    }

    /** Hands out emoji and other characters outside the first plane in one piece. */
    private inline fun String.forEachSymbol(action: (String) -> Unit) {
        var i = 0
        while (i < length) {
            val size = if (this[i].isHighSurrogate() && i + 1 < length && this[i + 1].isLowSurrogate()) 2 else 1
            action(substring(i, i + size))
            i += size
        }
    }

    private fun String.isOf(kind: CharKind): Boolean {
        val char = this[0]
        if (length == 2) {
            // The rarer Chinese characters are up there as well.
            val isLetter = char in '\uD840'..'\uD8BF'
            return when (kind) {
                CharKind.LETTERS -> isLetter
                CharKind.SYMBOLS -> !isLetter
                CharKind.NOT_ENGLISH -> true
                CharKind.DIGITS -> false
            }
        }
        // They only change or join the emoji next to them.
        val joinsEmoji = char == '\u200D' || char in '\uFE00'..'\uFE0F'
        val isMark = !joinsEmoji && char.category in MARKS
        return when (kind) {
            CharKind.DIGITS -> char.isDigit()
            CharKind.LETTERS -> char.isLetter() || isMark
            CharKind.SYMBOLS -> joinsEmoji || !(char.isLetterOrDigit() || char.isWhitespace() || isMark)
            CharKind.NOT_ENGLISH -> char > '\u007F'
        }
    }

    private val MARKS = setOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK)

    /** What is left when everything before or after [text] goes; all of it when [text] is not there. */
    fun crop(input: String, text: String, before: Boolean, removesText: Boolean, fromEnd: Boolean, caseSensitive: Boolean): String {
        if (text.isEmpty()) return input
        val at = if (fromEnd) input.lastIndexOf(text, ignoreCase = !caseSensitive) else input.indexOf(text, ignoreCase = !caseSensitive)
        if (at < 0) return input
        return if (before) input.substring(if (removesText) at + text.length else at)
        else input.substring(0, if (removesText) at else at + text.length)
    }

    private val latin = setOf('\u00C0'..'\u024F', '\u1E00'..'\u1EFF')

    /** Letters that are not made of a plain one and a mark. */
    private val plainLetters = mapOf(
        'ß' to "ss", 'ẞ' to "SS", 'æ' to "ae", 'Æ' to "AE", 'œ' to "oe", 'Œ' to "OE", 'ø' to "o", 'Ø' to "O",
        'ł' to "l", 'Ł' to "L", 'đ' to "d", 'Đ' to "D", 'ð' to "d", 'Ð' to "D", 'þ' to "th", 'Þ' to "Th", 'ı' to "i",
        'ħ' to "h", 'Ħ' to "H", 'ŧ' to "t", 'Ŧ' to "T",
    )

    /** "Crème brûlée" becomes "Creme brulee". Other scripts need their marks and keep them. */
    fun withoutAccents(input: String): String {
        if (input.all { it < '\u0080' }) return input
        return buildString(input.length) {
            for (char in input) {
                when {
                    char in plainLetters -> append(plainLetters[char])
                    latin.any { char in it } -> append(decomposed(char.toString()).filterNot { it in '\u0300'..'\u036F' })
                    // Macs may store the mark behind its letter.
                    char in '\u0300'..'\u036F' && lastOrNull()?.let { it < '\u0080' && it.isLetter() } == true -> {}
                    else -> append(char)
                }
            }
        }
    }

    /** Gives the words in [exceptions] the spelling they have there, wherever they stand on their own. */
    fun keepWords(input: String, exceptions: List<String>): String {
        if (exceptions.isEmpty()) return input
        val result = StringBuilder(input)
        for (word in exceptions) {
            var at = input.indexOf(word, ignoreCase = true)
            while (at >= 0) {
                val end = at + word.length
                val isWord = (at == 0 || !input[at - 1].isLetterOrDigit()) && (end == input.length || !input[end].isLetterOrDigit())
                if (isWord) for (i in word.indices) result[at + i] = word[i]
                at = input.indexOf(word, at + 1, ignoreCase = true)
            }
        }
        return result.toString()
    }

    fun wordList(text: String): List<String> = text.split(',', ';', ':', ' ', '\n', '\t').filter { it.isNotEmpty() }

    /** The start and the end in [length] characters. Negative numbers count from the end, and an end of 0 is the end itself. */
    fun range(length: Int, start: Int, end: Int): IntRange {
        fun at(position: Int) = (if (position < 0) length + position else position).coerceIn(0, length)
        val from = at(start)
        val to = if (end == 0) length else at(end)
        return from until maxOf(from, to)
    }

    /** Where the part of [name] is that [rule] means; null when it has none. */
    fun partOf(name: String, rule: PartRule): IntRange? = when (rule.mode) {
        PartMode.WHOLE -> name.indices
        PartMode.POSITIONS -> range(name.length, rule.start, rule.end)
        PartMode.BETWEEN -> {
            val from = if (rule.after.isEmpty()) 0 else name.indexOf(rule.after, ignoreCase = true).let { if (it < 0) -1 else it + rule.after.length }
            val to = if (rule.before.isEmpty() || from < 0) name.length else name.indexOf(rule.before, from, ignoreCase = true)
            if (from < 0 || to < 0) null else from until to
        }
    }

    private val romans = listOf(
        1000 to "M", 900 to "CM", 500 to "D", 400 to "CD", 100 to "C", 90 to "XC", 50 to "L", 40 to "XL", 10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I",
    )

    /** Null for numbers the Romans could not write. */
    fun roman(number: Long): String? = if (number !in 1..3999) null else buildString {
        var rest = number.toInt()
        for ((value, letters) in romans) while (rest >= value) {
            append(letters)
            rest -= value
        }
    }
}
