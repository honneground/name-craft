package com.namecraft.engine

/** Fingerprints of a file, written once for every platform. */
internal enum class HashKind(val token: String) {
    CRC32("crc32"),
    MD5("md5"),
    SHA1("sha1"),
    SHA256("sha256");

    fun start(): Hash = when (this) {
        CRC32 -> Crc32()
        MD5 -> Md5()
        SHA1 -> Sha1()
        SHA256 -> Sha256()
    }
}

internal interface Hash {
    fun add(bytes: ByteArray, length: Int = bytes.size)
    /** To be called once, at the end. */
    fun hex(): String
}

private fun Int.hex() = toUInt().toString(16).padStart(8, '0')

private class Crc32 : Hash {
    private var value = -1
    override fun add(bytes: ByteArray, length: Int) {
        for (i in 0 until length) value = TABLE[(value xor bytes[i].toInt()) and 0xFF] xor (value ushr 8)
    }
    override fun hex() = value.inv().hex()

    private companion object {
        val TABLE = IntArray(256) { n -> (0 until 8).fold(n) { c, _ -> if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 } }
    }
}

/** What the others have in common: they work through blocks of 64 bytes and end with the length. */
private abstract class BlockHash(protected val state: IntArray, private val isLittleEndian: Boolean) : Hash {
    private val block = ByteArray(64)
    private val words = IntArray(80)
    private var filled = 0
    private var total = 0L

    protected abstract fun mix(w: IntArray)

    override fun add(bytes: ByteArray, length: Int) {
        total += length
        var at = 0
        while (at < length) {
            val count = minOf(64 - filled, length - at)
            bytes.copyInto(block, filled, at, at + count)
            filled += count
            at += count
            if (filled == 64) next()
        }
    }

    private fun next() {
        for (i in 0 until 16) {
            val at = i * 4
            fun byte(n: Int) = block[at + n].toInt() and 0xFF
            words[i] = if (isLittleEndian) byte(0) or (byte(1) shl 8) or (byte(2) shl 16) or (byte(3) shl 24)
            else (byte(0) shl 24) or (byte(1) shl 16) or (byte(2) shl 8) or byte(3)
        }
        mix(words)
        filled = 0
    }

    override fun hex(): String {
        val bits = total * 8
        val rest = ByteArray((if (filled < 56) 56 - filled else 120 - filled) + 8)
        rest[0] = 0x80.toByte()
        for (i in 0 until 8) rest[rest.size - 8 + i] = (bits ushr (if (isLittleEndian) i * 8 else 56 - i * 8)).toByte()
        add(rest)
        return state.joinToString("") { word ->
            (if (!isLittleEndian) word else (word shl 24) or ((word and 0xFF00) shl 8) or ((word ushr 8) and 0xFF00) or (word ushr 24)).hex()
        }
    }
}

private class Md5 : BlockHash(intArrayOf(0x67452301, 0xEFCDAB89.toInt(), 0x98BADCFE.toInt(), 0x10325476), isLittleEndian = true) {
    override fun mix(w: IntArray) {
        var (a, b, c, d) = state
        for (i in 0 until 64) {
            val f: Int
            val g: Int
            when (i / 16) {
                0 -> { f = (b and c) or (b.inv() and d); g = i }
                1 -> { f = (d and b) or (d.inv() and c); g = (5 * i + 1) and 15 }
                2 -> { f = b xor c xor d; g = (3 * i + 5) and 15 }
                else -> { f = c xor (b or d.inv()); g = (7 * i) and 15 }
            }
            val sum = a + f + K[i] + w[g]
            a = d
            d = c
            c = b
            b += sum.rotateLeft(SHIFTS[i / 16 * 4 + i % 4])
        }
        state[0] += a
        state[1] += b
        state[2] += c
        state[3] += d
    }

    private companion object {
        val SHIFTS = intArrayOf(7, 12, 17, 22, 5, 9, 14, 20, 4, 11, 16, 23, 6, 10, 15, 21)
        val K = IntArray(64) { (kotlin.math.abs(kotlin.math.sin(it + 1.0)) * 4294967296.0).toLong().toInt() }
    }
}

private class Sha1 : BlockHash(
    intArrayOf(0x67452301, 0xEFCDAB89.toInt(), 0x98BADCFE.toInt(), 0x10325476, 0xC3D2E1F0.toInt()), isLittleEndian = false,
) {
    override fun mix(w: IntArray) {
        for (i in 16 until 80) w[i] = (w[i - 3] xor w[i - 8] xor w[i - 14] xor w[i - 16]).rotateLeft(1)
        var a = state[0]
        var b = state[1]
        var c = state[2]
        var d = state[3]
        var e = state[4]
        for (i in 0 until 80) {
            val f = when (i / 20) {
                0 -> ((b and c) or (b.inv() and d)) + 0x5A827999
                1 -> (b xor c xor d) + 0x6ED9EBA1
                2 -> ((b and c) or (b and d) or (c and d)) + 0x8F1BBCDC.toInt()
                else -> (b xor c xor d) + 0xCA62C1D6.toInt()
            }
            val next = a.rotateLeft(5) + f + e + w[i]
            e = d
            d = c
            c = b.rotateLeft(30)
            b = a
            a = next
        }
        state[0] += a
        state[1] += b
        state[2] += c
        state[3] += d
        state[4] += e
    }
}

private class Sha256 : BlockHash(IntArray(8) { fraction(PRIMES[it], 1.0 / 2) }, isLittleEndian = false) {
    override fun mix(w: IntArray) {
        for (i in 16 until 64) {
            val s0 = w[i - 15].rotateRight(7) xor w[i - 15].rotateRight(18) xor (w[i - 15] ushr 3)
            val s1 = w[i - 2].rotateRight(17) xor w[i - 2].rotateRight(19) xor (w[i - 2] ushr 10)
            w[i] = w[i - 16] + s0 + w[i - 7] + s1
        }
        var a = state[0]
        var b = state[1]
        var c = state[2]
        var d = state[3]
        var e = state[4]
        var f = state[5]
        var g = state[6]
        var h = state[7]
        for (i in 0 until 64) {
            val s1 = e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)
            val t1 = h + s1 + ((e and f) xor (e.inv() and g)) + K[i] + w[i]
            val s0 = a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)
            val t2 = s0 + ((a and b) xor (a and c) xor (b and c))
            h = g
            g = f
            f = e
            e = d + t1
            d = c
            c = b
            b = a
            a = t1 + t2
        }
        state[0] += a
        state[1] += b
        state[2] += c
        state[3] += d
        state[4] += e
        state[5] += f
        state[6] += g
        state[7] += h
    }

    private companion object {
        val PRIMES = generateSequence(2) { it + 1 }.filter { n -> (2 until n).none { n % it == 0 } }.take(64).toList()
        val K = IntArray(64) { fraction(PRIMES[it], 1.0 / 3) }

        /** The first 32 bits behind the point of a root. */
        fun fraction(prime: Int, power: Double): Int {
            val root = if (power == 0.5) kotlin.math.sqrt(prime.toDouble()) else kotlin.math.cbrt(prime.toDouble())
            return ((root - kotlin.math.floor(root)) * 4294967296.0).toLong().toInt()
        }
    }
}
