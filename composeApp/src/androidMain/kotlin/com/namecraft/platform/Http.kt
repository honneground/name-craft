package com.namecraft.platform

import android.util.Log
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

actual suspend fun httpGet(url: String): HttpReply = withContext(Dispatchers.IO) {
    @Suppress("DEPRECATION")
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.useCaches = false
        // The usual one tells the version of the system, which is nobody's business.
        connection.setRequestProperty("User-Agent", "NameCraft")
        connection.setRequestProperty("Accept", "application/json")
        val status = connection.responseCode
        val body = if (status == 200) connection.inputStream.use { it.readBytes().decodeToString() } else ""
        HttpReply(status, body)
    } catch (e: IOException) {
        // The screen only says that there was no answer.
        Log.i("NameCraft", "No answer from ${connection.url.host}", e)
        throw e
    } finally {
        connection.disconnect()
    }
}

actual fun reloadApp() = Unit
