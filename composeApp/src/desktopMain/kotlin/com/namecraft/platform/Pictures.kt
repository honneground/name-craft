package com.namecraft.platform

import androidx.compose.ui.graphics.asComposeImageBitmap
import kotlin.math.roundToInt
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect

actual fun decodePicture(bytes: ByteArray, maxSide: Int): Picture? {
    val image = try {
        val codec = Codec.makeFromData(Data.makeFromBytes(bytes))
        val pixels = codec.width.toLong() * codec.height
        codec.close()
        if (pixels > MAX_PICTURE_PIXELS) return null
        Image.makeFromEncoded(bytes)
    } catch (_: Exception) {
        return null
    }
    try {
        val scale = (maxSide.toFloat() / maxOf(image.width, image.height)).coerceAtMost(1f)
        val width = (image.width * scale).roundToInt().coerceAtLeast(1)
        val height = (image.height * scale).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap()
        if (!bitmap.allocPixels(ImageInfo.makeN32Premul(width, height))) return null
        val canvas = Canvas(bitmap)
        canvas.drawImageRect(
            image,
            Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
            Rect.makeWH(width.toFloat(), height.toFloat()),
            FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR),
            null,
            true,
        )
        canvas.close()
        bitmap.setImmutable()
        return Picture(bitmap.asComposeImageBitmap(), image.width, image.height)
    } finally {
        image.close()
    }
}
