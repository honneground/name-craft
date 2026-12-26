package com.namecraft.platform

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayInputStream

actual fun decodePicture(bytes: ByteArray, maxSide: Int): Picture? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val width = bounds.outWidth
    val height = bounds.outHeight
    if (width <= 0 || height <= 0 || width.toLong() * height > MAX_PICTURE_PIXELS) return null
    var sample = 1
    while (maxOf(width, height) / (sample * 2) >= maxSide) sample *= 2
    val stored = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null

    // Phones store photos as the sensor sees them, with a note on how to turn them.
    val orientation = try {
        ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (_: Exception) {
        ExifInterface.ORIENTATION_NORMAL
    }
    val turn = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> turn.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> turn.postRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> turn.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> turn.apply { postRotate(90f); postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_90 -> turn.postRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> turn.apply { postRotate(270f); postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_270 -> turn.postRotate(270f)
    }
    val upright = if (turn.isIdentity) stored else Bitmap.createBitmap(stored, 0, 0, stored.width, stored.height, turn, true)
    val isTurned = orientation in ExifInterface.ORIENTATION_TRANSPOSE..ExifInterface.ORIENTATION_ROTATE_270
    return Picture(upright.asImageBitmap(), if (isTurned) height else width, if (isTurned) width else height)
}
