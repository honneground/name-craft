package com.namecraft.engine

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
import com.namecraft.model.RenameRule
import com.namecraft.model.ReplaceRule
import com.namecraft.model.TrimCleanRule
import com.namecraft.model.ValidationIssue
import com.namecraft.model.joinName
import com.namecraft.model.splitName

data class RuleApplicationResult(
    val newName: String,
    val issues: List<ValidationIssue>,
)

object RuleEngine {
    private val illegalCharsRegex = Regex("""[<>:"/\\|?*\u0000-\u001F]""")
    private val multipleSpacesRegex = Regex(""" {2,}""")
    private val roundBracketRegex = Regex("""\([^)]*\)""")
    private val squareBracketRegex = Regex("""\[[^]]*]""")
    private val curlyBracketRegex = Regex("""\{[^}]*}""")
    private val allBracketRegex = Regex("""\([^)]*\)|\[[^]]*]|\{[^}]*}""")

    /**
     * Pre-compiles regex rules once per preview pass so applying rules to 10,000 items
     * never recompiles patterns repeatedly.
     */
    fun compile(rules: List<RenameRule>): CompiledPipeline {
        val activeRules = rules.filter { it.enabled }
        val compiledRegexes = HashMap<String, Pair<Regex?, String?>>()
        for (rule in activeRules) {
            if (rule is RegexRule && rule.pattern.isNotEmpty()) {
                try {
                    val options = if (rule.caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
                    compiledRegexes[rule.id] = Regex(rule.pattern, options) to null
                } catch (e: Throwable) {
                    compiledRegexes[rule.id] = null to (e.message ?: "Invalid regular expression")
                }
            }
        }
        return CompiledPipeline(activeRules, compiledRegexes)
    }

    class CompiledPipeline(
        private val activeRules: List<RenameRule>,
        private val compiledRegexes: Map<String, Pair<Regex?, String?>>,
    ) {
        fun apply(item: FileItem, index: Int): RuleApplicationResult {
            var (stem, ext) = splitName(item.name, item.isDirectory)
            var issues: MutableList<ValidationIssue>? = null

            for (rule in activeRules) {
                when (rule) {
                    is ReplaceRule -> {
                        if (rule.find.isNotEmpty()) {
                            stem = applyReplace(stem, rule.find, rule.replace, rule.caseSensitive, rule.replaceAll)
                        }
                    }

                    is RegexRule -> {
                        if (rule.pattern.isNotEmpty()) {
                            val compiled = compiledRegexes[rule.id]
                            val regex = compiled?.first
                            val error = compiled?.second
                            if (error != null) {
                                if (issues == null) issues = mutableListOf()
                                issues.add(
                                    ValidationIssue(
                                        severity = IssueSeverity.BLOCKING,
                                        code = IssueCode.INVALID_REGEX,
                                        message = "Invalid regex: $error",
                                    )
                                )
                            } else if (regex != null) {
                                try {
                                    stem = if (rule.replaceAll) {
                                        regex.replace(stem, rule.replacement)
                                    } else {
                                        regex.replaceFirst(stem, rule.replacement)
                                    }
                                } catch (e: Throwable) {
                                    if (issues == null) issues = mutableListOf()
                                    issues.add(
                                        ValidationIssue(
                                            severity = IssueSeverity.BLOCKING,
                                            code = IssueCode.INVALID_REGEX,
                                            message = "Invalid replacement: ${e.message ?: "group error"}",
                                        )
                                    )
                                }
                            }
                        }
                    }

                    is InsertRule -> {
                        val expanded = expandTemplate(rule.text, item)
                        if (expanded.isNotEmpty()) {
                            stem = when (rule.mode) {
                                InsertMode.PREFIX -> expanded + stem
                                InsertMode.SUFFIX -> stem + expanded
                                InsertMode.AT_INDEX -> {
                                    val pos = rule.index.coerceIn(0, stem.length)
                                    stem.substring(0, pos) + expanded + stem.substring(pos)
                                }
                            }
                        }
                    }

                    is RemoveRule -> {
                        stem = applyRemove(stem, rule)
                    }

                    is CaseRule -> {
                        stem = applyCase(stem, rule.mode)
                    }

                    is NumberingRule -> {
                        val number = rule.start.toLong() + index.toLong() * rule.step.toLong()
                        val padded = number.toString().padStart(rule.padding.coerceIn(1, 10), '0')
                        stem = when (rule.position) {
                            InsertPosition.PREFIX -> "$padded${rule.separator}$stem"
                            InsertPosition.SUFFIX -> "$stem${rule.separator}$padded"
                        }
                    }

                    is ExtensionRule -> {
                        if (!item.isDirectory) {
                            ext = when (rule.mode) {
                                ExtensionMode.KEEP -> ext
                                ExtensionMode.LOWER -> ext.lowercase()
                                ExtensionMode.UPPER -> ext.uppercase()
                                ExtensionMode.REPLACE -> rule.replacement.trim().removePrefix(".")
                            }
                        }
                    }

                    is TrimCleanRule -> {
                        if (rule.collapseSpaces) {
                            stem = multipleSpacesRegex.replace(stem, " ")
                        }
                        if (rule.trimWhitespace) {
                            stem = stem.trim()
                        }
                        if (rule.removeIllegalChars) {
                            stem = illegalCharsRegex.replace(stem, rule.illegalReplacement)
                        }
                    }
                }
            }

            return RuleApplicationResult(
                newName = joinName(stem, ext),
                issues = issues ?: emptyList(),
            )
        }
    }

    fun expandTemplate(template: String, item: FileItem): String {
        if (!template.contains('{')) return template
        var result = template
        if (result.contains("{parent}")) {
            result = result.replace("{parent}", item.parentName)
        }
        if (result.contains("{mtime}")) {
            result = result.replace("{mtime}", DateFormatter.formatIsoDate(item.lastModifiedMillis))
        }
        if (result.contains("{ctime}")) {
            result = result.replace("{ctime}", DateFormatter.formatIsoDate(item.createdMillis))
        }
        if (result.contains("{exif_date}")) {
            val date = item.exifDate?.takeIf { it.isNotBlank() }
                ?: DateFormatter.formatIsoDate(item.lastModifiedMillis)
            result = result.replace("{exif_date}", date)
        }
        if (result.contains("{width}")) {
            result = result.replace("{width}", item.imageWidth?.toString() ?: "")
        }
        if (result.contains("{height}")) {
            result = result.replace("{height}", item.imageHeight?.toString() ?: "")
        }
        return result
    }

    private fun applyReplace(
        input: String,
        find: String,
        replace: String,
        caseSensitive: Boolean,
        replaceAll: Boolean,
    ): String {
        return if (replaceAll) {
            input.replace(find, replace, ignoreCase = !caseSensitive)
        } else {
            val idx = input.indexOf(find, ignoreCase = !caseSensitive)
            if (idx < 0) input
            else input.substring(0, idx) + replace + input.substring(idx + find.length)
        }
    }

    private fun applyRemove(input: String, rule: RemoveRule): String {
        return when (rule.mode) {
            RemoveMode.FIRST_N -> {
                val n = rule.count.coerceAtLeast(0)
                if (n >= input.length) "" else input.substring(n)
            }

            RemoveMode.LAST_N -> {
                val n = rule.count.coerceAtLeast(0)
                if (n >= input.length) "" else input.substring(0, input.length - n)
            }

            RemoveMode.RANGE -> {
                val start = rule.startIndex.coerceIn(0, input.length)
                val end = rule.endIndex.coerceIn(start, input.length)
                if (start == end) input else input.removeRange(start, end)
            }

            RemoveMode.WORD -> {
                if (rule.word.isEmpty()) input
                else input.replace(rule.word, "", ignoreCase = !rule.caseSensitive)
            }

            RemoveMode.BRACKETS -> {
                val regex = when (rule.bracketType) {
                    BracketType.ROUND -> roundBracketRegex
                    BracketType.SQUARE -> squareBracketRegex
                    BracketType.CURLY -> curlyBracketRegex
                    BracketType.ALL -> allBracketRegex
                }
                regex.replace(input, "")
            }
        }
    }

    private fun applyCase(input: String, mode: CaseMode): String {
        if (input.isEmpty()) return input
        return when (mode) {
            CaseMode.LOWER -> input.lowercase()
            CaseMode.UPPER -> input.uppercase()
            CaseMode.TITLE -> toTitleCase(input)
            CaseMode.SENTENCE -> toSentenceCase(input)
        }
    }

    private fun toTitleCase(input: String): String {
        val sb = StringBuilder(input.length)
        var capitalizeNext = true
        for (ch in input) {
            if (ch.isLetterOrDigit()) {
                sb.append(if (capitalizeNext) ch.titlecase() else ch.lowercase())
                capitalizeNext = false
            } else {
                sb.append(ch)
                capitalizeNext = true
            }
        }
        return sb.toString()
    }

    private fun toSentenceCase(input: String): String {
        val lower = input.lowercase()
        val firstLetter = lower.indexOfFirst { it.isLetter() }
        if (firstLetter < 0) return lower
        return buildString(lower.length) {
            append(lower, 0, firstLetter)
            append(lower[firstLetter].titlecase())
            append(lower, firstLetter + 1, lower.length)
        }
    }
}
