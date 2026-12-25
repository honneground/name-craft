package com.namecraft.engine

class RegexTooComplexException : IllegalStateException("pattern takes too long to match, simplify it")

/**
 * Input wrapper that stops runaway backtracking (`(a+)+$`): the regex engine reads its input
 * through [get], so limiting reads bounds the work without needing threads or a clock.
 */
internal class BudgetedInput(
    private val text: String,
    private var budget: Int = MAX_READS,
) : CharSequence {
    override val length: Int get() = text.length

    override fun get(index: Int): Char {
        if (--budget < 0) throw RegexTooComplexException()
        return text[index]
    }

    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = text.subSequence(startIndex, endIndex)
    override fun toString(): String = text

    private companion object {
        const val MAX_READS = 2_000_000
    }
}
