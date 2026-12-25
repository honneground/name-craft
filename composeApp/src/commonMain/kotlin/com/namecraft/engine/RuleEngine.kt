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
import kotlin.math.absoluteValue

data class RuleApplicationResult(
    val newName: String,
    val issues: List<ValidationIssue>,
)

object RuleEngine {
    private val illegalCharsRegex = Regex("""[<>:"/\\|?*\u0000-\u001F]""")
    private val multipleSpacesRegex = Regex(""" {2,}""")
    private val roundBracketRegex = Regex("""\([^)]*\)""")
    private val squareBracketRegex = Regex("""\[[^\]]*\]""")
    // Android crashes on closing brackets that are not escaped; the other platforms accept them.
    private val curlyBracketRegex = Regex("""\{[^\}]*\}""")
    private val allBracketRegex = Regex("""\([^)]*\)|\[[^\]]*\]|\{[^\}]*\}""")

    /**
     * Pre-compiles regex rules once per preview pass so applying rules to 10,000 items
     * never recompiles patterns repeatedly.
     */
    fun compile(rules: List<RenameRule>): CompiledPipeline {
        val activeRules = rules.filter { it.enabled }
        // Keyed by position, not rule id: imported presets may contain duplicate ids.
        val compiledRegexes = activeRules.map { rule ->
            if (rule is RegexRule && rule.pattern.isNotEmpty()) CompiledRegex(rule) else null
        }
        return CompiledPipeline(activeRules, compiledRegexes)
    }

    class CompiledRegex(private val rule: RegexRule) {
        private var regex: Regex? = null

        /** Set when the pattern is unusable, so the remaining items do not retry it. */
        var error: String? = null
            private set

        init {
            try {
                val options = if (rule.caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
                regex = Regex(rule.pattern, options)
            } catch (e: Throwable) {
                error = "Invalid regex: ${e.message ?: "syntax error"}"
            }
        }

        /** Returns null and sets [error] when the pattern or replacement does not work. */
        fun replace(input: String): String? {
            val compiled = regex
            if (error != null || compiled == null) return null
            return try {
                val guarded = BudgetedInput(input)
                if (rule.replaceAll) compiled.replace(guarded, rule.replacement)
                else compiled.replaceFirst(guarded, rule.replacement)
            } catch (e: RegexTooComplexException) {
                error = "Invalid regex: ${e.message}"
                null
            } catch (e: Throwable) {
                error = "Invalid replacement: ${e.message ?: "group error"}"
                null
            }
        }
    }

    class CompiledPipeline(
        private val activeRules: List<RenameRule>,
        private val compiledRegexes: List<CompiledRegex?>,
    ) {
        fun apply(item: FileItem, index: Int): RuleApplicationResult {
            var (stem, ext) = splitName(item.name, item.isDirectory)
            var issues: MutableList<ValidationIssue>? = null

            for ((position, rule) in activeRules.withIndex()) {
                when (rule) {
                    is ReplaceRule -> {
                        if (rule.find.isNotEmpty()) {
                            stem = applyReplace(stem, rule.find, rule.replace, rule.caseSensitive, rule.replaceAll)
                        }
                    }

                    is RegexRule -> {
                        val compiled = compiledRegexes[position]
                        if (compiled != null) {
                            val replaced = compiled.replace(stem)
                            if (replaced != null) {
                                stem = replaced
                            } else {
                                if (issues == null) issues = mutableListOf()
                                issues.add(
                                    ValidationIssue(
                                        severity = IssueSeverity.BLOCKING,
                                        code = IssueCode.INVALID_REGEX,
                                        message = compiled.error ?: "Invalid regex",
                                    )
                                )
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
                                    val pos = safeCut(stem, rule.index.coerceIn(0, stem.length))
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
                        val padded = formatNumber(number, rule.padding)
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
                                // Blank means "not typed yet"; never strip every extension because of it.
                                ExtensionMode.REPLACE -> rule.replacement.trim().removePrefix(".").ifEmpty { ext }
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

            val newName = joinName(stem, ext)
            if (stem.isBlank() && ext.isNotEmpty() && newName != item.name) {
                // ".jpg" would be a hidden file without a real name.
                if (issues == null) issues = mutableListOf()
                issues.add(
                    ValidationIssue(
                        severity = IssueSeverity.BLOCKING,
                        code = IssueCode.EMPTY_NAME,
                        message = "Nothing is left of the name before the extension",
                    )
                )
            }

            return RuleApplicationResult(
                newName = newName,
                issues = issues ?: emptyList(),
            )
        }
    }

    fun formatNumber(number: Long, padding: Int): String {
        val digits = number.absoluteValue.toString().padStart(padding.coerceIn(1, 10), '0')
        return if (number < 0) "-$digits" else digits
    }

    /** Moves a cut position that would split a surrogate pair (emoji) past the pair. */
    private fun safeCut(text: String, position: Int): Int =
        if (position in 1 until text.length && text[position - 1].isHighSurrogate() && text[position].isLowSurrogate()) {
            position + 1
        } else {
            position
        }

    fun expandTemplate(template: String, item: FileItem): String {
        if (!template.contains('{')) return template
        var result = template
        if (result.contains("{parent}")) {
            result = result.replace("{parent}", item.parentName)
        }
        if (result.contains("{mtime}")) {
            result = result.replace("{mtime}", DateFormatter.localIsoDate(item.lastModifiedMillis))
        }
        if (result.contains("{ctime}")) {
            result = result.replace("{ctime}", DateFormatter.localIsoDate(item.createdMillis))
        }
        if (result.contains("{exif_date}")) {
            val date = item.exifDate?.takeIf { it.isNotBlank() }
                ?: DateFormatter.localIsoDate(item.lastModifiedMillis)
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
                if (n >= input.length) "" else input.substring(safeCut(input, n))
            }

            RemoveMode.LAST_N -> {
                val n = rule.count.coerceAtLeast(0)
                if (n >= input.length) "" else input.substring(0, safeCut(input, input.length - n))
            }

            RemoveMode.RANGE -> {
                val start = safeCut(input, rule.startIndex.coerceIn(0, input.length))
                val end = safeCut(input, rule.endIndex.coerceIn(start, input.length))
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
        for ((i, ch) in input.withIndex()) {
            if (ch.isLetterOrDigit()) {
                sb.append(if (capitalizeNext) ch.titlecase() else ch.lowercase())
                capitalizeNext = false
            } else if ((ch == '\'' || ch == '\u2019') && i > 0 && input[i - 1].isLetter()) {
                // Apostrophes belong to the word: "don't" -> "Don't".
                sb.append(ch)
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
