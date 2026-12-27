package com.namecraft.engine

import com.namecraft.model.FileItem
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/**
 * A deliberately small expression language for names. Parse once per rule, then evaluate with fresh
 * locals for each row. Even imported presets only have access to the operations listed below.
 */
internal class NameScript(source: String) {
    private val program = runCatching { Parser(source).program() }
    val error: String? get() = program.exceptionOrNull()?.message

    fun run(name: String, ext: String, item: FileItem, index: Int, folderIndex: Int): Result<String> = program.mapCatching {
        val row = Row(mutableMapOf(
            "name" to name, "newName" to name, "ext" to ext, "parent" to item.folderName(1).orEmpty(),
            "n" to index + 1.0, "index" to index.toDouble(), "folderN" to folderIndex + 1.0,
            "size" to item.sizeBytes.toDouble(), "isFolder" to item.isDirectory,
        ))
        it(row)
        row.result.text().also { value -> check(value.length <= LIMIT) { "Name is too long" } }
    }
}

private const val LIMIT = 4096
private typealias Expression = (Row) -> Any
private typealias Statement = (Row) -> Unit

private class Row(val vars: MutableMap<String, Any>) {
    var result: Any = vars.getValue("name")
    var returned = false
    private var remaining = 32_768

    fun spend(amount: Int) {
        remaining -= amount
        check(remaining >= 0) { "Script does too much work" }
    }

    fun checked(value: Any): Any {
        val length = when (value) {
            is String -> value.length
            is List<*> -> value.size
            else -> 0
        }
        check(length <= LIMIT) { "Value is too long" }
        spend(1 + length)
        return value
    }
}

private val precedence = listOf(
    setOf("||"), setOf("&&"), setOf("===", "!==", "==", "!="),
    setOf("<", ">", "<=", ">="), setOf("+", "-"), setOf("*", "/", "%"),
)

private class Parser(private val source: String) {
    private var pos = 0
    private var depth = 0
    private var tokens = 0
    private val names = mutableSetOf("name", "newName", "ext", "parent", "n", "index", "folderN", "size", "isFolder")
    private val writable = mutableSetOf("name", "newName")

    private fun fail(message: String): Nothing = error("$message at character ${pos + 1}")
    private fun skip() {
        while (pos < source.length) {
            when {
                source[pos].isWhitespace() -> pos++
                source.startsWith("//", pos) -> pos = source.indexOf('\n', pos).takeIf { it >= 0 } ?: source.length
                else -> return
            }
        }
    }

    private fun peek(): String {
        skip()
        val c = source.getOrNull(pos) ?: return ""
        if (c.isLetter() || c == '_' || c == '$') {
            var end = pos + 1
            while (end < source.length && (source[end].isLetterOrDigit() || source[end] in "_$")) end++
            return source.substring(pos, end)
        }
        return operators.firstOrNull { source.startsWith(it, pos) } ?: c.toString()
    }

    private fun take(token: String): Boolean {
        if (peek() != token) return false
        if (++tokens > 256) fail("Too many operations")
        pos += token.length
        return true
    }

    private fun expect(token: String) {
        if (!take(token)) fail("Expected '$token'")
    }

    private fun identifier(): String {
        val word = peek()
        val first = word.firstOrNull() ?: fail("Expected a name")
        if (!first.isLetter() && first !in "_$") fail("Expected a name")
        expect(word)
        return word
    }

    private fun <T> nested(read: () -> T): T {
        if (++depth > 20) fail("Too deeply nested")
        val result = read()
        depth--
        return result
    }

    fun program(): Statement {
        check(source.length <= LIMIT) { "Script exceeds $LIMIT characters" }
        val body = block()
        if (peek().isNotEmpty()) fail("Unexpected '}'")
        return body
    }

    private fun block(): Statement {
        val statements = mutableListOf<Statement>()
        while (peek().isNotEmpty() && peek() != "}") {
            if (!take(";")) statements += statement()
        }
        return { row ->
            for (step in statements) {
                if (row.returned) break
                step(row)
            }
        }
    }

    private fun statement(): Statement = nested {
        when {
            take("{") -> {
                val outer = names.toSet()
                val body = block()
                expect("}")
                names.retainAll(outer)
                writable.retainAll(outer)
                body
            }
            take("if") -> {
                expect("(")
                val condition = expression()
                expect(")")
                val yes = statement()
                val no = if (take("else")) statement() else null
                val branch: Statement = { row -> if (condition(row).truth()) yes(row) else no?.invoke(row) }
                branch
            }
            else -> simpleStatement()
        }
    }

    private fun simpleStatement(): Statement {
        val declaration = peek().takeIf { it in listOf("const", "let", "var") }
        val returns = take("return")
        val start = pos
        val target: String?
        if (declaration != null) {
            expect(declaration)
            target = identifier()
            if (target in names) fail("'$target' already exists")
            expect("=")
        } else {
            val word = peek()
            target = if (!returns && word in names && take(word) && take("=")) {
                if (word !in writable) fail("'$word' is read-only")
                word
            } else {
                pos = start
                null
            }
        }
        val value = expression()
        if (declaration != null && target != null) {
            names.add(target)
            if (declaration != "const") writable.add(target)
        }
        var end = pos
        while (end > 0 && source[end - 1].isWhitespace()) end--
        if (!take(";") && peek() != "" && peek() != "}" && !source.substring(end, pos).contains('\n')) {
            fail("Expected ';'")
        }
        return { row ->
            val result = value(row)
            if (target != null) row.vars[target] = result
            if (target == null || target == "name" || target == "newName") row.result = result
            if (returns) row.returned = true
        }
    }

    private fun expression(): Expression = nested {
        val condition = binary(0)
        if (!take("?")) condition else {
            val yes = expression()
            expect(":")
            val no = expression()
            val choice: Expression = { row -> if (condition(row).truth()) yes(row) else no(row) }
            choice
        }
    }

    private fun binary(level: Int): Expression {
        if (level == precedence.size) return unary()
        var left = binary(level + 1)
        while (true) {
            val op = peek()
            if (op !in precedence[level]) return left
            expect(op)
            val first = left
            val right = binary(level + 1)
            left = { row ->
                val a = first(row)
                when (op) {
                    "&&" -> if (a.truth()) right(row) else a
                    "||" -> if (a.truth()) a else right(row)
                    else -> row.checked(combine(a, op, right(row)))
                }
            }
        }
    }

    private fun unary(): Expression {
        val op = peek()
        if (op == "!" || op == "-" || op == "+") {
            expect(op)
            val operand = nested { unary() }
            return { row ->
                when (op) {
                    "!" -> !operand(row).truth()
                    "-" -> -operand(row).number()
                    else -> operand(row).number()
                }
            }
        }
        var result = atom()
        while (true) {
            val base = result
            if (take("[")) {
                val at = expression()
                expect("]")
                result = { row ->
                    val value = base(row)
                    val i = at(row).number().toInt()
                    if (value is List<*>) value.getOrNull(i) ?: error("Index out of range")
                    else value.text().getOrNull(i)?.toString() ?: error("Index out of range")
                }
            } else if (take(".")) {
                val method = identifier()
                if (method == "length") {
                    result = { row -> base(row).let { if (it is List<*>) it.size else it.text().length }.toDouble() }
                } else {
                    val args = arguments()
                    result = { row -> row.checked(call(base(row), method, args.map { it(row) })) }
                }
            } else return result
        }
    }

    private fun arguments(): List<Expression> {
        expect("(")
        val args = mutableListOf<Expression>()
        if (!take(")")) {
            do { args.add(expression()) } while (take(","))
            expect(")")
        }
        return args
    }

    private fun atom(): Expression {
        val token = peek()
        if (take("(")) return expression().also { expect(")") }
        if (token == "'" || token == "\"") {
            val text = quoted(token.single())
            return { text }
        }
        if (token == "/") {
            val pattern = quoted('/')
            val flags = peek().takeIf { it.isNotEmpty() && it.all { flag -> flag in "gi" } }.orEmpty()
            if (flags.isNotEmpty()) expect(flags)
            check(pattern.length <= 256) { "Pattern is too long" }
            val options = if ('i' in flags) setOf(RegexOption.IGNORE_CASE) else emptySet()
            val regex = Pattern(Regex(pattern, options), 'g' in flags)
            return { regex }
        }
        if (token.firstOrNull()?.isDigit() == true) {
            val start = pos
            while (pos < source.length && (source[pos].isDigit() || source[pos] == '.')) pos++
            val n = source.substring(start, pos).toDoubleOrNull() ?: fail("Invalid number")
            return { n }
        }
        val id = identifier()
        if (id == "true" || id == "false") return { id == "true" }
        if (id == "Math") return { MathObject }
        if (id == "String" || id == "Number") {
            expect("(")
            val arg = expression()
            expect(")")
            return { row -> if (id == "String") arg(row).text() else arg(row).number() }
        }
        if (id !in names) fail("Unknown name '$id'")
        return { row -> row.vars.getValue(id) }
    }

    private fun quoted(delimiter: Char): String {
        pos++
        val out = StringBuilder()
        while (pos < source.length) {
            val c = source[pos++]
            if (c == delimiter) return out.toString()
            if (c == '\\' && pos < source.length) {
                val escaped = source[pos++]
                if (delimiter == '/') out.append(c).append(escaped)
                else out.append(when (escaped) {
                    'n' -> '\n'
                    'r' -> '\r'
                    't' -> '\t'
                    '\\', '"', '\'' -> escaped
                    else -> fail("Unsupported escape")
                })
            } else out.append(c)
        }
        fail("Missing '$delimiter'")
    }

    private companion object {
        val operators = listOf("===", "!==", "==", "!=", "<=", ">=", "&&", "||")
    }
}

private object MathObject
private class Pattern(val regex: Regex, val global: Boolean)

private fun Any.text(): String = when (this) {
    is String -> this
    is Boolean -> toString()
    is Double -> toString().removeSuffix(".0")
    else -> error("Expected text or a number")
}

private fun Any.number(): Double = when (this) {
    is Double -> this
    is Boolean -> if (this) 1.0 else 0.0
    else -> text().trim().ifEmpty { "0" }.toDoubleOrNull() ?: error("Expected a number")
}

private fun Any.truth() = this != false && this != 0.0 && this != "" && !(this is Double && isNaN())

private fun combine(a: Any, op: String, b: Any): Any = when (op) {
    "+" -> if (a is String || b is String) a.text() + b.text() else a.number() + b.number()
    "-" -> a.number() - b.number()
    "*" -> a.number() * b.number()
    "/" -> a.number() / b.number()
    "%" -> a.number() % b.number()
    "===" -> a == b
    "!==" -> a != b
    "==", "!=" -> (if (a is String && b is String) a == b else a.number() == b.number()) == (op == "==")
    else -> {
        val order = if (a is String && b is String) a.compareTo(b) else a.number().compareTo(b.number())
        when (op) {
            "<" -> order < 0
            ">" -> order > 0
            "<=" -> order <= 0
            ">=" -> order >= 0
            else -> error("Unknown operator")
        }
    }
}

private fun call(base: Any, method: String, args: List<Any>): Any {
    fun arg(i: Int) = args.getOrNull(i) ?: error("Missing argument to $method")
    fun index(i: Int, default: Int = 0) = args.getOrNull(i)?.number()?.toInt() ?: default
    fun unsupported(): Nothing = error("Unsupported method '$method'")
    if (base === MathObject) return when (method) {
        "abs" -> abs(arg(0).number())
        "floor" -> floor(arg(0).number())
        "ceil" -> ceil(arg(0).number())
        "round" -> floor(arg(0).number() + 0.5)
        "min" -> args.minOf { it.number() }
        "max" -> args.maxOf { it.number() }
        else -> unsupported()
    }
    if (base is Pattern && method == "test") return base.regex.containsMatchIn(BudgetedInput(arg(0).text(), 100_000))
    if (base is List<*>) return when (method) {
        "reverse" -> base.reversed()
        "join" -> {
            val separator = args.firstOrNull()?.text() ?: ","
            check(separator.length * (base.size - 1) <= LIMIT) { "Joined value is too long" }
            base.joinToString(separator)
        }
        "slice" -> base.subList(sliceIndex(index(0), base.size), sliceIndex(index(1, base.size), base.size)
            .coerceAtLeast(sliceIndex(index(0), base.size)))
        else -> unsupported()
    }
    if (method == "toString") return base.text()
    if (base !is String) unsupported()
    return when (method) {
        "toLowerCase" -> base.lowercase()
        "toUpperCase" -> base.uppercase()
        "trim" -> base.trim()
        "trimStart" -> base.trimStart()
        "trimEnd" -> base.trimEnd()
        "includes" -> base.contains(arg(0).text())
        "startsWith" -> base.startsWith(arg(0).text())
        "endsWith" -> base.endsWith(arg(0).text())
        "indexOf" -> base.indexOf(arg(0).text()).toDouble()
        "lastIndexOf" -> base.lastIndexOf(arg(0).text()).toDouble()
        "charAt" -> base.getOrNull(index(0))?.toString().orEmpty()
        "slice" -> {
            val from = sliceIndex(index(0), base.length)
            base.substring(from, sliceIndex(index(1, base.length), base.length).coerceAtLeast(from))
        }
        "substring" -> {
            val a = index(0).coerceIn(0, base.length)
            val b = index(1, base.length).coerceIn(0, base.length)
            base.substring(minOf(a, b), maxOf(a, b))
        }
        "padStart", "padEnd" -> {
            val width = index(0).coerceAtLeast(0)
            check(width <= LIMIT) { "Padding is too long" }
            val fill = args.getOrNull(1)?.text() ?: " "
            if (width <= base.length || fill.isEmpty()) base else {
                val padding = CharArray(width - base.length) { fill[it % fill.length] }.concatToString()
                if (method == "padStart") padding + base else base + padding
            }
        }
        "split" -> {
            val separator = arg(0).text()
            if (separator.isEmpty()) base.map { it.toString() } else base.split(separator)
        }
        "replace", "replaceAll" -> {
            val pattern = arg(0)
            val replacement = arg(1).text()
            if (pattern is Pattern) {
                check(method == "replace" || pattern.global) { "replaceAll requires the g flag" }
                pattern.replace(base, replacement)
            } else {
                val old = pattern.text()
                if (method == "replace") base.replaceFirst(old, replacement)
                else base.split(old).let { parts ->
                    check((parts.size - 1) * replacement.length <= LIMIT) { "Replacement is too long" }
                    parts.joinToString(replacement)
                }
            }
        }
        else -> unsupported()
    }
}

private fun sliceIndex(index: Int, length: Int) =
    if (index >= 0) index.coerceAtMost(length) else (length + index).coerceAtLeast(0)

/** Expand captures incrementally so many matches cannot allocate an unbounded string. */
private fun Pattern.replace(input: String, replacement: String): String = buildString {
    var from = 0
    for (match in regex.findAll(BudgetedInput(input, 100_000))) {
        append(input, from, match.range.first)
        var i = 0
        while (i < replacement.length) {
            val c = replacement[i++]
            val next = replacement.getOrNull(i)
            when {
                c != '$' || next == null -> append(c)
                next == '$' -> { append('$'); i++ }
                next == '&' -> { append(match.value); i++ }
                next in '1'..'9' && next.digitToInt() < match.groups.size -> {
                    append(match.groups[next.digitToInt()]?.value.orEmpty())
                    i++
                }
                else -> append(c)
            }
            check(length <= LIMIT) { "Replacement is too long" }
        }
        from = match.range.last + 1
        if (!global) break
    }
    append(input, from, input.length)
}
