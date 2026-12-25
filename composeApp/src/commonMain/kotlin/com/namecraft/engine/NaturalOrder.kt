package com.namecraft.engine

import com.namecraft.model.FileItem

/** Orders names the way file managers do (`IMG_2` before `IMG_10`), which numbering depends on. */
object NaturalOrder : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            if (a[i].isAsciiDigit() && b[j].isAsciiDigit()) {
                val endA = digitsEnd(a, i)
                val endB = digitsEnd(b, j)
                val startA = skipZeros(a, i, endA)
                val startB = skipZeros(b, j, endB)
                val byLength = (endA - startA).compareTo(endB - startB)
                if (byLength != 0) return byLength
                for (k in 0 until endA - startA) {
                    val byDigit = a[startA + k].compareTo(b[startB + k])
                    if (byDigit != 0) return byDigit
                }
                i = endA
                j = endB
            } else {
                val byChar = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
                if (byChar != 0) return byChar
                i++
                j++
            }
        }
        val byRemaining = (a.length - i).compareTo(b.length - j)
        return if (byRemaining != 0) byRemaining else a.compareTo(b)
    }

    /** Folders first, then natural order of the visible path. */
    val fileItems: Comparator<FileItem> =
        compareBy<FileItem> { !it.isDirectory }.then(compareBy(NaturalOrder) { it.relativeDisplayPath })

    private fun Char.isAsciiDigit() = this in '0'..'9'

    private fun digitsEnd(s: String, from: Int): Int {
        var end = from
        while (end < s.length && s[end].isAsciiDigit()) end++
        return end
    }

    private fun skipZeros(s: String, from: Int, end: Int): Int {
        var start = from
        while (start < end - 1 && s[start] == '0') start++
        return start
    }
}
