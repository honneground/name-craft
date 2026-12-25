package com.namecraft

import com.namecraft.engine.ConflictValidator
import com.namecraft.engine.DateFormatter
import com.namecraft.engine.FilterEngine
import com.namecraft.engine.NaturalOrder
import com.namecraft.engine.PreviewPipeline
import com.namecraft.engine.RefRemapper
import com.namecraft.engine.RuleEngine
import com.namecraft.model.CaseMode
import com.namecraft.model.CaseRule
import com.namecraft.model.ExtensionMode
import com.namecraft.model.ExtensionRule
import com.namecraft.model.FileItem
import com.namecraft.model.InsertRule
import com.namecraft.model.IssueCode
import com.namecraft.model.IssueSeverity
import com.namecraft.model.NumberingRule
import com.namecraft.model.RegexRule
import com.namecraft.model.RemoveMode
import com.namecraft.model.RemoveRule
import com.namecraft.model.RenameMapping
import com.namecraft.model.RenameRule
import com.namecraft.model.RenameTarget
import com.namecraft.model.ReplaceRule
import com.namecraft.platform.utcOffsetMillis
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EngineHardeningTest {
    private fun file(name: String, parent: String = "/r") = FileItem("$parent/$name", name, parent)

    private fun apply(name: String, vararg rules: RenameRule, index: Int = 0) =
        RuleEngine.compile(rules.toList()).apply(file(name), index)

    private fun preview(
        names: List<String>,
        vararg rules: RenameRule,
        filter: String = "",
        occupied: Map<String, Set<String>> = emptyMap(),
    ) = PreviewPipeline.compute(names.map(::file), rules.toList(), true, RenameTarget.BOTH, filter, occupied)

    @Test
    fun runawayRegexIsStoppedAndBlocksInsteadOfHanging() {
        val names = List(200) { "a".repeat(60) + "$it!" }
        val out = preview(names, RegexRule("r", pattern = "(a+)+\\1b$", replacement = "x"))
        assertEquals(200, out.summary.blockingCount)
        assertTrue(out.allItems.all { p -> p.issues.any { it.code == IssueCode.INVALID_REGEX } })
    }

    @Test
    fun regexStillSupportsGroupsAndFirstOnly() {
        assertEquals("b-a_b-a.txt", apply("a-b_a-b.txt", RegexRule("r", pattern = "(a)-(b)", replacement = "$2-$1")).newName)
        assertEquals(
            "x-b_a-b.txt",
            apply("a-b_a-b.txt", RegexRule("r", pattern = "a", replacement = "x", replaceAll = false)).newName,
        )
    }

    @Test
    fun rulesWithTheSameIdDoNotShareARegex() {
        val out = apply(
            "ab.txt",
            RegexRule("same", pattern = "a", replacement = "1"),
            RegexRule("same", pattern = "b", replacement = "2"),
        )
        assertEquals("12.txt", out.newName)
    }

    @Test
    fun removingTheWholeNameIsBlockedInsteadOfCreatingAHiddenFile() {
        val out = preview(listOf("photo.jpg"), RemoveRule("r", count = 50))
        assertTrue(out.allItems.single().issues.any { it.code == IssueCode.EMPTY_NAME && it.severity == IssueSeverity.BLOCKING })
    }

    @Test
    fun untouchedOddNamesDoNotBlockTheBatch() {
        val out = preview(listOf("what?.txt", "CON.txt", "Dup.md", "dup.md", "a.jpg"), ReplaceRule("r", find = "a.", replace = "b."), ReplaceRule("r2", find = "a", replace = "b", caseSensitive = true))
        val changed = out.allItems.filter { it.isChanged }.map { it.item.name }
        assertFalse(out.allItems.first { it.item.name == "CON.txt" }.hasBlockingIssue)
        assertFalse(out.allItems.first { it.item.name == "Dup.md" }.hasBlockingIssue)
        assertTrue("a.jpg" in changed)
        assertTrue(out.allItems.first { it.item.name == "what?.txt" }.hasBlockingIssue, "changed odd names are still checked")
    }

    @Test
    fun collisionWithAnUnlistedNeighbourIsDetected() {
        val out = preview(listOf("a.txt"), ReplaceRule("r", find = "a", replace = "X"), occupied = mapOf("/r" to setOf("x.txt")))
        assertTrue(out.allItems.single().issues.any { it.code == IssueCode.COLLISION_WITH_EXISTING })
    }

    @Test
    fun overlongNamesAreBlocked() {
        val out = preview(listOf("a.txt"), InsertRule("r", text = "n".repeat(255)))
        assertTrue(out.allItems.single().issues.any { it.code == IssueCode.NAME_TOO_LONG && it.severity == IssueSeverity.BLOCKING })
    }

    @Test
    fun emojiAreNeverCutInHalf() {
        assertEquals("b.txt", apply("\uD83D\uDE00b.txt", RemoveRule("r", mode = RemoveMode.FIRST_N, count = 1)).newName)
        val broken = preview(listOf("ab.txt"), ReplaceRule("r", find = "a", replace = "\uD83D"))
        assertTrue(broken.allItems.single().hasBlockingIssue)
    }

    @Test
    fun negativeNumbersKeepTheirSignInFront() {
        assertEquals("a_-002.txt", apply("a.txt", NumberingRule("n", start = -2)).newName)
    }

    @Test
    fun titleCaseKeepsApostrophes() {
        assertEquals("Don't Stop.txt", apply("don't stop.txt", CaseRule("c", mode = CaseMode.TITLE)).newName)
    }

    @Test
    fun blankReplacementExtensionLeavesExtensionsAlone() {
        assertEquals("a.jpg", apply("a.jpg", ExtensionRule("e", mode = ExtensionMode.REPLACE)).newName)
    }

    @Test
    fun namesSortLikeAFileManager() {
        val sorted = listOf("IMG_10", "img_2", "IMG_1", "IMG_02", "a").sortedWith(NaturalOrder)
        assertEquals(listOf("a", "IMG_1", "IMG_02", "img_2", "IMG_10"), sorted)
    }

    @Test
    fun wildcardAndExtensionFilters() {
        fun matches(query: String, name: String) =
            FilterEngine.filter(listOf(file(name)), true, RenameTarget.BOTH, query).isNotEmpty()
        assertTrue(matches("IMG_*.jpg", "img_1.JPG"))
        assertFalse(matches("IMG_*.jpg", "img_1.png"))
        assertTrue(matches("a?c*", "abcdef"))
        assertFalse(matches("a?c", "abcd"))
        assertTrue(matches(".tar.gz", "backup.tar.gz"))
        assertFalse(matches("*a".repeat(30) + "*b", "a".repeat(250)))
    }

    @Test
    fun fileDatesUseLocalTime() {
        val noonUtc = 1_783_160_100_000L
        assertEquals(DateFormatter.formatIsoDate(noonUtc + utcOffsetMillis(noonUtc)), DateFormatter.localIsoDate(noonUtc))
    }

    @Test
    fun pickedItemsAreFollowedThroughRenamedParentsAndBack() {
        fun map(old: String, new: String, name: String, dir: Boolean) = RenameMapping(
            oldRef = old, newRef = new, oldName = old.substringAfterLast('\\'), newName = name,
            parentRef = old.substringBeforeLast('\\'), depth = old.count { it == '\\' }, isDirectory = dir,
        )
        val mappings = listOf(
            map("C:\\x\\A\\f.txt", "C:\\x\\A\\g.txt", "g.txt", false),
            map("C:\\x\\A", "C:\\x\\B", "B", true),
            map("C:\\x\\B", "C:\\x\\A", "A", true),
        )
        val before = listOf("C:\\x\\A\\f.txt", "C:\\x\\B\\h.txt", "C:\\x\\other.txt")
        val after = listOf("C:\\x\\B\\g.txt", "C:\\x\\A\\h.txt", "C:\\x\\other.txt")
        assertEquals(after, RefRemapper.forward(before, mappings))
        assertEquals(before, RefRemapper.backward(after, mappings))
    }
}
