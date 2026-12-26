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
import com.namecraft.model.NumberScope
import com.namecraft.model.NumberStyle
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
import com.namecraft.platform.currentTimeMillis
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
        /** [index] counts the items of the batch, [folderIndex] those in the same folder. */
        fun apply(item: FileItem, index: Int, folderIndex: Int = index): RuleApplicationResult {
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
                        val expanded = expandTemplate(rule.text, item, rule.dateFormat, index, folderIndex) { missing ->
                            val found = issues ?: mutableListOf<ValidationIssue>().also { issues = it }
                            found.add(ValidationIssue(IssueSeverity.WARNING, IssueCode.DETAIL_MISSING, missing))
                        }
                        if (expanded.isNotEmpty()) {
                            stem = when (rule.mode) {
                                InsertMode.PREFIX -> expanded + stem
                                InsertMode.SUFFIX -> stem + expanded
                                InsertMode.AT_INDEX -> insertAt(stem, rule.index, expanded)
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
                        val count = if (rule.scope == NumberScope.EACH_FOLDER) folderIndex else index
                        val number = rule.start.toLong() + count.toLong() * rule.step.toLong()
                        val padded = formatNumber(number, rule.padding, rule.style)
                        stem = when (rule.position) {
                            InsertPosition.PREFIX -> "$padded${rule.separator}$stem"
                            InsertPosition.SUFFIX -> "$stem${rule.separator}$padded"
                            InsertPosition.AT_INDEX -> insertAt(stem, rule.index, padded)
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
                // Width and height are missing together, which is one problem.
                issues = issues?.distinct() ?: emptyList(),
            )
        }
    }

    fun formatNumber(number: Long, padding: Int, style: NumberStyle): String =
        // There is no letter for zero and below.
        if (style == NumberStyle.DIGITS || number < 1) formatNumber(number, padding)
        else buildString {
            var rest = number
            while (rest > 0) {
                rest--
                append((if (style == NumberStyle.LETTERS) 'a' else 'A') + (rest % 26).toInt())
                rest /= 26
            }
        }.reversed()

    private fun insertAt(stem: String, index: Int, text: String): String {
        val pos = safeCut(stem, index.coerceIn(0, stem.length))
        return stem.substring(0, pos) + text + stem.substring(pos)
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

    private val tokenRegex = Regex("""\{(\w+)(?::([^\{\}]*))?\}""")
    private val detailTokens = setOf("exif_date", "width", "height", "artist", "title", "album", "track", "year")

    /** Whether [rules] use anything that has to be read from inside the files. */
    fun needsDetails(rules: List<RenameRule>): Boolean = rules.any { rule ->
        rule.enabled && rule is InsertRule && tokenRegex.findAll(rule.text).any { it.groupValues[1] in detailTokens }
    }

    fun hasDate(template: String): Boolean =
        tokenRegex.findAll(template).any { it.groupValues[1] in dateTokens && ':' !in it.value }

    private val dateTokens = setOf("exif_date", "mtime", "ctime", "now")

    /** Fills in `{tokens}`. Unknown ones stay as they are; [onMissing] hears about details a file lacks. */
    fun expandTemplate(
        template: String,
        item: FileItem,
        dateFormat: String = DEFAULT_DATE_FORMAT,
        index: Int = 0,
        folderIndex: Int = index,
        onMissing: (String) -> Unit = {},
    ): String {
        if (!template.contains('{')) return template

        fun date(match: MatchResult, millis: Long): String {
            val pattern = match.groupValues[2].ifEmpty { dateFormat.ifBlank { DEFAULT_DATE_FORMAT } }
            return DateFormatter.localParts(millis)?.let { DateFormatter.format(it, pattern) } ?: ""
        }
        fun detail(value: String?, missing: String): String {
            if (value == null) onMissing(missing)
            // Titles like "AC/DC" would otherwise not be allowed as names.
            return illegalCharsRegex.replace(value ?: "", "_")
        }
        // "{n:010}" starts at 10 and has three digits.
        fun count(match: MatchResult, index: Int): String {
            val pattern = match.groupValues[2].ifEmpty { "1" }
            val start = pattern.toIntOrNull() ?: return match.value
            return formatNumber(start.toLong() + index, pattern.length)
        }
        return tokenRegex.replace(template) { match ->
            when (match.groupValues[1]) {
                "parent" -> item.parentName
                "n" -> count(match, index)
                "folder_n" -> count(match, folderIndex)
                "name" -> splitName(item.name, item.isDirectory).first
                "mtime" -> date(match, item.lastModifiedMillis)
                "ctime" -> date(match, item.createdMillis)
                "now" -> date(match, currentTimeMillis())
                "exif_date" -> {
                    val taken = item.exifDate?.let(DateFormatter::parse)
                    if (taken == null) {
                        onMissing("No date taken in this file, so its modified date is used")
                        date(match, item.lastModifiedMillis)
                    } else {
                        DateFormatter.format(taken, match.groupValues[2].ifEmpty { dateFormat.ifBlank { DEFAULT_DATE_FORMAT } })
                    }
                }
                "width" -> detail(item.imageWidth?.toString(), "No picture size in this file")
                "height" -> detail(item.imageHeight?.toString(), "No picture size in this file")
                "artist" -> detail(item.artist, "No artist in this file")
                "title" -> detail(item.title, "No title in this file")
                "album" -> detail(item.album, "No album in this file")
                "track" -> detail(item.track?.toString()?.padStart(2, '0'), "No track number in this file")
                "year" -> detail(item.year, "No year in this file")
                else -> match.value
            }
        }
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

            RemoveMode.ALL -> ""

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
