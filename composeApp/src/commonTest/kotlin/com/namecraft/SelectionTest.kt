package com.namecraft

import com.namecraft.engine.FilterEngine
import com.namecraft.engine.HashKind
import com.namecraft.engine.PreviewPipeline
import com.namecraft.engine.RuleEngine
import com.namecraft.model.FileItem
import com.namecraft.model.InsertRule
import com.namecraft.model.NumberingRule
import com.namecraft.model.RenameRule
import com.namecraft.model.RenameTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Which files take part, which of them belong together, and what is known about where they are. */
class SelectionTest {
    private fun file(name: String, folder: String = "/a", taken: String? = null) = FileItem(
        id = "$folder/$name", name = name, parentRef = folder, relativeParentPath = "", isDirectory = false, isHidden = false,
        sizeBytes = 1, lastModifiedMillis = 0, createdMillis = 0, platformRef = "$folder/$name", exifDate = taken, hasDetails = true,
    )

    private fun shown(query: String, vararg names: String) =
        FilterEngine.filter(names.map { file(it) }, true, RenameTarget.FILES_ONLY, query).map { it.name }

    @Test
    fun filterByPattern() {
        val names = arrayOf("IMG_12.jpg", "img_a.jpg", "notes.txt")
        assertEquals(listOf("IMG_12.jpg"), shown("/^img_\\d+/", *names))
        assertEquals(listOf("IMG_12.jpg"), shown("/^img_\\d+", *names), "while it is being typed")
        assertEquals(listOf("img_a.jpg", "notes.txt"), shown("!/^img_\\d+/", *names))
        assertEquals(listOf("IMG_12.jpg", "img_a.jpg"), shown("/a, b|jpg/", *names), "a comma is part of the pattern")
        assertEquals(emptyList(), shown("/(/", *names))
        assertTrue(FilterEngine.isBroken("/(/"))
        assertFalse(FilterEngine.isBroken("("))
        assertEquals(emptyList(), shown("/(a+)+$/", "a".repeat(60) + "!"), "gives up instead of running forever")
    }

    @Test
    fun filterByLength() {
        val names = arrayOf("a.txt", "abcdef.txt", "abcdef.jpg")
        assertEquals(listOf("abcdef.txt", "abcdef.jpg"), shown("length>5", *names))
        assertEquals(listOf("abcdef.txt"), shown("*.txt, length >= 10", *names))
        assertEquals(listOf("a.txt"), shown("length<10, !*.jpg", *names))
    }

    private fun renamed(items: List<FileItem>, vararg rules: RenameRule, manual: Map<String, String> = emptyMap()) =
        PreviewPipeline.compute(
            items, rules.toList(), true, RenameTarget.FILES_ONLY, "", manualNames = manual, keepsMatching = true,
        ).let { out -> out.allItems.map { it.newName } to out.summary.numberedCount }

    @Test
    fun matchingFilesShareNameAndNumber() {
        val items = listOf(
            file("IMG_1.ARW"), file("IMG_1.jpg", taken = "2026-07-04T10:15:30"), file("IMG_1.jpg.json"), file("img_1.XMP"),
            file("IMG_2.jpg", taken = "2026-07-05T10:15:30"), file("IMG_1.jpg", folder = "/b", taken = "2026-07-06T10:15:30"),
        )
        val (names, numbers) = renamed(items, InsertRule("i", text = "{exif_date} "), NumberingRule("n", start = 1))
        assertEquals(3, numbers)
        val stems = names.map { it.substringBefore('.') }
        assertEquals(1, stems.take(4).toSet().size, "$names")
        assertTrue(stems[0].startsWith("2026-07-04 "), "$names")
        assertEquals(listOf("ARW", "jpg", "jpg.json", "XMP"), names.take(4).map { it.substringAfter('.') })
        assertEquals(3, stems.toSet().size, "$names")
        // A name typed for the photo counts for the others, too.
        assertEquals(listOf("Lake.ARW", "Lake.jpg"), renamed(items.take(2), manual = mapOf(items[1].id to "Lake.jpg")).first)
    }

    @Test
    fun foldersAboveByLevel() {
        val rules = InsertRule("i", text = "{parent:3}|{parent:2}|{parent} ")
        fun name(folder: String) = RuleEngine.compile(listOf(rules)).apply(file("a.txt", folder), 0, 0).newName
        assertTrue("Photos|2026|Lake" in name("C:\\Photos\\2026\\Lake"), name("C:\\Photos\\2026\\Lake"))
        assertTrue("|2026|Lake" in name("/2026/Lake"), name("/2026/Lake"))
    }

    @Test
    fun onlyNeededChecksumsAreMade() {
        assertEquals(emptySet(), RuleEngine.neededHashes(listOf(InsertRule("i", text = "{parent}"), InsertRule("i", text = "{md5}", enabled = false))))
        assertEquals(setOf(HashKind.CRC32), RuleEngine.neededHashes(listOf(InsertRule("i", text = "{crc32}"))))
        val item = file("a.txt").copy(hashes = mapOf("md5" to "0123456789abcdef"))
        assertTrue("01234567" in RuleEngine.compile(listOf(InsertRule("i", text = "{md5:8}"))).apply(item, 0, 0).newName)
    }
}
