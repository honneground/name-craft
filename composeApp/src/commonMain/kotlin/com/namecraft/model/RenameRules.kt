package com.namecraft.model

import com.namecraft.engine.DEFAULT_DATE_FORMAT
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class InsertMode {
    PREFIX,
    SUFFIX,
    AT_INDEX,
}

@Serializable
enum class InsertPosition {
    PREFIX,
    SUFFIX,
    AT_INDEX,
}

/** Where a numbering starts over. */
@Serializable
enum class NumberScope {
    ALL,
    EACH_FOLDER,
}

@Serializable
enum class NumberStyle {
    DIGITS,
    LETTERS,
    CAPITALS,
    ROMAN,
}

@Serializable
enum class RemoveMode {
    RANGE,
    FIRST_N,
    LAST_N,
    WORD,
    BRACKETS,
    ALL,
    CHARACTERS,
    BEFORE,
    AFTER,
}

/** Letters and marks of all scripts are [LETTERS]; [SYMBOLS] is what is no letter, digit or space. */
@Serializable
enum class CharKind {
    DIGITS,
    LETTERS,
    SYMBOLS,
    NOT_ENGLISH,
}

@Serializable
enum class PartMode {
    POSITIONS,
    BETWEEN,
    WHOLE,
}

@Serializable
enum class BracketType {
    ROUND,
    SQUARE,
    CURLY,
    ALL,
}

@Serializable
enum class CaseMode {
    LOWER,
    UPPER,
    TITLE,
    SENTENCE,
}

@Serializable
enum class ExtensionMode {
    KEEP,
    LOWER,
    UPPER,
    REPLACE,
}

@Serializable
sealed interface RenameRule {
    val id: String
    val enabled: Boolean
    val collapsed: Boolean
}

@Serializable
data class ReplacePair(val find: String = "", val replace: String = "")

@Serializable
@SerialName("replace")
data class ReplaceRule(
    override val id: String,
    override val enabled: Boolean = true,
    override val collapsed: Boolean = false,
    val find: String = "",
    val replace: String = "",
    val caseSensitive: Boolean = false,
    val replaceAll: Boolean = true,
    /** Further texts, replaced in the same go. */
    val more: List<ReplacePair> = emptyList(),
) : RenameRule {
    val pairs: List<ReplacePair> get() = listOf(ReplacePair(find, replace)) + more
}

@Serializable
@SerialName("regex")
data class RegexRule(
    override val id: String,
    override val enabled: Boolean = true,
    override val collapsed: Boolean = false,
    val pattern: String = "",
    val replacement: String = "",
    val caseSensitive: Boolean = false,
    val replaceAll: Boolean = true,
) : RenameRule

@Serializable
@SerialName("insert")
data class InsertRule(
    override val id: String,
    override val enabled: Boolean = true,
    override val collapsed: Boolean = false,
    val text: String = "",
    val mode: InsertMode = InsertMode.PREFIX,
    val index: Int = 0,
    /** How dates in [text] are written, unless they bring their own: `{mtime:yyyyMMdd}`. */
    val dateFormat: String = DEFAULT_DATE_FORMAT,
) : RenameRule

@Serializable
@SerialName("remove")
data class RemoveRule(
    override val id: String,
    override val enabled: Boolean = true,
    override val collapsed: Boolean = false,
    val mode: RemoveMode = RemoveMode.FIRST_N,
    val startIndex: Int = 0,
    val endIndex: Int = 0,
    val count: Int = 1,
    val word: String = "",
    val caseSensitive: Boolean = false,
    val bracketType: BracketType = BracketType.ALL,
    /** Used with [RemoveMode.CHARACTERS], together with [chars]. */
    val kinds: Set<CharKind> = emptySet(),
    val chars: String = "",
    /** With [RemoveMode.BEFORE] and [RemoveMode.AFTER], whether [word] itself goes as well. */
    val removesWord: Boolean = false,
    /** Looks for [word] from the end of the name. */
    val lastMatch: Boolean = false,
) : RenameRule

@Serializable
@SerialName("case")
data class CaseRule(
    override val id: String,
    override val enabled: Boolean = true,
    override val collapsed: Boolean = false,
    val mode: CaseMode = CaseMode.LOWER,
    /** Words that keep the spelling they have here. */
    val exceptions: String = "",
) : RenameRule

@Serializable
@SerialName("numbering")
data class NumberingRule(
    override val id: String,
    override val enabled: Boolean = true,
    override val collapsed: Boolean = false,
    val start: Int = 1,
    val step: Int = 1,
    val padding: Int = 3,
    val separator: String = "_",
    val position: InsertPosition = InsertPosition.SUFFIX,
    /** Used with [InsertPosition.AT_INDEX]. */
    val index: Int = 0,
    val scope: NumberScope = NumberScope.ALL,
    val style: NumberStyle = NumberStyle.DIGITS,
) : RenameRule

@Serializable
@SerialName("extension")
data class ExtensionRule(
    override val id: String,
    override val enabled: Boolean = true,
    override val collapsed: Boolean = false,
    val mode: ExtensionMode = ExtensionMode.LOWER,
    val replacement: String = "",
) : RenameRule

@Serializable
@SerialName("trim_clean")
data class TrimCleanRule(
    override val id: String,
    override val enabled: Boolean = true,
    override val collapsed: Boolean = false,
    val trimWhitespace: Boolean = true,
    val collapseSpaces: Boolean = true,
    val removeIllegalChars: Boolean = false,
    val illegalReplacement: String = "_",
    val removeAccents: Boolean = false,
) : RenameRule

/** Limits the rules after it to a part of the name, up to the next rule of this kind. */
@Serializable
@SerialName("part")
data class PartRule(
    override val id: String,
    override val enabled: Boolean = true,
    override val collapsed: Boolean = false,
    val mode: PartMode = PartMode.POSITIONS,
    /** Negative positions count from the end, and an [end] of 0 is the end of the name. */
    val start: Int = 0,
    val end: Int = 0,
    val after: String = "",
    val before: String = "",
) : RenameRule

@Serializable
@SerialName("script")
data class ScriptRule(
    override val id: String,
    override val enabled: Boolean = true,
    override val collapsed: Boolean = false,
    val source: String = "",
) : RenameRule

@Serializable
data class SimpleConfig(
    /** Replaces the whole name when set; the rest builds on it. */
    val newName: String = "",
    val find: String = "",
    val replace: String = "",
    val caseSensitive: Boolean = false,
    val prefix: String = "",
    val suffix: String = "",
    val numberingEnabled: Boolean = false,
    val numberStart: Int = 1,
    val numberPadding: Int = 3,
    val numberSeparator: String = "_",
    val numberPosition: InsertPosition = InsertPosition.SUFFIX,
    val numberPerFolder: Boolean = false,
    val caseMode: CaseMode? = null,
    val cleanSpaces: Boolean = false,
) {
    val isEmpty: Boolean
        get() = newName.isEmpty() &&
            find.isEmpty() &&
            prefix.isEmpty() &&
            suffix.isEmpty() &&
            !numberingEnabled &&
            caseMode == null &&
            !cleanSpaces

    fun toRules(): List<RenameRule> {
        val rules = mutableListOf<RenameRule>()
        if (newName.isNotEmpty()) {
            rules += RemoveRule(id = "simple_clear", mode = RemoveMode.ALL)
            rules += InsertRule(id = "simple_name", text = newName)
        }
        if (find.isNotEmpty()) {
            rules += ReplaceRule(
                id = "simple_replace",
                find = find,
                replace = replace,
                caseSensitive = caseSensitive,
                replaceAll = true,
            )
        }
        if (prefix.isNotEmpty()) {
            rules += InsertRule(
                id = "simple_prefix",
                text = prefix,
                mode = InsertMode.PREFIX,
            )
        }
        if (suffix.isNotEmpty()) {
            rules += InsertRule(
                id = "simple_suffix",
                text = suffix,
                mode = InsertMode.SUFFIX,
            )
        }
        if (caseMode != null) {
            rules += CaseRule(
                id = "simple_case",
                mode = caseMode,
            )
        }
        if (cleanSpaces) {
            rules += TrimCleanRule(
                id = "simple_clean",
                trimWhitespace = true,
                collapseSpaces = true,
                removeIllegalChars = false,
            )
        }
        if (numberingEnabled) {
            rules += NumberingRule(
                id = "simple_numbering",
                start = numberStart,
                step = 1,
                padding = numberPadding.coerceIn(1, 10),
                separator = numberSeparator,
                position = numberPosition,
                scope = if (numberPerFolder) NumberScope.EACH_FOLDER else NumberScope.ALL,
            )
        }
        return rules
    }
}

fun RenameRule.withEnabled(enabled: Boolean): RenameRule = when (this) {
    is ReplaceRule -> copy(enabled = enabled)
    is RegexRule -> copy(enabled = enabled)
    is InsertRule -> copy(enabled = enabled)
    is RemoveRule -> copy(enabled = enabled)
    is CaseRule -> copy(enabled = enabled)
    is NumberingRule -> copy(enabled = enabled)
    is ExtensionRule -> copy(enabled = enabled)
    is TrimCleanRule -> copy(enabled = enabled)
    is PartRule -> copy(enabled = enabled)
    is ScriptRule -> copy(enabled = enabled)
}

fun RenameRule.withCollapsed(collapsed: Boolean): RenameRule = when (this) {
    is ReplaceRule -> copy(collapsed = collapsed)
    is RegexRule -> copy(collapsed = collapsed)
    is InsertRule -> copy(collapsed = collapsed)
    is RemoveRule -> copy(collapsed = collapsed)
    is CaseRule -> copy(collapsed = collapsed)
    is NumberingRule -> copy(collapsed = collapsed)
    is ExtensionRule -> copy(collapsed = collapsed)
    is TrimCleanRule -> copy(collapsed = collapsed)
    is PartRule -> copy(collapsed = collapsed)
    is ScriptRule -> copy(collapsed = collapsed)
}

fun RenameRule.withId(id: String): RenameRule = when (this) {
    is ReplaceRule -> copy(id = id)
    is RegexRule -> copy(id = id)
    is InsertRule -> copy(id = id)
    is RemoveRule -> copy(id = id)
    is CaseRule -> copy(id = id)
    is NumberingRule -> copy(id = id)
    is ExtensionRule -> copy(id = id)
    is TrimCleanRule -> copy(id = id)
    is PartRule -> copy(id = id)
    is ScriptRule -> copy(id = id)
}
