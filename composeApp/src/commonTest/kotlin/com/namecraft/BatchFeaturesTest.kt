package com.namecraft

import com.namecraft.engine.ChangePlanner
import com.namecraft.engine.DateFormatter
import com.namecraft.engine.DateParts
import com.namecraft.engine.FilterEngine
import com.namecraft.engine.NameList
import com.namecraft.engine.PreviewPipeline
import com.namecraft.engine.RuleEngine
import com.namecraft.model.CopySuffixStyle
import com.namecraft.model.Destination
import com.namecraft.model.FileChanges
import com.namecraft.model.FileItem
import com.namecraft.model.InsertPosition
import com.namecraft.model.InsertRule
import com.namecraft.model.IssueCode
import com.namecraft.model.NumberScope
import com.namecraft.model.NumberStyle
import com.namecraft.model.NumberingRule
import com.namecraft.model.RenameRule
import com.namecraft.model.RenameTarget
import com.namecraft.model.SimpleConfig
import com.namecraft.model.TimeSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BatchFeaturesTest {
    private fun item(name: String, folder: String = "/p", taken: String? = null, modified: Long = 1_783_160_100_000) =
        FileItem("$folder/$name", name, folder, exifDate = taken, lastModifiedMillis = modified, createdMillis = modified)

    private fun preview(
        items: List<FileItem>,
        vararg rules: RenameRule,
        excluded: Set<String> = emptySet(),
        manual: Map<String, String> = emptyMap(),
        destination: Destination? = null,
        suffix: CopySuffixStyle? = null,
        changes: FileChanges = FileChanges(),
    ) = PreviewPipeline.compute(
        items, rules.toList(), includeHidden = true, target = RenameTarget.FILES_ONLY, filterQuery = "",
        excluded = excluded, manualNames = manual, destination = destination, copySuffix = suffix, changes = changes,
    )

    private fun names(items: List<FileItem>, vararg rules: RenameRule) = preview(items, *rules).allItems.map { it.newName }

    @Test
    fun uncheckedItemsKeepTheirNameAndTakeNoNumber() {
        val items = listOf(item("a.txt"), item("b.txt"), item("c.txt"))
        val out = preview(items, NumberingRule("n", padding = 1), excluded = setOf("/p/b.txt"))
        assertEquals(listOf("a_1.txt", "b.txt", "c_2.txt"), out.allItems.map { it.newName })
        assertEquals(listOf(false, true, false), out.allItems.map { it.isExcluded })
        assertEquals(listOf(3, 1, 2), out.summary.run { listOf(totalMatched, excludedCount, changedCount) })
    }

    @Test
    fun anUncheckedItemStillHoldsItsName() {
        val out = preview(listOf(item("a.txt"), item("b.txt")), excluded = setOf("/p/b.txt"), manual = mapOf("/p/a.txt" to "b.txt"))
        assertEquals(1, out.summary.blockingCount)
    }

    @Test
    fun aTypedNameWinsOverTheRulesButIsChecked() {
        val items = listOf(item("a.txt"), item("b.txt"))
        val out = preview(items, InsertRule("i", text = "x_"), manual = mapOf("/p/a.txt" to "Lake.txt"))
        assertEquals(listOf("Lake.txt", "x_b.txt"), out.allItems.map { it.newName })
        assertTrue(out.allItems[0].isManual)
        assertEquals(1, preview(items, manual = mapOf("/p/a.txt" to "La/ke.txt")).summary.blockingCount)
    }

    @Test
    fun numbersCanStartOverInEachFolder() {
        val items = listOf(item("a.jpg", "/p/x"), item("b.jpg", "/p/x"), item("a.jpg", "/p/y"), item("b.jpg", "/p/y"))
        assertEquals(listOf("a_1.jpg", "b_2.jpg", "a_1.jpg", "b_2.jpg"), names(items, NumberingRule("n", padding = 1, scope = NumberScope.EACH_FOLDER)))
        val template = InsertRule("i", text = "{n:09}-{folder_n}_")
        assertEquals(listOf("09-1_a.jpg", "10-2_b.jpg", "11-1_a.jpg", "12-2_b.jpg"), names(items, template))
    }

    @Test
    fun numbersCanBeLettersAndStandInside() {
        assertEquals(listOf("a", "z", "aa", "az", "ba", "aaa"), listOf(1L, 26, 27, 52, 53, 703).map { RuleEngine.formatNumber(it, 3, NumberStyle.LETTERS) })
        assertEquals("AB", RuleEngine.formatNumber(28, 1, NumberStyle.CAPITALS))
        assertEquals("007", RuleEngine.formatNumber(7, 3, NumberStyle.DIGITS))
        assertEquals("000", RuleEngine.formatNumber(0, 3, NumberStyle.LETTERS))
        assertEquals(listOf("ab01cd.txt"), names(listOf(item("abcd.txt")), NumberingRule("n", padding = 2, position = InsertPosition.AT_INDEX, index = 2)))
    }

    @Test
    fun simpleRulesCanSetTheWholeName() {
        val rules = SimpleConfig(newName = "Trip {n:01}", suffix = "!").toRules()
        assertEquals(listOf("Trip 01!.jpg", "Trip 02!.png"), names(listOf(item("x.jpg"), item("y.png")), *rules.toTypedArray()))
        assertFalse(SimpleConfig(newName = "x").isEmpty)
    }

    @Test
    fun datesTakeAnyFormat() {
        val photo = item("x.jpg", taken = "2026-07-04T10:15:30")
        fun expand(text: String, format: String = "yyyy-MM-dd") = names(listOf(photo), InsertRule("i", text = text, dateFormat = format)).single()
        assertEquals("2026-07-04x.jpg", expand("{exif_date}"))
        assertEquals("20260704_101530x.jpg", expand("{exif_date}", "yyyyMMdd_HHmmss"))
        assertEquals("26.07x.jpg", expand("{exif_date:yy.MM}"))
        assertEquals("{unknown}x.jpg", expand("{unknown}"))
        assertTrue(RuleEngine.hasDate("a{mtime}") && !RuleEngine.hasDate("{mtime:yyyy}{parent}"))
    }

    @Test
    fun aMissingPhotoDateIsNeverSilentlyReplaced() {
        val out = preview(listOf(item("x.txt")), InsertRule("i", text = "{exif_date}_{width}{height}"))
        assertEquals(listOf(IssueCode.DETAIL_MISSING, IssueCode.DETAIL_MISSING), out.allItems.single().issues.map { it.code })
        assertEquals(1, out.summary.warningCount)
        assertTrue(RuleEngine.needsDetails(listOf(InsertRule("i", text = "{artist}"))))
        assertFalse(RuleEngine.needsDetails(listOf(InsertRule("i", text = "{artist}", enabled = false), InsertRule("j", text = "{mtime}"))))
    }

    @Test
    fun songTitlesCannotBreakTheName() {
        val song = item("1.mp3").copy(artist = "AC/DC", title = "What?", track = 3)
        assertEquals("03 AC_DC - What_.mp3", names(listOf(song), *SimpleConfig(newName = "{track} {artist} - {title}").toRules().toTypedArray()).single())
    }

    @Test
    fun filtersCanExclude() {
        val items = listOf("IMG_1.jpg", "IMG_draft.jpg", "a.png", "b.txt").map { item(it) }
        fun shown(query: String) = FilterEngine.filter(items, true, RenameTarget.FILES_ONLY, query).map { it.name }
        assertEquals(listOf("IMG_1.jpg", "a.png", "b.txt"), shown("!draft"))
        assertEquals(listOf("IMG_1.jpg"), shown("*.jpg, !draft"))
        assertEquals(listOf("a.png", "b.txt"), shown("!*.jpg"))
        assertEquals(4, shown("!").size)
    }

    @Test
    fun listsOfNamesFollowTheOrderOrTheOldNames() {
        val items = listOf(item("a.jpg"), item("b.jpg"), item("c.jpg"))
        fun match(text: String, keep: Boolean = true) = NameList.match(text, items, keep)
        assertEquals(mapOf("/p/a.jpg" to "One.jpg", "/p/c.jpg" to "Three.JPG"), match("One\r\n\r\nThree.JPG\r\n").names)
        assertEquals("One", match("One", keep = false).names["/p/a.jpg"])
        assertEquals("Lake, big.jpg", match("\"Lake, big\"").names["/p/a.jpg"])
        assertEquals("Lake, big.jpg", match("Lake, big").names["/p/a.jpg"])
        val pairs = match("old,new\nc.jpg,\"Sea, \"\"blue\"\"\"\na.jpg,Lake")
        assertTrue(pairs.isPairs)
        assertEquals(mapOf("/p/c.jpg" to "Sea, \"blue\".jpg", "/p/a.jpg" to "Lake.jpg"), pairs.names)
        assertEquals("Lake.jpg", match("b.jpg\tLake").names["/p/b.jpg"])
    }

    @Test
    fun anotherFolderHasItsOwnTakenNames() {
        val there = Destination("/out", "out", setOf("a.jpg"))
        val items = listOf(item("a.jpg", "/p/x"), item("a.jpg", "/p/y"), item("b.jpg", "/p/y"))
        val blocked = preview(items, destination = there)
        assertEquals(3, blocked.summary.changedCount)
        assertEquals(2, blocked.summary.blockingCount)
        assertEquals("/p/x", blocked.allItems[0].item.parentRef)
        val numbered = preview(items, destination = there, suffix = CopySuffixStyle.UNDERSCORE)
        assertEquals(0, numbered.summary.blockingCount)
        assertEquals(setOf("a_1.jpg", "a_2.jpg", "b.jpg"), numbered.allItems.map { it.newName }.toSet())
    }

    @Test
    fun datesComeFromPhotosNamesOrTheUser() {
        val july = DateFormatter.epochMillis(DateParts(2026, 7, 4, 10, 15, 30))
        assertEquals("2026-07-04T10:15:30", DateFormatter.format(DateFormatter.localParts(july)!!, "yyyy-MM-ddTHH:mm:ss"))
        fun plan(changes: FileChanges, item: FileItem = item("x.jpg", taken = "2026-07-04T10:15:30", modified = 5_000_000_000), name: String = item.name) =
            ChangePlanner(changes).plan(item, name) {}
        assertEquals(july, plan(FileChanges(TimeSource.TAKEN))?.modifiedMillis)
        assertEquals(july, plan(FileChanges(TimeSource.NAME), name = "IMG_20260704_101530.jpg")?.modifiedMillis)
        assertEquals(july - 30_000, plan(FileChanges(TimeSource.NAME), name = "2026-07-04 10.15 Lake.jpg")?.modifiedMillis)
        assertNull(ChangePlanner.findIn("12345678901234.jpg"))
        assertEquals(july - 30_000, plan(FileChanges(TimeSource.FIXED, fixedTime = "2026-07-04 10:15"))?.modifiedMillis)
        assertNull(plan(FileChanges(TimeSource.FIXED, fixedTime = "2026-13-04")))
        val shifted = plan(FileChanges(TimeSource.SHIFT, shiftHours = -1, shiftMinutes = 30, alsoCreated = true))!!
        assertEquals(5_000_000_000 - 1_800_000 to 5_000_000_000 - 1_800_000, shifted.modifiedMillis to shifted.createdMillis)
        assertNull(plan(FileChanges(readOnly = false)))
        assertEquals(true, plan(FileChanges(readOnly = true))?.readOnly)
        assertEquals(1, preview(listOf(item("x.txt")), changes = FileChanges(TimeSource.TAKEN)).summary.warningCount)
    }
}
