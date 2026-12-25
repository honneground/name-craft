package com.namecraft.platform

import com.drew.imaging.ImageMetadataReader
import com.drew.metadata.exif.ExifIFD0Directory
import com.drew.metadata.exif.ExifSubIFDDirectory
import com.drew.metadata.jpeg.JpegDirectory
import com.drew.metadata.png.PngDirectory
import java.nio.file.Path

data class ImageMetadata(
    val exifDate: String? = null,
    val width: Int? = null,
    val height: Int? = null,
)

object DesktopMetadataExtractor {
    private val imageExtensions = setOf(
        "jpg", "jpeg", "png", "heic", "heif", "webp", "tif", "tiff", "dng", "cr2", "nef", "arw",
    )

    private val datePrefix = Regex("""^(\d{4})[:/.-](\d{2})[:/.-](\d{2})""")

    /** Cameras with an unset clock write zeros or blanks; those are not dates. */
    internal fun normalizeDate(raw: String): String? {
        val (year, month, day) = datePrefix.find(raw.trim())?.destructured ?: return null
        val valid = year != "0000" && month.toInt() in 1..12 && day.toInt() in 1..31
        return if (valid) "$year-$month-$day" else null
    }

    fun extract(path: Path): ImageMetadata? {
        val fileName = path.fileName?.toString() ?: return null
        val dot = fileName.lastIndexOf('.')
        if (dot <= 0) return null
        val ext = fileName.substring(dot + 1).lowercase()
        if (ext !in imageExtensions) return null

        return try {
            val metadata = ImageMetadataReader.readMetadata(path.toFile())
            val subIfd = metadata.getFirstDirectoryOfType(ExifSubIFDDirectory::class.java)
            val ifd0 = metadata.getFirstDirectoryOfType(ExifIFD0Directory::class.java)
            val rawDate = subIfd?.getString(ExifSubIFDDirectory.TAG_DATETIME_ORIGINAL)
                ?: subIfd?.getString(ExifSubIFDDirectory.TAG_DATETIME_DIGITIZED)
                ?: ifd0?.getString(ExifIFD0Directory.TAG_DATETIME)
            val exifDate = rawDate?.let(::normalizeDate)

            var width: Int? = null
            var height: Int? = null

            val jpegDir = metadata.getFirstDirectoryOfType(JpegDirectory::class.java)
            if (jpegDir != null) {
                width = jpegDir.imageWidth.takeIf { it > 0 }
                height = jpegDir.imageHeight.takeIf { it > 0 }
            }
            if (width == null || height == null) {
                val pngDir = metadata.getFirstDirectoryOfType(PngDirectory::class.java)
                if (pngDir != null) {
                    if (pngDir.containsTag(PngDirectory.TAG_IMAGE_WIDTH)) {
                        width = pngDir.getInt(PngDirectory.TAG_IMAGE_WIDTH).takeIf { it > 0 }
                    }
                    if (pngDir.containsTag(PngDirectory.TAG_IMAGE_HEIGHT)) {
                        height = pngDir.getInt(PngDirectory.TAG_IMAGE_HEIGHT).takeIf { it > 0 }
                    }
                }
            }
            if (width == null || height == null) {
                subIfd?.let {
                    if (it.containsTag(ExifSubIFDDirectory.TAG_EXIF_IMAGE_WIDTH)) {
                        width = width ?: it.getInt(ExifSubIFDDirectory.TAG_EXIF_IMAGE_WIDTH).takeIf { v -> v > 0 }
                    }
                    if (it.containsTag(ExifSubIFDDirectory.TAG_EXIF_IMAGE_HEIGHT)) {
                        height = height ?: it.getInt(ExifSubIFDDirectory.TAG_EXIF_IMAGE_HEIGHT).takeIf { v -> v > 0 }
                    }
                }
            }

            if (exifDate == null && width == null && height == null) null
            else ImageMetadata(exifDate = exifDate, width = width, height = height)
        } catch (_: Throwable) {
            null
        }
    }
}
