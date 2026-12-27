package com.namecraft

import com.namecraft.engine.RuleEngine
import com.namecraft.model.FileItem
import com.namecraft.model.InsertRule
import com.namecraft.model.IssueCode
import com.namecraft.model.IssueSeverity
import com.namecraft.model.PartRule
import com.namecraft.model.RenameRule
import com.namecraft.model.RulePreset
import com.namecraft.model.ScriptRule
import com.namecraft.model.withCollapsed
import com.namecraft.model.withEnabled
import com.namecraft.model.withId
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NameScriptTest {
    private val file = FileItem("1", "IMG_234.JPG", "/Pictures/Trip", sizeBytes = 123_456_789)
    private fun apply(vararg rules: RenameRule) = RuleEngine.compile(rules.toList()).apply(file, 9, 2)
    private fun script(source: String) = ScriptRule("js", source = source)

    @Test
    fun evaluatesEachRowWithItsOwnVariables() {
        val pipeline = RuleEngine.compile(listOf(script("""
            const num = String(n).padStart(3, "0");
            if (ext.toLowerCase() === 'jpg' && /^img_/i.test(name)) {
                return parent + "-" + num + "_" + name.slice(4);
            }
            return name;
        """.trimIndent())))
        assertEquals("Trip-001_234.JPG", pipeline.apply(file, 0).newName)
        assertEquals("Trip-010_234.JPG", pipeline.apply(file, 9).newName)
        assertEquals("IMG_234.png", pipeline.apply(file.copy(name = "IMG_234.png"), 1).newName)
    }

    @Test
    fun supportsCommonExpressionsAndAssignments() {
        val examples = mapOf(
            "name.replace(/(img)_(\\d+)/i, '$2-$1')" to "234-IMG",
            "name.replaceAll('_','-').toLowerCase()" to "img-234",
            "name.split('_').reverse().join(' ')" to "234 IMG",
            "newName = name[0] + name.substring(4) + (isFolder ? 'd' : 'f')" to "I234f",
            "if (index < 10) name = name.slice(-3); else name = 'old';" to "234",
            "let x = n * 2 + folderN\nx = Math.floor(x / 2)\nreturn x + '-' + name" to "11-IMG_234",
            "return name.length > 0 ? name : name.unsupported()" to "IMG_234",
            "return name.replace(/\\d/g, 'x')" to "IMG_xxx",
            "`\${parent} \${n + 1}: \${name.split('_')[1]} \\`\\\${n}`" to "Trip 11: 234 `\${n}",
            "name += '-' + n; name += `!`" to "IMG_234-10!",
            "let x = 1; x += 2; return x + name.split(/[_-]/).join('+')" to "3IMG+234",
            "return size + ' ' + (size / 1048576).toFixed(1) + ' ' + (1.005).toFixed(0)" to "123456789 117.7 1",
            "return 25000000.5 + ' ' + 1 / 8192 + ' ' + -2.50 + ' ' + 1 / 3" to "25000000.5 0.0001220703125 -2.5 0.3333333333333333",
            "return parseInt('007b') + 'ab'.repeat(2)" to "7abab",
        )
        for ((source, expected) in examples) {
            val result = apply(script(source))
            assertTrue(result.issues.isEmpty(), "$source $result")
            assertEquals("$expected.JPG", result.newName, source)
        }
    }

    @Test
    fun worksInAPresetAndBetweenOtherRules() {
        val rule = script("name.toLowerCase()").withCollapsed(true).withId("js2")
        val preset = RulePreset("p", "script", listOf(rule))
        assertEquals(preset, Json.decodeFromString<RulePreset>(Json.encodeToString(preset)))
        assertEquals("img_234.JPG", apply(PartRule("part", end = 3), rule).newName)
        assertEquals("xIMG_234.JPG", apply(rule.withEnabled(false), InsertRule("pre", text = "x")).newName)
        assertEquals("IMG_234.JPG", apply(script(" ")).newName)
        assertEquals("IMG_234!.JPG", apply(script("name + '!'"), script("name")).newName)
    }

    @Test
    fun invalidOrOverBudgetScriptsBlockTheBatch() {
        for (source in listOf(
            "fetch('url')", "while (true) {}", "name.constructor('return window')()", "return (",
            "const a = 1; a = 2", "ext = 'txt'", "name.replace(/[/g, '')",
            "name.padStart(99999999)", "name.padEnd(1024,'a').replace(/a/g, '123456789')",
            "name.padEnd(1024).split('').join('1234567')", "(".repeat(500) + "1" + ")".repeat(500),
            "return `a${'$'}{n", "`a", "name.repeat(999)", "n.toFixed(99)", "parseInt(name)", "n += 1",
            "a".repeat(4097), "name" + ".toString()".repeat(100),
        )) {
            val result = apply(script(source))
            assertEquals(file.name, result.newName)
            assertEquals(IssueCode.INVALID_SCRIPT, result.issues.singleOrNull()?.code, source.take(40))
            assertEquals(IssueSeverity.BLOCKING, result.issues.single().severity)
        }
    }
}
