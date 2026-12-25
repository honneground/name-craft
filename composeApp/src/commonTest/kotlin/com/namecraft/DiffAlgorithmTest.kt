package com.namecraft

import com.namecraft.engine.DiffAlgorithm
import com.namecraft.model.DiffType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DiffAlgorithmTest {

    @Test
    fun identicalStringsYieldUnchangedSegment() {
        val res = DiffAlgorithm.diff("photo.jpg", "photo.jpg")
        assertEquals(1, res.oldSegments.size)
        assertEquals(DiffType.UNCHANGED, res.oldSegments[0].type)
        assertEquals("photo.jpg", res.oldSegments[0].text)
    }

    @Test
    fun insertionHighlightsOnlyAddedCharacters() {
        val res = DiffAlgorithm.diff("photo.jpg", "2026_photo.jpg")
        assertEquals("photo.jpg", res.oldSegments.joinToString("") { it.text })
        assertTrue(res.oldSegments.all { it.type == DiffType.UNCHANGED })
        assertEquals("2026_", res.newSegments.first { it.type == DiffType.ADDED }.text)
        assertEquals("2026_photo.jpg", res.newSegments.joinToString("") { it.text })
    }

    @Test
    fun appendedNumberIsMarkedAsAWhole() {
        val added = DiffAlgorithm.diff("IMG_1.JPG", "Trip_1_001.JPG").newSegments.filter { it.type == DiffType.ADDED }
        assertEquals(listOf("Trip", "_001"), added.map { it.text })
        val plain = DiffAlgorithm.diff("scan 1", "scan 1_001").newSegments
        assertEquals(listOf("scan 1", "_001"), plain.map { it.text })
    }

    @Test
    fun deletionHighlightsOnlyRemovedCharacters() {
        val res = DiffAlgorithm.diff("old_report.pdf", "report.pdf")
        assertEquals("old_", res.oldSegments.first { it.type == DiffType.REMOVED }.text)
        assertTrue(res.newSegments.all { it.type == DiffType.UNCHANGED })
    }

    @Test
    fun replacementReconstructsOriginalAndTargetStringsIncludingCjk() {
        val oldName = "假期照片_01.jpg"
        val newName = "旅行照片_2026_01.jpg"
        val res = DiffAlgorithm.diff(oldName, newName)
        assertEquals(oldName, res.oldSegments.joinToString("") { it.text })
        assertEquals(newName, res.newSegments.joinToString("") { it.text })
        assertTrue(res.oldSegments.any { it.type == DiffType.REMOVED })
        assertTrue(res.newSegments.any { it.type == DiffType.ADDED })
    }
}
