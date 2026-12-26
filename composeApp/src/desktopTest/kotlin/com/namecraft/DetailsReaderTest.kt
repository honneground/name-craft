package com.namecraft

import com.namecraft.engine.ByteSource
import com.namecraft.engine.DetailsReader
import com.namecraft.model.FileDetails
import java.io.ByteArrayOutputStream
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking

class DetailsReaderTest {
    private class Memory(val bytes: ByteArray) : ByteSource {
        override val size = bytes.size.toLong()
        override suspend fun read(offset: Long, length: Int) =
            if (offset >= size) ByteArray(0) else bytes.copyOfRange(offset.toInt(), minOf(offset + length, size).toInt())
    }

    private fun read(bytes: ByteArray, utcOffset: Long = 0): FileDetails? = runBlocking { DetailsReader.read(Memory(bytes)) { utcOffset } }
    private fun sample(name: String) = javaClass.getResourceAsStream("/details/$name")!!.readAllBytes()

    private fun bytes(vararg parts: Any): ByteArray = ByteArrayOutputStream().apply {
        for (part in parts) when (part) {
            is String -> write(part.toByteArray(Charsets.ISO_8859_1))
            is ByteArray -> write(part)
            is Int -> write(part)
        }
    }.toByteArray()
    private fun be32(n: Long) = byteArrayOf((n shr 24).toByte(), (n shr 16).toByte(), (n shr 8).toByte(), n.toByte())
    private fun le32(n: Int) = be32(n.toLong()).reversedArray()
    private fun box(type: String, vararg content: Any) = bytes(*content).let { bytes(be32(it.size + 8L), type, it) }

    @Test
    fun photosTellWhenTheyWereTakenAndTheirSize() {
        val expected = FileDetails(takenAt = "2026-07-04T10:15:30", width = 640, height = 360)
        for (name in listOf("exif.jpg", "exif.png", "exif.webp", "exif.avif")) assertEquals(expected, read(sample(name)), name)
        assertEquals(FileDetails(width = 640, height = 360), read(sample("plain.jpg")))
    }

    @Test
    fun songsTellArtistAndTitle() {
        fun frame(id: String, text: ByteArray) = bytes(id, be32(text.size.toLong()), 0, 0, text)
        val frames = bytes(
            frame("TIT2", bytes(1, 0xFF, 0xFE, "Café 晴".toByteArray(Charsets.UTF_16LE))),
            frame("TPE1", bytes(0, "AC/DC")),
            frame("TALB", bytes(3, "Größe".toByteArray())),
            frame("TRCK", bytes(0, "7/12")),
            frame("TDRC", bytes(0, "2026-07-04")),
            ByteArray(64),
        )
        val mp3 = bytes("ID3", 3, 0, 0, 0, 0, frames.size shr 7, frames.size and 127, frames)
        val song = FileDetails(artist = "AC/DC", title = "Café 晴", album = "Größe", track = 7, year = "2026")
        assertEquals(song, read(mp3))

        fun comment(text: String) = text.toByteArray().let { bytes(le32(it.size), it) }
        val comments = bytes(
            comment("vendor"), le32(5),
            comment("TITLE=Café 晴"), comment("artist=AC/DC"), comment("ALBUM=Größe"), comment("TRACKNUMBER=07"), comment("DATE=2026"),
        )
        assertEquals(song, read(bytes("fLaC", 0, 0, 0, 34, ByteArray(34), 0x84, 0, comments.size shr 8, comments.size and 255, comments)))
        val packet = bytes(3, "vorbis", comments)
        val ogg = bytes("OggS", ByteArray(22), 1, 5, "12345", "OggS", ByteArray(22), 1, packet.size, packet)
        assertEquals(song, read(ogg))

        val old = bytes(0xFF, 0xFB, ByteArray(400), "TAG", "Title".padEnd(30, '\u0000'), "Artist".padEnd(30), "Album".padEnd(30), "1999", ByteArray(28), 0, 3, 0)
        assertEquals(FileDetails(artist = "Artist", title = "Title", album = "Album", track = 3, year = "1999"), read(old))
    }

    @Test
    fun videosTellTheirLocalTime() {
        // 2026-07-04 08:15:30 UTC, counted from 1904.
        val since1904 = 1_783_152_930L + 2_082_844_800L
        val header = box("mvhd", ByteArray(4), be32(since1904), ByteArray(92))
        val track = box("trak", box("tkhd", ByteArray(76), be32(1920L shl 16), be32(1080L shl 16)))
        val video = bytes(box("ftyp", "isom", ByteArray(4)), box("mdat", ByteArray(5000)), box("moov", header, track))
        assertEquals(FileDetails(takenAt = "2026-07-04T10:15:30", width = 1920, height = 1080), read(video, utcOffset = 7_200_000))

        val key = "com.apple.quicktime.creationdate"
        val phone = box(
            "meta",
            box("keys", ByteArray(4), be32(1), be32(8L + key.length), "mdta", key),
            box("ilst", box("\u0000\u0000\u0000\u0001", box("data", be32(1), be32(0), "2026-07-04T11:15:30+0300"))),
        )
        assertEquals("2026-07-04T11:15:30", read(bytes(box("ftyp", "qt  ", ByteArray(4)), box("moov", header, phone)))?.takenAt)
        val unset = box("mvhd", ByteArray(100))
        assertNull(read(bytes(box("ftyp", "isom", ByteArray(4)), box("moov", unset))))
    }

    /** Whatever is in a file, looking at it must neither crash nor hang. */
    @Test
    fun damagedFilesAreHarmless() {
        val random = Random(7)
        val names = listOf("exif.jpg", "exif.png", "exif.webp", "exif.avif")
        repeat(4_000) { round ->
            val bytes = sample(names[round % names.size]).let { if (round % 3 == 0) it.copyOf(random.nextInt(it.size)) else it }
            repeat(1 + round % 12) { if (bytes.isNotEmpty()) bytes[random.nextInt(minOf(bytes.size, 700))] = random.nextInt().toByte() }
            runCatching { read(bytes) }.exceptionOrNull()?.let { if (it !is IndexOutOfBoundsException && it !is IllegalArgumentException) throw it }
        }
    }
}
