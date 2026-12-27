package com.namecraft.i18n

/** Copy of the advanced rules. */
object RuleStrings {
    const val ADD_PAIR = "Another text"
    const val REMOVE_PAIR = "Remove this text"

    const val CHARACTERS = "Characters"
    const val BEFORE = "Before a text"
    const val AFTER = "After a text"
    const val DIGITS = "Digits"
    const val LETTERS = "Letters"
    const val SYMBOLS = "Symbols, emoji"
    const val NOT_ENGLISH = "All but plain English"
    const val THESE = "These characters"
    const val TEXT = "Text"
    const val WITH_TEXT = "Remove the text too"
    const val LAST_MATCH = "Last match"
    const val RANGE_HINT = "Negative numbers count from the end"

    const val ACCENTS = "Accented letters become plain ones"

    const val EXCEPTIONS = "Words with a spelling of their own"
    const val EXCEPTIONS_EXAMPLE = "USA, iPhone, of"

    const val SCRIPT = "JavaScript"
    const val SCRIPT_HINT = "Return the new name without its extension. Use name, ext, parent, n (from 1) or index (from 0)."
    const val SCRIPT_LIMITS = "JavaScript subset with text, numbers and conditions. No loops, files or network."
    const val PART = "Only a part"
    const val PART_POSITIONS = "Positions"
    const val PART_BETWEEN = "Between texts"
    const val PART_WHOLE = "Whole name"
    const val PART_AFTER = "After"
    const val PART_BEFORE = "Up to"
    const val PART_HINT = "The rules below this one only change this part of the name."
    const val PART_POSITION_HINT = "An end of 0 is the end of the name. Negative numbers count from there."
    const val PART_BETWEEN_HINT = "An empty field means the start or the end. Names without these texts stay as they are."
    const val PART_WHOLE_HINT = "From here on the rules change the whole name again."
}
