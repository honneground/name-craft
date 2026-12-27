package com.namecraft

import com.namecraft.engine.RuleEngine
import com.namecraft.model.CaseMode
import com.namecraft.model.CaseRule
import com.namecraft.model.CharKind
import com.namecraft.model.ExtensionRule
import com.namecraft.model.FileItem
import com.namecraft.model.InsertPosition
import com.namecraft.model.NumberStyle
import com.namecraft.model.NumberingRule
import com.namecraft.model.PartMode
import com.namecraft.model.PartRule
import com.namecraft.model.RemoveMode
import com.namecraft.model.RemoveRule
import com.namecraft.model.RenameRule
import com.namecraft.model.ReplacePair
import com.namecraft.model.ReplaceRule
import com.namecraft.model.TrimCleanRule
import kotlin.test.Test
import kotlin.test.assertEquals

class TextRulesTest {
    private fun String.after(vararg rules: RenameRule, index: Int = 0) =
        RuleEngine.compile(rules.toList()).apply(FileItem(id = this, name = this, parentRef = "/"), index).newName

    @Test
    fun severalTextsAreReplacedAtOnce() {
        val swap = ReplaceRule("r", find = "cat", replace = "dog", more = listOf(ReplacePair("dog", "cat"), ReplacePair("", "x")))
        assertEquals("dog and cat and dog.txt", "Cat and dog and cat.txt".after(swap))
        assertEquals("dog and cat and cat.txt", "Cat and dog and cat.txt".after(swap.copy(replaceAll = false)))
        assertEquals("Cat and cat.txt", "Cat and dog.txt".after(swap.copy(find = "")))
        assertEquals("Cat and cat.txt", "Cat and dog.txt".after(swap.copy(caseSensitive = true)))
    }

    @Test
    fun charactersAreRemovedByKind() {
        val name = "Año 2026 – 日本 #1 👩‍💻𠮷.txt"
        fun without(vararg kinds: CharKind, chars: String = "") =
            name.after(RemoveRule("r", mode = RemoveMode.CHARACTERS, kinds = kinds.toSet(), chars = chars))
        assertEquals("Año  – 日本 # 👩‍💻𠮷.txt", without(CharKind.DIGITS))
        assertEquals("Año 2026  日本 1 𠮷.txt", without(CharKind.SYMBOLS))
        assertEquals(" 2026 –  #1 👩‍💻.txt", without(CharKind.LETTERS))
        assertEquals("Ao 2026   #1 .txt", without(CharKind.NOT_ENGLISH))
        assertEquals("ño 2026 – 日本 1 👩‍💻𠮷.txt", without(chars = "a#"))
        assertEquals(name, without())
    }

    @Test
    fun everythingBeforeOrAfterATextGoes() {
        val before = RemoveRule("b", mode = RemoveMode.BEFORE, word = "-")
        val after = before.copy(mode = RemoveMode.AFTER)
        assertEquals("-b-c.txt", "a-b-c.txt".after(before))
        assertEquals("b-c.txt", "a-b-c.txt".after(before.copy(removesWord = true)))
        assertEquals("c.txt", "a-b-c.txt".after(before.copy(removesWord = true, lastMatch = true)))
        assertEquals("a-.txt", "a-b-c.txt".after(after))
        assertEquals("a-b.txt", "a-b-c.txt".after(after.copy(removesWord = true, lastMatch = true)))
        assertEquals("plain.txt", "plain.txt".after(after))
        assertEquals("plain.txt", "plain.txt".after(after.copy(word = "")))
    }

    @Test
    fun rangesMayCountFromTheEnd() {
        val range = RemoveRule("r", mode = RemoveMode.RANGE, startIndex = -3, endIndex = -1)
        assertEquals("abe.txt", "abcde.txt".after(range))
        assertEquals("ab.txt", "abcde.txt".after(range.copy(endIndex = 0)))
        assertEquals("abcde.txt", "abcde.txt".after(range.copy(startIndex = 0, endIndex = 0)))
        assertEquals("abcde.txt", "abcde.txt".after(range.copy(startIndex = 4, endIndex = 2)))
    }

    @Test
    fun onlyLatinLettersLoseTheirMarks() {
        val clean = TrimCleanRule("c", removeAccents = true)
        assertEquals("Creme brulee Strasse Zolc oeuvre AEro.txt", "Crème brûlée Straße Żółć œuvre Ærø.txt".after(clean))
        assertEquals("e Viet.txt", "e\u0301 Việt.txt".after(clean))
        // These are other letters without their marks.
        assertEquals("がぎ 한국 йё.txt", "がぎ 한국 йё.txt".after(clean))
    }

    @Test
    fun wordsKeepTheirOwnSpelling() {
        val title = CaseRule("c", mode = CaseMode.TITLE, exceptions = "USA, iPhone; of the")
        assertEquals("Best of the USA With iPhone, Theater.txt", "BEST OF THE usa WITH IPHONE, THEATER.txt".after(title))
    }

    @Test
    fun rulesCanBeLimitedToAPart() {
        val upper = CaseRule("c", mode = CaseMode.UPPER)
        val lowerExtension = ExtensionRule("e")
        assertEquals("ABCdef.txt", "abcdef.txt".after(PartRule("p", end = 3), upper))
        assertEquals("abcDEF.txt", "abcdef.txt".after(PartRule("p", start = -3), upper))
        val round = PartRule("p", mode = PartMode.BETWEEN, after = "(", before = ")")
        assertEquals("my (NICE) pic (one).txt", "my (nice) pic (one).txt".after(round, upper))
        assertEquals("no brackets.txt", "no brackets.TXT".after(round, upper, lowerExtension))
        assertEquals("my (01-nice) PIC.txt", "my (nice) pic.txt".after(
            round, NumberingRule("n", padding = 2, separator = "-", position = InsertPosition.PREFIX),
            PartRule("p2", mode = PartMode.BETWEEN, after = ") "), upper,
        ))
        assertEquals("NO BRACKETS.txt", "no brackets.txt".after(round, PartRule("p2", mode = PartMode.WHOLE), upper))
        // An emoji is never cut in half.
        assertEquals("👍ABC.txt", "👍abc.txt".after(PartRule("p", start = 1), upper))
    }

    @Test
    fun numbersCanBeRoman() {
        val roman = NumberingRule("n", start = 1, separator = " ", style = NumberStyle.ROMAN)
        assertEquals("Part I.txt", "Part.txt".after(roman))
        assertEquals("Part MCMXCIV.txt", "Part.txt".after(roman, index = 1993))
        assertEquals("Part 4000.txt", "Part.txt".after(roman, index = 3999))
    }
}
