package com.namecraft

import com.namecraft.engine.RuleEngine
import com.namecraft.model.BracketType
import com.namecraft.model.CaseMode
import com.namecraft.model.CaseRule
import com.namecraft.model.ExtensionMode
import com.namecraft.model.ExtensionRule
import com.namecraft.model.FileItem
import com.namecraft.model.InsertMode
import com.namecraft.model.InsertPosition
import com.namecraft.model.InsertRule
import com.namecraft.model.IssueCode
import com.namecraft.model.IssueSeverity
import com.namecraft.model.NumberingRule
import com.namecraft.model.RegexRule
import com.namecraft.model.RemoveMode
import com.namecraft.model.RemoveRule
import com.namecraft.model.ReplaceRule
import com.namecraft.model.SimpleConfig
import com.namecraft.model.TrimCleanRule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RuleEngineTest {

    private fun file(
        name: String,
        isDir: Boolean = false,
        relParent: String = "Photos",
        exifDate: String? = "2026-07-04",
        width: Int? = 4032,
        height: Int? = 3024,
    ) = FileItem(
        id = "/root/$relParent/$name",
        name = name,
        parentRef = "/root/$relParent",
        relativeParentPath = relParent,
        isDirectory = isDir,
        exifDate = exifDate,
        imageWidth = width,
        imageHeight = height,
    )

    @Test
    fun simpleConfigAppliesFindReplacePrefixSuffixNumberingAndCase() {
        val config = SimpleConfig(
            find = "DRAFT",
            replace = "final",
            caseSensitive = false,
            prefix = "img_",
            suffix = "_v2",
            numberingEnabled = true,
            numberStart = 10,
            numberPadding = 3,
            numberSeparator = "-",
            numberPosition = InsertPosition.SUFFIX,
            caseMode = CaseMode.LOWER,
            cleanSpaces = true,
        )
        val pipeline = RuleEngine.compile(config.toRules())
        val res = pipeline.apply(file("My   Draft Photo.JPG"), index = 0)
        assertEquals("img_my final photo_v2-010.JPG", res.newName)
        assertTrue(res.issues.isEmpty())
    }

    @Test
    fun replaceFirstOnlyRespectsCaseSensitivity() {
        val rule = ReplaceRule(id = "r1", find = "foo", replace = "bar", caseSensitive = true, replaceAll = false)
        val pipeline = RuleEngine.compile(listOf(rule))
        val res = pipeline.apply(file("Foo_foo_foo.txt"), 0)
        assertEquals("Foo_bar_foo.txt", res.newName)
    }

    @Test
    fun regexCaptureGroupsReorderParts() {
        val rule = RegexRule(
            id = "rx",
            pattern = """(\d{4})-(\d{2})-(\d{2})_(.+)""",
            replacement = "$4_$1$2$3",
        )
        val pipeline = RuleEngine.compile(listOf(rule))
        val res = pipeline.apply(file("2026-07-04_sunset.png"), 0)
        assertEquals("sunset_20260704.png", res.newName)
    }

    @Test
    fun invalidRegexProducesBlockingIssueWithoutThrowing() {
        val rule = RegexRule(id = "bad", pattern = "([unclosed", replacement = "x")
        val pipeline = RuleEngine.compile(listOf(rule))
        val res = pipeline.apply(file("hello.txt"), 0)
        assertEquals("hello.txt", res.newName)
        assertEquals(1, res.issues.size)
        assertEquals(IssueSeverity.BLOCKING, res.issues[0].severity)
        assertEquals(IssueCode.INVALID_REGEX, res.issues[0].code)
    }

    @Test
    fun insertTemplateTokensExpandMetadata() {
        val rule = InsertRule(
            id = "ins",
            text = "{exif_date}_{parent}_{width}x{height}_",
            mode = InsertMode.PREFIX,
        )
        val pipeline = RuleEngine.compile(listOf(rule))
        val res = pipeline.apply(file("shot.jpg", relParent = "Trip"), 0)
        assertEquals("2026-07-04_Trip_4032x3024_shot.jpg", res.newName)
    }

    @Test
    fun insertAtIndexClampsSafely() {
        val rule = InsertRule(id = "i", text = "_X_", mode = InsertMode.AT_INDEX, index = 2)
        val pipeline = RuleEngine.compile(listOf(rule))
        assertEquals("ab_X_cd.txt", pipeline.apply(file("abcd.txt"), 0).newName)
    }

    @Test
    fun removeModesWorkCorrectly() {
        val item = file("00_Hello (copy) [v1] world.txt")
        val r1 = RemoveRule(id = "1", mode = RemoveMode.FIRST_N, count = 3)
        val r2 = RemoveRule(id = "2", mode = RemoveMode.BRACKETS, bracketType = BracketType.ALL)
        val r3 = TrimCleanRule(id = "3", trimWhitespace = true, collapseSpaces = true)
        val pipeline = RuleEngine.compile(listOf(r1, r2, r3))
        assertEquals("Hello world.txt", pipeline.apply(item, 0).newName)

        val rangeRule = RemoveRule(id = "r", mode = RemoveMode.RANGE, startIndex = 1, endIndex = 4)
        assertEquals("ae.txt", RuleEngine.compile(listOf(rangeRule)).apply(file("abcde.txt"), 0).newName)

        val lastN = RemoveRule(id = "l", mode = RemoveMode.LAST_N, count = 3)
        assertEquals("ab.txt", RuleEngine.compile(listOf(lastN)).apply(file("abcde.txt"), 0).newName)
    }

    @Test
    fun caseAndExtensionAndNumberingComposeCleanly() {
        val rules = listOf(
            CaseRule(id = "c", mode = CaseMode.TITLE),
            ExtensionRule(id = "e", mode = ExtensionMode.LOWER),
            NumberingRule(id = "n", start = 1, step = 2, padding = 2, separator = "_", position = InsertPosition.PREFIX),
        )
        val pipeline = RuleEngine.compile(rules)
        assertEquals("01_Hello World.JPG".replace(".JPG", ".jpg"), pipeline.apply(file("hello world.JPG"), 0).newName)
        assertEquals("03_Second File.png", pipeline.apply(file("second file.PNG"), 1).newName)
    }

    @Test
    fun dotfilesWithoutSecondaryDotKeepFullNameAsStem() {
        val rule = CaseRule(id = "u", mode = CaseMode.UPPER)
        val pipeline = RuleEngine.compile(listOf(rule))
        assertEquals(".GITIGNORE", pipeline.apply(file(".gitignore"), 0).newName)
    }
}
