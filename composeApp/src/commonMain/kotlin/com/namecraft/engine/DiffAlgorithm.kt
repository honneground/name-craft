package com.namecraft.engine

import com.namecraft.model.DiffSegment
import com.namecraft.model.DiffType

data class DiffResult(
    val oldSegments: List<DiffSegment>,
    val newSegments: List<DiffSegment>,
)

object DiffAlgorithm {
    private const val MAX_DP_CELLS = 16_384

    /**
     * Computes a compact character-level diff between [oldText] and [newText].
     * Uses common prefix/suffix trimming before running LCS DP on the differing slice.
     */
    fun diff(oldText: String, newText: String): DiffResult {
        if (oldText == newText) {
            val unchanged = if (oldText.isEmpty()) emptyList()
            else listOf(DiffSegment(oldText, DiffType.UNCHANGED))
            return DiffResult(unchanged, unchanged)
        }

        // A suffix can match by accident: in `IMG_1.jpg` -> `Trip_1_001.jpg` the last 1 is new. Keeping
        // only the extension fixed finds the real one, which shows as no more pieces.
        val full = diff(oldText, newText, maxSuffix = Int.MAX_VALUE)
        val dot = oldText.lastIndexOf('.')
        val byExtension = diff(oldText, newText, maxSuffix = if (dot > 0) oldText.length - dot else 0)
        return if (byExtension.pieces <= full.pieces) byExtension else full
    }

    private val DiffResult.pieces get() = oldSegments.size + newSegments.size

    private fun diff(oldText: String, newText: String, maxSuffix: Int): DiffResult {
        val minLen = minOf(oldText.length, newText.length)
        var prefixLen = 0
        while (prefixLen < minLen && oldText[prefixLen] == newText[prefixLen]) {
            prefixLen++
        }

        var oldEnd = oldText.length
        var newEnd = newText.length
        while (oldText.length - oldEnd < maxSuffix && oldEnd > prefixLen && newEnd > prefixLen && oldText[oldEnd - 1] == newText[newEnd - 1]) {
            oldEnd--
            newEnd--
        }

        val prefix = oldText.substring(0, prefixLen)
        val suffix = oldText.substring(oldEnd)
        val oldMid = oldText.substring(prefixLen, oldEnd)
        val newMid = newText.substring(prefixLen, newEnd)

        val oldSegments = mutableListOf<DiffSegment>()
        val newSegments = mutableListOf<DiffSegment>()

        if (prefix.isNotEmpty()) {
            val seg = DiffSegment(prefix, DiffType.UNCHANGED)
            oldSegments += seg
            newSegments += seg
        }

        if (oldMid.isEmpty()) {
            if (newMid.isNotEmpty()) {
                newSegments += DiffSegment(newMid, DiffType.ADDED)
            }
        } else if (newMid.isEmpty()) {
            oldSegments += DiffSegment(oldMid, DiffType.REMOVED)
        } else if (oldMid.length * newMid.length > MAX_DP_CELLS) {
            // Fast fallback for extraordinarily long differing names.
            oldSegments += DiffSegment(oldMid, DiffType.REMOVED)
            newSegments += DiffSegment(newMid, DiffType.ADDED)
        } else {
            val (midOld, midNew) = lcsDiff(oldMid, newMid)
            oldSegments += midOld
            newSegments += midNew
        }

        if (suffix.isNotEmpty()) {
            val seg = DiffSegment(suffix, DiffType.UNCHANGED)
            oldSegments += seg
            newSegments += seg
        }

        return DiffResult(
            oldSegments = coalesce(oldSegments),
            newSegments = coalesce(newSegments),
        )
    }

    private fun lcsDiff(a: String, b: String): Pair<List<DiffSegment>, List<DiffSegment>> {
        val m = a.length
        val n = b.length
        val width = n + 1
        val dp = IntArray((m + 1) * width)

        for (i in m - 1 downTo 0) {
            val rowOffset = i * width
            val nextRowOffset = (i + 1) * width
            val ca = a[i]
            for (j in n - 1 downTo 0) {
                dp[rowOffset + j] = if (ca == b[j]) {
                    dp[nextRowOffset + j + 1] + 1
                } else {
                    maxOf(dp[nextRowOffset + j], dp[rowOffset + j + 1])
                }
            }
        }

        val oldOut = mutableListOf<DiffSegment>()
        val newOut = mutableListOf<DiffSegment>()
        var i = 0
        var j = 0
        while (i < m && j < n) {
            if (a[i] == b[j]) {
                oldOut += DiffSegment(a[i].toString(), DiffType.UNCHANGED)
                newOut += DiffSegment(b[j].toString(), DiffType.UNCHANGED)
                i++
                j++
            } else if (dp[(i + 1) * width + j] >= dp[i * width + j + 1]) {
                oldOut += DiffSegment(a[i].toString(), DiffType.REMOVED)
                i++
            } else {
                newOut += DiffSegment(b[j].toString(), DiffType.ADDED)
                j++
            }
        }
        while (i < m) {
            oldOut += DiffSegment(a[i].toString(), DiffType.REMOVED)
            i++
        }
        while (j < n) {
            newOut += DiffSegment(b[j].toString(), DiffType.ADDED)
            j++
        }
        return oldOut to newOut
    }

    private fun coalesce(segments: List<DiffSegment>): List<DiffSegment> {
        if (segments.size <= 1) return segments
        val merged = ArrayList<DiffSegment>(segments.size)
        var currentType = segments[0].type
        val buffer = StringBuilder(segments[0].text)
        for (idx in 1 until segments.size) {
            val seg = segments[idx]
            if (seg.type == currentType) {
                buffer.append(seg.text)
            } else {
                merged += DiffSegment(buffer.toString(), currentType)
                currentType = seg.type
                buffer.setLength(0)
                buffer.append(seg.text)
            }
        }
        if (buffer.isNotEmpty()) {
            merged += DiffSegment(buffer.toString(), currentType)
        }
        return merged
    }
}
