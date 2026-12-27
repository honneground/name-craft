package com.namecraft.platform

import java.io.InputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Hands out everything in this stream, and stops at once when nobody waits for it any more. */
internal suspend fun InputStream.readParts(onPart: suspend (bytes: ByteArray, length: Int) -> Unit) {
    val buffer = ByteArray(256 * 1024)
    while (true) {
        currentCoroutineContext().ensureActive()
        val count = read(buffer)
        if (count < 0) return
        onPart(buffer, count)
    }
}
