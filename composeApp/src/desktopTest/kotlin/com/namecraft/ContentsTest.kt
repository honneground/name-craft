package com.namecraft

import com.namecraft.engine.ByteSource
import com.namecraft.engine.DetailsReader
import com.namecraft.engine.HashKind
import com.namecraft.engine.inflate
import com.namecraft.model.FileDetails
import com.namecraft.model.Shot
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.Deflater
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking

/** What is read out of whole files, compared with what Java makes of them. */
class ContentsTest {
    private class Memory(val bytes: ByteArray) : ByteSource {
        override val size = bytes.size.toLong()
        override suspend fun read(offset: Long, length: Int) =
            if (offset >= size) ByteArray(0) else bytes.copyOfRange(offset.toInt(), minOf(offset + length, size).toInt())
    }

    private fun read(bytes: ByteArray): FileDetails? = runBlocking { DetailsReader.read(Memory(bytes)) { 0 } }
    private fun latin(text: String) = text.toByteArray(Charsets.ISO_8859_1)

    private fun packed(bytes: ByteArray, level: Int = 6): ByteArray {
        val deflater = Deflater(level).apply { setInput(bytes); finish() }
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
        return out.toByteArray()
    }

    @Test
    fun checksumsAreTheUsualOnes() {
        val random = Random(1)
        for (size in listOf(0, 1, 55, 56, 63, 64, 65, 119, 120, 128, 1000, 300_001)) {
            val bytes = random.nextBytes(size)
            fun ours(kind: HashKind) = kind.start().apply {
                var at = 0
                while (at < size) {
                    val part = bytes.copyOfRange(at, minOf(size, at + random.nextInt(1, 5_000)))
                    // Only the beginning of what is handed over counts.
                    add(part + ByteArray(7) { 1 }, part.size)
                    at += part.size
                }
            }.hex()
            fun java(name: String) = MessageDigest.getInstance(name).digest(bytes).joinToString("") { "%02x".format(it) }
            assertEquals("%08x".format(CRC32().apply { update(bytes) }.value), ours(HashKind.CRC32), "CRC32 of $size")
            assertEquals(java("MD5"), ours(HashKind.MD5), "MD5 of $size")
            assertEquals(java("SHA-1"), ours(HashKind.SHA1), "SHA-1 of $size")
            assertEquals(java("SHA-256"), ours(HashKind.SHA256), "SHA-256 of $size")
        }
    }

    @Test
    fun packedBytesComeBack() {
        val random = Random(2)
        val samples = listOf(
            ByteArray(0),
            latin("a"),
            latin("so much the same ".repeat(5_000)),
            random.nextBytes(100_000),
            ByteArray(200_000) { (random.nextInt(4) * random.nextInt(9)).toByte() },
        )
        for (sample in samples) for (level in listOf(0, 1, 6, 9)) assertContentEquals(sample, inflate(packed(sample, level), 1_000_000))
        assertNull(inflate(packed(samples[2]), 1_000), "longer than allowed")
        repeat(300) {
            val damaged = packed(samples[4]).copyOf(3_000)
            repeat(5) { damaged[random.nextInt(2, damaged.size)] = random.nextInt().toByte() }
            inflate(damaged, 1_000_000)
        }
    }

    private val document = FileDetails(takenAt = "2026-07-04T10:15:30", title = "Größe (final)", author = "晴 Li")
    private val info = "<< /Title (Gr\\366\\337e \\(final\\)) /Author <FEFF6674 0020004C0069> /CreationDate (D:20260704101530+02'00') >>"

    private fun plainPdf(): ByteArray {
        val objects = listOf("<< /Type /Catalog >>", info)
        val out = StringBuilder("%PDF-1.4\n%âãÏÓ\n")
        val offsets = objects.mapIndexed { i, content -> out.length.also { out.append("${i + 1} 0 obj\n$content\nendobj\n") } }
        val table = out.length
        out.append("xref\n0 3\n0000000000 65535 f \n")
        for (offset in offsets) out.append("%010d 00000 n \n".format(offset))
        out.append("trailer\n<< /Size 3 /Root 1 0 R /Info 2 0 R >>\nstartxref\n$table\n%%EOF\n")
        return latin(out.toString())
    }

    private fun packedPdf(filtered: Boolean): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(latin("%PDF-1.5\n"))
        val container = out.size()
        val head = "2 0 5 21 "
        val content = packed(latin(head + "<< /Type /Catalog >> $info"))
        out.write(latin("7 0 obj\n<< /Type /ObjStm /N 2 /First ${head.length} /Filter /FlateDecode /Length ${content.size} >>\nstream\r\n"))
        out.write(content)
        out.write(latin("\nendstream\nendobj\n"))
        val table = out.size()
        // Objects 2 and 5 are inside object 7, which is at the start.
        val rows = listOf(2 to listOf(2, 0, 7, 0), 5 to listOf(2, 0, 7, 1), 7 to listOf(1, container shr 8, container and 255, 0))
        val lines = ByteArrayOutputStream()
        var above = listOf(0, 0, 0, 0)
        for ((_, row) in rows) {
            if (filtered) lines.write(2)
            row.forEachIndexed { i, value -> lines.write(if (filtered) value - above[i] else value) }
            above = row
        }
        val body = packed(lines.toByteArray())
        val predictor = if (filtered) "/DecodeParms << /Columns 4 /Predictor 12 >> " else ""
        out.write(latin("8 0 obj\n<< /Type /XRef /W [1 2 1] /Index [2 1 5 1 7 1] $predictor/Info 5 0 R /Root 2 0 R /Size 9 /Filter /FlateDecode /Length ${body.size} >>\nstream\n"))
        out.write(body)
        out.write(latin("\nendstream\nendobj\nstartxref\n$table\n%%EOF"))
        return out.toByteArray()
    }

    @Test
    fun documentsTellTitleAuthorAndDate() {
        assertEquals(document, read(plainPdf()))
        assertEquals(document, read(packedPdf(filtered = false)))
        assertEquals(document, read(packedPdf(filtered = true)))
        val locked = latin(String(plainPdf(), Charsets.ISO_8859_1).replace("/Size 3", "/Encrypt 9 0 R /Size 3"))
        assertNull(read(locked), "the texts of a locked document are not readable")
    }

    @Test
    fun damagedDocumentsAreHarmless() {
        val random = Random(3)
        for (sample in listOf(plainPdf(), packedPdf(true))) repeat(400) {
            val damaged = sample.copyOf(if (it % 4 == 0) random.nextInt(12, sample.size) else sample.size)
            repeat(6) { damaged[random.nextInt(5, damaged.size)] = random.nextInt().toByte() }
            read(damaged)
        }
    }

    @Test
    fun photosTellHowTheyWereTaken() {
        for (order in listOf(ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN)) {
            val b = ByteBuffer.allocate(400).order(order)
            b.put(latin(if (order == ByteOrder.LITTLE_ENDIAN) "II" else "MM")).putShort(42).putInt(8)
            fun entry(tag: Int, type: Int, count: Int, value: Int) {
                b.putShort(tag.toShort()).putShort(type.toShort()).putInt(count)
                if (type == 3) b.putShort(value.toShort()).putShort(0) else b.putInt(value)
            }
            b.putShort(2)
            entry(0x0110, 2, 9, 200)
            entry(0x8769, 4, 1, 60)
            b.position(60)
            b.putShort(5)
            entry(0x829A, 5, 1, 220)
            entry(0x829D, 5, 1, 228)
            entry(0x8827, 3, 1, 400)
            entry(0x920A, 5, 1, 236)
            entry(0xA434, 2, 14, 244)
            b.position(200)
            b.put(latin("ILCE-7M4\u0000"))
            b.position(220)
            for (n in listOf(10, 2500, 28, 10, 500, 10)) b.putInt(n)
            b.put(latin("FE 50mm F2.8 \u0000"))
            assertEquals(FileDetails(shot = Shot("ILCE-7M4", "FE 50mm F2.8", "400", "f2.8", "1-250s", "50mm")), read(b.array()))
        }
    }
}
