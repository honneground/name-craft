package com.namecraft.engine

import com.namecraft.model.FileDetails
import com.namecraft.model.Shot
import kotlin.math.roundToLong

/** Random access to a file. A read near the end returns fewer bytes. */
interface ByteSource {
    val size: Long
    suspend fun read(offset: Long, length: Int): ByteArray
}

/**
 * Finds the few details a name can be made of in photos, videos and music. Written once for every
 * platform, it reads only the parts it needs and treats a damaged file as one without details.
 */
object DetailsReader {
    private val images = setOf("jpg", "jpeg", "png", "webp", "gif", "tif", "tiff", "dng", "cr2", "nef", "arw", "orf", "rw2", "pef", "srw", "raf")
    private val boxed = setOf("heic", "heif", "hif", "avif", "cr3", "mp4", "m4v", "mov", "3gp", "m4a", "m4b")
    private val music = setOf("mp3", "flac", "ogg", "oga", "opus")
    private val documents = setOf("pdf")

    fun canRead(name: String): Boolean = name.substringAfterLast('.', "").lowercase().let { it in images || it in boxed || it in music || it in documents }

    /** [utcOffset] turns the clock of videos, which runs in UTC, into local time. */
    suspend fun read(source: ByteSource, utcOffset: (Long) -> Long): FileDetails? {
        val bytes = Window(source)
        val found = Found()
        val head = bytes.take(0, 16)
        when {
            head.size < 12 -> return null
            head.at(0) == 0xFF && head.at(1) == 0xD8 -> Images.jpeg(bytes, 0, found)
            head.text(0, 8) == "FUJIFILM" -> Images.jpeg(bytes, bytes.take(84, 4).be32(0), found)
            head.text(1, 3) == "PNG" -> Images.png(bytes, found)
            head.text(0, 4) == "RIFF" && head.text(8, 4) == "WEBP" -> Images.webp(bytes, found)
            head.text(0, 4) == "GIF8" -> {
                found.width = head.at(6) or (head.at(7) shl 8)
                found.height = head.at(8) or (head.at(9) shl 8)
            }
            head.text(0, 2) == "II" || head.text(0, 2) == "MM" -> Images.tiff(bytes, 0, found, isWholeFile = true)
            head.text(4, 4) == "ftyp" -> Boxes(bytes, found, utcOffset).read()
            head.text(0, 5) == "%PDF-" -> PdfDetails(bytes, found).read()
            head.text(0, 4) == "fLaC" -> Music.flac(bytes, found)
            head.text(0, 4) == "OggS" -> Music.ogg(bytes, found)
            head.text(0, 3) == "ID3" || (head.at(0) == 0xFF && head.at(1) and 0xE0 == 0xE0) -> Music.mp3(bytes, found)
            // Older tags sit at the end, behind music this does not recognize.
            else -> Music.id3v1(bytes, found)
        }
        return found.details()
    }

    /** Cameras with an unset clock write zeros or blanks; those are not dates. */
    fun normalizeDate(raw: String): String? {
        val text = raw.trim().trimEnd('\u0000')
        if (text.length < 10) return null
        fun number(from: Int, to: Int): Int? =
            text.substring(from, minOf(to, text.length)).takeIf { part -> part.length == to - from && part.all { it in '0'..'9' } }?.toInt()

        val year = number(0, 4) ?: return null
        val month = number(5, 7) ?: return null
        val day = number(8, 10) ?: return null
        if (text[4].isDigit() || text[7].isDigit() || year == 0 || month !in 1..12 || day !in 1..31) return null
        val date = text.substring(0, 4) + "-" + text.substring(5, 7) + "-" + text.substring(8, 10)
        if (text.length < 19) return date
        val hour = number(11, 13)
        val minute = number(14, 16)
        val second = number(17, 19)
        if (hour == null || minute == null || second == null || hour > 23 || minute > 59 || second > 59) return date
        return date + "T" + text.substring(11, 13) + ":" + text.substring(14, 16) + ":" + text.substring(17, 19)
    }
}

internal class Found {
    var takenAt: String? = null
    var width: Int? = null
    var height: Int? = null
    var artist: String? = null
    var title: String? = null
    var album: String? = null
    var track: Int? = null
    var year: String? = null
    var author: String? = null
    var shot: Shot? = null

    fun details() = FileDetails(
        takenAt = takenAt,
        width = width?.takeIf { it > 0 },
        height = height?.takeIf { it > 0 },
        artist = artist.orNull(),
        title = title.orNull(),
        album = album.orNull(),
        track = track?.takeIf { it > 0 },
        year = year.orNull(),
        author = author.orNull(),
        shot = shot,
    ).takeIf { it != FileDetails() }

    private fun String?.orNull() = this?.trim { it.isWhitespace() || it == '\u0000' }?.ifEmpty { null }

    fun size(width: Int, height: Int) {
        this.width = width
        this.height = height
    }

    /** "3/12" or "3" */
    fun trackFrom(text: String) {
        track = text.trim().takeWhile { it in '0'..'9' }.toIntOrNull() ?: track
    }

    /** "2026" or "2026-07-04" */
    fun yearFrom(text: String) {
        text.trim().take(4).takeIf { it.length == 4 && it.all { ch -> ch in '0'..'9' } && it != "0000" }?.let { year = it }
    }
}

/** Reads through a buffer, so that many small reads do not each go to the disk. */
internal class Window(private val source: ByteSource) {
    val size: Long get() = source.size
    private var start = 0L
    private var buffer = ByteArray(0)

    suspend fun take(offset: Long, length: Int): ByteArray {
        if (offset < 0 || length <= 0 || offset >= size) return ByteArray(0)
        val wanted = minOf(length.toLong(), size - offset, MAX_READ).toInt()
        if (offset < start || offset + wanted > start + buffer.size) {
            buffer = source.read(offset, maxOf(wanted, CHUNK))
            start = offset
        }
        val from = (offset - start).toInt()
        return buffer.copyOfRange(from, minOf(from + wanted, buffer.size))
    }

    private companion object {
        const val CHUNK = 32 * 1024
        /** Nothing worth a name is larger; a damaged length must not fill the memory. */
        const val MAX_READ = 4L * 1024 * 1024
    }
}

internal fun ByteArray.at(i: Int): Int = if (i in indices) this[i].toInt() and 0xFF else 0
internal fun ByteArray.be16(i: Int) = (at(i) shl 8) or at(i + 1)
internal fun ByteArray.be24(i: Int) = (at(i) shl 16) or be16(i + 1)
internal fun ByteArray.be32(i: Int): Long = (be16(i).toLong() shl 16) or be16(i + 2).toLong()
internal fun ByteArray.be64(i: Int): Long = (be32(i) shl 32) or be32(i + 4)
internal fun ByteArray.le32(i: Int): Long = ((at(i + 3).toLong() shl 24) or (at(i + 2).toLong() shl 16) or (at(i + 1).toLong() shl 8) or at(i).toLong())
/** One character per byte. */
internal fun ByteArray.text(from: Int, length: Int): String =
    buildString { for (i in from until minOf(from + length, size)) append((this@text[i].toInt() and 0xFF).toChar()) }
internal fun ByteArray.utf8(from: Int, to: Int): String =
    if (from >= minOf(to, size)) "" else decodeToString(from, minOf(to, size))

private object Images {
    suspend fun jpeg(bytes: Window, base: Long, found: Found) {
        var at = base + 2
        repeat(500) {
            val head = bytes.take(at, 10)
            if (head.size < 4 || head.at(0) != 0xFF) return
            val marker = head.at(1)
            if (marker == 0xFF) {
                at++
                return@repeat
            }
            if (marker == 0xDA || marker == 0xD9) return
            val length = head.be16(2)
            when {
                marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC -> {
                    val frame = bytes.take(at + 5, 4)
                    found.size(frame.be16(2), frame.be16(0))
                }
                marker == 0xE1 && head.text(4, 4) == "Exif" -> tiff(bytes, at + 10, found)
            }
            at += 2 + length
        }
    }

    suspend fun png(bytes: Window, found: Found) {
        var at = 8L
        repeat(2_000) {
            val head = bytes.take(at, 16)
            if (head.size < 12) return
            when (head.text(4, 4)) {
                "IHDR" -> found.size(head.be32(8).toInt(), head.be32(12).toInt())
                "eXIf" -> tiff(bytes, at + 8, found)
                "IEND" -> return
            }
            at += 12 + head.be32(0)
        }
    }

    suspend fun webp(bytes: Window, found: Found) {
        var at = 12L
        repeat(500) {
            val head = bytes.take(at, 30)
            if (head.size < 8) return
            when (head.text(0, 4)) {
                "VP8X" -> found.size(1 + (head.at(12) or (head.at(13) shl 8) or (head.at(14) shl 16)), 1 + (head.at(15) or (head.at(16) shl 8) or (head.at(17) shl 16)))
                "VP8 " -> if (found.width == null) {
                    found.size((head.at(14) or (head.at(15) shl 8)) and 0x3FFF, (head.at(16) or (head.at(17) shl 8)) and 0x3FFF)
                }
                "VP8L" -> if (found.width == null) {
                    val bits = head.le32(9)
                    found.size(1 + (bits and 0x3FFF).toInt(), 1 + ((bits shr 14) and 0x3FFF).toInt())
                }
                "EXIF" -> tiff(bytes, if (head.text(8, 4) == "Exif") at + 14 else at + 8, found)
            }
            val length = head.le32(4)
            at += 8 + length + (length and 1)
        }
    }

    /** The block of tags that cameras write, inside another format or as a file of its own. */
    suspend fun tiff(bytes: Window, base: Long, found: Found, isWholeFile: Boolean = false) {
        val head = bytes.take(base, 8)
        if (head.size < 8) return
        val little = head.text(0, 2) == "II"
        if (!little && head.text(0, 2) != "MM") return
        fun u16(b: ByteArray, i: Int) = if (little) b.at(i) or (b.at(i + 1) shl 8) else b.be16(i)
        fun u32(b: ByteArray, i: Int) = if (little) b.le32(i) else b.be32(i)

        var changed: String? = null
        var digitized: String? = null
        var original: String? = null
        var width: Int? = null
        var height: Int? = null
        var shot = Shot()

        suspend fun directory(offset: Long, isExif: Boolean) {
            val count = u16(bytes.take(base + offset, 2), 0)
            if (count !in 1..1_000) return
            val entries = bytes.take(base + offset + 2, count * 12)
            var exifAt = 0L
            var isThumbnail = false
            for (n in 0 until entries.size / 12) {
                val i = n * 12
                val tag = u16(entries, i)
                val type = u16(entries, i + 2)
                fun number() = if (type == 3) u16(entries, i + 8) else u32(entries, i + 8).toInt()
                suspend fun date() = DetailsReader.normalizeDate(bytes.take(base + u32(entries, i + 8), 19).text(0, 19))
                suspend fun text(): String? {
                    val length = u32(entries, i + 4).coerceAtMost(256).toInt()
                    val from = if (length <= 4) entries.copyOfRange(i + 8, i + 8 + length) else bytes.take(base + u32(entries, i + 8), length)
                    return from.text(0, length).substringBefore('\u0000').trim().ifEmpty { null }
                }
                suspend fun fraction(): Pair<Long, Long>? {
                    val parts = bytes.take(base + u32(entries, i + 8), 8)
                    return (u32(parts, 0) to u32(parts, 4)).takeIf { it.first > 0 && it.second > 0 }
                }
                when (tag) {
                    0x0110 -> if (!isExif) shot = shot.copy(camera = text())
                    0xA434 -> if (isExif) shot = shot.copy(lens = text())
                    0x8827 -> if (isExif) shot = shot.copy(iso = number().takeIf { it > 0 }?.toString())
                    0x829D -> if (isExif) shot = shot.copy(aperture = fraction()?.let { (n, d) -> "f" + short(n.toDouble() / d) })
                    0x920A -> if (isExif) shot = shot.copy(focalLength = fraction()?.let { (n, d) -> short(n.toDouble() / d) + "mm" })
                    0x829A -> if (isExif) shot = shot.copy(exposure = fraction()?.let { (n, d) -> if (n >= d) short(n.toDouble() / d) + "s" else "1-${(d.toDouble() / n).roundToLong()}s" })
                    0x0132 -> if (!isExif) changed = date()
                    0x00FE -> if (!isExif) isThumbnail = number() and 1 != 0
                    0x8769 -> if (!isExif) exifAt = u32(entries, i + 8)
                    0x0100 -> if (!isExif && isWholeFile) width = number()
                    0x0101 -> if (!isExif && isWholeFile) height = number()
                    0x9003 -> if (isExif) original = date()
                    0x9004 -> if (isExif) digitized = date()
                    0xA002 -> if (isExif) width = number()
                    0xA003 -> if (isExif) height = number()
                }
            }
            // Camera raw files begin with a small picture and hide the real size further down.
            if (isThumbnail) {
                width = null
                height = null
            }
            if (exifAt > 0 && !isExif) directory(exifAt, isExif = true)
        }
        directory(u32(head, 4), isExif = false)

        found.takenAt = original ?: digitized ?: changed ?: found.takenAt
        if (found.width == null && width != null && height != null) found.size(width!!, height!!)
        if (shot != Shot()) found.shot = shot
    }

    /** With one digit behind the point, if it is needed. */
    private fun short(number: Double): String = (number * 10).roundToLong().let { if (it % 10 == 0L) "${it / 10}" else "${it / 10}.${it % 10}" }
}

/** The family of formats made of nested boxes: HEIC photos, MP4 and MOV videos, M4A music. */
private class Boxes(private val bytes: Window, private val found: Found, private val utcOffset: (Long) -> Long) {
    private class Box(val type: String, val start: Long, val end: Long)

    private suspend fun children(from: Long, to: Long): List<Box> {
        val boxes = mutableListOf<Box>()
        var at = from
        while (at + 8 <= to && boxes.size < 2_000) {
            val head = bytes.take(at, 16)
            if (head.size < 8) break
            val short = head.be32(0)
            val length = when (short) {
                0L -> to - at
                1L -> head.be64(8)
                else -> short
            }
            val content = if (short == 1L) 16 else 8
            if (length < content || at + length > to) break
            boxes += Box(head.text(4, 4), at + content, at + length)
            at += length
        }
        return boxes
    }

    private suspend fun Box.all() = bytes.take(start, (end - start).coerceAtMost(4L * 1024 * 1024).toInt())

    suspend fun read() {
        for (box in children(0, bytes.size)) {
            when (box.type) {
                "meta" -> photo(box)
                "moov" -> movie(box)
            }
        }
    }

    private suspend fun photo(meta: Box) {
        val parts = children(meta.start + 4, meta.end)
        parts.firstOrNull { it.type == "iprp" }?.let { properties ->
            val container = children(properties.start, properties.end).firstOrNull { it.type == "ipco" } ?: return@let
            // Large photos are made of tiles; the size of the whole is the largest one.
            children(container.start, container.end).filter { it.type == "ispe" }
                .map { it.all() }
                .maxByOrNull { it.be32(4) * it.be32(8) }
                ?.let { found.size(it.be32(4).toInt(), it.be32(8).toInt()) }
        }
        val info = parts.firstOrNull { it.type == "iinf" } ?: return
        val version = bytes.take(info.start, 1).at(0)
        val exifId = children(info.start + if (version == 0) 6 else 8, info.end).firstNotNullOfOrNull { entry ->
            val e = entry.all()
            val wide = e.at(0) >= 3
            val id = if (wide) e.be32(4) else e.be16(4).toLong()
            id.takeIf { e.at(0) >= 2 && e.text(if (wide) 10 else 8, 4) == "Exif" }
        } ?: return
        val at = parts.firstOrNull { it.type == "iloc" }?.let { locationOf(exifId, it.all()) } ?: return
        // The tags follow a number that says how much to skip before them.
        val skip = bytes.take(at, 4).be32(0)
        Images.tiff(bytes, at + 4 + skip, found)
    }

    /** Where in the file an item begins. */
    private fun locationOf(id: Long, b: ByteArray): Long? {
        val version = b.at(0)
        val offsetSize = b.at(4) shr 4
        val lengthSize = b.at(4) and 15
        val baseSize = b.at(5) shr 4
        val indexSize = if (version > 0) b.at(5) and 15 else 0
        var i = 6
        fun number(size: Int): Long {
            val value = when (size) {
                4 -> b.be32(i)
                8 -> b.be64(i)
                2 -> b.be16(i).toLong()
                else -> 0L
            }
            i += size
            return value
        }
        val count = number(if (version < 2) 2 else 4)
        for (n in 0 until count) {
            if (i >= b.size) return null
            val item = number(if (version < 2) 2 else 4)
            val method = if (version > 0) number(2).toInt() and 15 else 0
            number(2)
            val base = number(baseSize)
            val extents = number(2)
            var first: Long? = null
            for (e in 0 until extents) {
                if (i >= b.size) return null
                number(indexSize)
                val offset = number(offsetSize)
                number(lengthSize)
                if (first == null) first = offset
            }
            if (item == id) return first?.let { base + it }?.takeIf { method == 0 }
        }
        return null
    }

    private suspend fun movie(moov: Box) {
        val parts = children(moov.start, moov.end)
        parts.firstOrNull { it.type == "mvhd" }?.let { header ->
            val b = header.all()
            val sinceMac = if (b.at(0) == 1) b.be64(4) else b.be32(4)
            val millis = (sinceMac - SECONDS_1904_TO_1970) * 1000
            // Many programs leave the date empty, which would read as 1904.
            if (millis > 0) found.takenAt = DateFormatter.iso(millis + utcOffset(millis))
        }
        for (track in parts) {
            if (track.type != "trak") continue
            val header = children(track.start, track.end).firstOrNull { it.type == "tkhd" }?.all() ?: continue
            val at = if (header.at(0) == 1) 88 else 76
            val width = header.be16(at)
            val height = header.be16(at + 4)
            if (width > (found.width ?: 0)) found.size(width, height)
        }
        for (part in parts) {
            when (part.type) {
                "udta" -> children(part.start, part.end).firstOrNull { it.type == "meta" }?.let { songTags(it) }
                "meta" -> phoneTags(part)
            }
        }
    }

    private suspend fun valueOf(entry: Box): ByteArray? = children(entry.start, entry.end).firstOrNull { it.type == "data" }?.all()

    private suspend fun songTags(meta: Box) {
        val list = children(meta.start + 4, meta.end).firstOrNull { it.type == "ilst" } ?: return
        for (entry in children(list.start, list.end)) {
            val name = entry.type
            if (name != "\u00A9nam" && name != "\u00A9ART" && name != "\u00A9alb" && name != "\u00A9day" && name != "trkn") continue
            val data = valueOf(entry) ?: continue
            val text = data.utf8(8, data.size)
            when (name) {
                "\u00A9nam" -> found.title = text
                "\u00A9ART" -> found.artist = text
                "\u00A9alb" -> found.album = text
                "\u00A9day" -> found.yearFrom(text)
                "trkn" -> found.track = data.be16(10)
            }
        }
        // A song has a date of purchase or encoding, not of recording.
        found.takenAt = null
    }

    /** Phones also note the local time of a video, which beats the clock in UTC. */
    private suspend fun phoneTags(meta: Box) {
        val parts = children(meta.start, meta.end).ifEmpty { children(meta.start + 4, meta.end) }
        val keys = parts.firstOrNull { it.type == "keys" }?.all() ?: return
        var at = 8
        var index = 1
        var wanted = 0
        while (at + 8 <= keys.size) {
            val length = keys.be32(at).toInt()
            if (length < 8) break
            if (keys.text(at + 8, length - 8) == "com.apple.quicktime.creationdate") wanted = index
            index++
            at += length
        }
        val list = parts.firstOrNull { it.type == "ilst" } ?: return
        for (entry in children(list.start, list.end)) {
            val number = entry.type.fold(0L) { sum, ch -> (sum shl 8) or ch.code.toLong() }
            if (wanted == 0 || number != wanted.toLong()) continue
            val data = valueOf(entry) ?: continue
            DetailsReader.normalizeDate(data.utf8(8, data.size))?.let { found.takenAt = it }
        }
    }

    private companion object {
        const val SECONDS_1904_TO_1970 = 2_082_844_800L
    }
}

private object Music {
    suspend fun mp3(bytes: Window, found: Found) {
        val head = bytes.take(0, 10)
        if (head.text(0, 3) == "ID3") id3v2(bytes, head, found)
        if (found.title == null || found.artist == null) id3v1(bytes, found)
    }

    private fun ByteArray.syncSafe(i: Int) = (at(i) shl 21) or (at(i + 1) shl 14) or (at(i + 2) shl 7) or at(i + 3)

    private suspend fun id3v2(bytes: Window, head: ByteArray, found: Found) {
        val version = head.at(3)
        val end = 10L + head.syncSafe(6)
        val old = version == 2
        var at = 10L
        if (head.at(5) and 0x40 != 0 && !old) {
            val extra = bytes.take(at, 4)
            at += if (version >= 4) extra.syncSafe(0).toLong() else extra.be32(0) + 4
        }
        repeat(1_000) {
            val frame = bytes.take(at, 10)
            if (at + 10 > end || frame.size < 10 || frame.at(0) == 0) return
            val id = frame.text(0, if (old) 3 else 4)
            val length = when {
                old -> frame.be24(3)
                version >= 4 -> frame.syncSafe(4)
                else -> frame.be32(4).toInt()
            }
            val content = at + if (old) 6 else 10
            if (length <= 0 || content + length > end) return
            if (id[0] == 'T' && length < 64 * 1024) {
                val value = textOf(bytes.take(content, length))
                when (id) {
                    "TIT2", "TT2" -> found.title = value
                    "TPE1", "TP1" -> found.artist = value
                    "TALB", "TAL" -> found.album = value
                    "TRCK", "TRK" -> found.trackFrom(value)
                    "TYER", "TYE", "TDRC" -> found.yearFrom(value)
                }
            }
            at = content + length
        }
    }

    /** The first byte says how the text is written; several values are separated by zeros. */
    private fun textOf(b: ByteArray): String = when (b.at(0)) {
        1, 2 -> {
            val little = b.at(1) == 0xFF && b.at(2) == 0xFE
            val from = if (b.at(0) == 1 && (little || b.at(1) == 0xFE)) 3 else 1
            buildString {
                for (i in from until b.size - 1 step 2) append((if (little) b.at(i) or (b.at(i + 1) shl 8) else b.be16(i)).toChar())
            }
        }
        3 -> b.utf8(1, b.size)
        else -> b.text(1, b.size)
    }.trimEnd('\u0000').replace("\u0000", ", ")

    suspend fun id3v1(bytes: Window, found: Found) {
        val b = bytes.take(bytes.size - 128, 128)
        if (b.text(0, 3) != "TAG") return
        fun field(from: Int, length: Int) = b.text(from, length).substringBefore('\u0000').trim().ifEmpty { null }
        found.title = found.title ?: field(3, 30)
        found.artist = found.artist ?: field(33, 30)
        found.album = found.album ?: field(63, 30)
        if (found.year == null) found.yearFrom(b.text(93, 4))
        if (found.track == null && b.at(125) == 0) found.track = b.at(126)
    }

    suspend fun flac(bytes: Window, found: Found) {
        var at = 4L
        repeat(200) {
            val head = bytes.take(at, 4)
            if (head.size < 4) return
            val length = head.be24(1)
            if (head.at(0) and 0x7F == 4) {
                comments(bytes.take(at + 4, length), 0, found)
                return
            }
            if (head.at(0) and 0x80 != 0) return
            at += 4 + length
        }
    }

    /** The tags are the second packet, which may be spread over several pages. */
    suspend fun ogg(bytes: Window, found: Found) {
        var at = 0L
        var packet = 0
        var collected = ByteArray(0)
        repeat(200) {
            val head = bytes.take(at, 27)
            if (head.text(0, 4) != "OggS") return
            val lengths = bytes.take(at + 27, head.at(26))
            var content = at + 27 + lengths.size
            for (part in lengths) {
                val length = part.toInt() and 0xFF
                if (packet == 1) collected += bytes.take(content, length)
                content += length
                if (length < 255 && packet++ == 1) {
                    val skip = if (collected.text(0, 8) == "OpusTags") 8 else 7
                    comments(collected, skip, found)
                    return
                }
            }
            at = content
        }
    }

    private fun comments(b: ByteArray, from: Int, found: Found) {
        var at = from + 4 + b.le32(from).toInt()
        val count = b.le32(at)
        at += 4
        for (n in 0 until count) {
            val length = b.le32(at).toInt()
            if (at < 0 || length < 0 || at + 4 + length > b.size) return
            val entry = b.utf8(at + 4, at + 4 + minOf(length, 64 * 1024))
            val value = entry.substringAfter('=', "")
            when (entry.substringBefore('=').uppercase()) {
                "TITLE" -> found.title = value
                "ARTIST" -> found.artist = found.artist?.let { "$it, $value" } ?: value
                "ALBUM" -> found.album = value
                "TRACKNUMBER" -> found.trackFrom(value)
                "DATE", "YEAR" -> found.yearFrom(value)
            }
            at += 4 + length
        }
    }
}
