package com.namecraft.engine

/** Unpacks what zlib has packed, which is how most PDF files store their insides. Null when it is damaged or too long. */
internal fun inflate(packed: ByteArray, limit: Int): ByteArray? = try {
    Inflater(packed, limit).run()
} catch (_: IllegalStateException) {
    null
} catch (_: IndexOutOfBoundsException) {
    null
}

private class Inflater(private val input: ByteArray, private val limit: Int) {
    // Behind the two bytes that say how it was packed.
    private var at = 2
    private var bits = 0
    private var count = 0
    private var out = ByteArray(minOf(limit, 64 * 1024))
    private var size = 0

    private fun bits(wanted: Int): Int {
        while (count < wanted) {
            check(at < input.size) { "ends too early" }
            bits = bits or ((input[at++].toInt() and 0xFF) shl count)
            count += 8
        }
        val value = bits and ((1 shl wanted) - 1)
        bits = bits ushr wanted
        count -= wanted
        return value
    }

    private fun put(byte: Byte) {
        check(size < limit) { "too long" }
        if (size == out.size) out = out.copyOf(minOf(limit.toLong(), out.size * 2L).toInt())
        out[size++] = byte
    }

    /** The codes in order of their lengths, which is all it takes to read them back. */
    private class Codes(lengths: IntArray) {
        val counts = IntArray(16)
        val symbols: IntArray

        init {
            for (length in lengths) counts[length]++
            counts[0] = 0
            val next = IntArray(16)
            for (i in 1 until 16) next[i] = next[i - 1] + counts[i - 1]
            symbols = IntArray(lengths.size)
            for ((symbol, length) in lengths.withIndex()) if (length != 0) symbols[next[length]++] = symbol
        }
    }

    private fun Codes.read(): Int {
        var code = 0
        var first = 0
        var index = 0
        for (length in 1 until 16) {
            code = code or bits(1)
            if (code - counts[length] < first) return symbols[index + code - first]
            index += counts[length]
            first = (first + counts[length]) shl 1
            code = code shl 1
        }
        error("no such code")
    }

    fun run(): ByteArray {
        do {
            val isLast = bits(1) == 1
            when (bits(2)) {
                0 -> stored()
                1 -> block(FIXED_LENGTHS, FIXED_DISTANCES)
                2 -> described()
                else -> error("no such block")
            }
        } while (!isLast)
        return out.copyOf(size)
    }

    private fun stored() {
        bits = 0
        count = 0
        val length = (input[at].toInt() and 0xFF) or ((input[at + 1].toInt() and 0xFF) shl 8)
        at += 4
        repeat(length) { put(input[at++]) }
    }

    private fun described() {
        val lengths = bits(5) + 257
        val distances = bits(5) + 1
        val order = IntArray(19)
        repeat(bits(4) + 4) { order[ORDER[it]] = bits(3) }
        val codes = Codes(order)
        val all = IntArray(lengths + distances)
        var i = 0
        while (i < all.size) {
            val symbol = codes.read()
            if (symbol < 16) {
                all[i++] = symbol
                continue
            }
            val value = if (symbol == 16) all[i - 1] else 0
            val times = when (symbol) {
                16 -> 3 + bits(2)
                17 -> 3 + bits(3)
                else -> 11 + bits(7)
            }
            repeat(times) { all[i++] = value }
        }
        block(Codes(all.copyOf(lengths)), Codes(all.copyOfRange(lengths, all.size)))
    }

    private fun block(lengths: Codes, distances: Codes) {
        while (true) {
            val symbol = lengths.read()
            when {
                symbol < 256 -> put(symbol.toByte())
                symbol == 256 -> return
                else -> {
                    val length = LENGTHS[symbol - 257] + bits(LENGTH_BITS[symbol - 257])
                    val code = distances.read()
                    val distance = DISTANCES[code] + bits(DISTANCE_BITS[code])
                    check(distance <= size) { "points before the start" }
                    repeat(length) { put(out[size - distance]) }
                }
            }
        }
    }

    private companion object {
        val ORDER = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)
        val LENGTHS = intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258)
        val LENGTH_BITS = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0)
        val DISTANCES = intArrayOf(1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577)
        val DISTANCE_BITS = intArrayOf(0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13)
        val FIXED_LENGTHS = Codes(IntArray(288) { if (it < 144) 8 else if (it < 256) 9 else if (it < 280) 7 else 8 })
        val FIXED_DISTANCES = Codes(IntArray(30) { 5 })
    }
}
