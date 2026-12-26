package com.namecraft.platform

import com.namecraft.engine.UpdateSource
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Fetches a file of a release into [directory], which holds nothing else. The list of checksums has
 * to carry the signature of the project, and the file has to match the list.
 */
class UpdateDownload(private val directory: File, private val source: UpdateSource) {
    fun file(name: String) = File(directory, name)

    fun clear() {
        directory.deleteRecursively()
    }

    /** Throws an [InstallException]. */
    suspend fun fetch(version: String, name: String, onStep: (InstallStep) -> Unit): File = withContext(Dispatchers.IO) {
        try {
            val address = "${source.downloads}/v$version"
            val sums = open("$address/$SUMS").use { it.inputStream.readSmall() }
            val signature = open("$address/$SUMS.sig").use { it.inputStream.readSmall() }
            if (!isSigned(sums, signature)) throw InstallException(InstallFailure.UNTRUSTED)
            // The name holds the version, so an older list with its own valid signature does not get through.
            val expected = checksum(sums.decodeToString(), name) ?: throw InstallException(InstallFailure.UNTRUSTED)

            directory.mkdirs()
            val file = file(name)
            val part = file("$name.part")
            for (other in directory.listFiles().orEmpty()) if (other != file && other != part) other.deleteRecursively()
            if (file.isFile && sha256(file) == expected) return@withContext file

            download("$address/$name", part, onStep)
            onStep(InstallStep.Verifying)
            if (sha256(part) != expected) {
                part.delete()
                throw InstallException(InstallFailure.UNTRUSTED)
            }
            file.delete()
            if (!part.renameTo(file)) throw IOException("Cannot rename $part")
            file
        } catch (e: IOException) {
            throw InstallException(InstallFailure.DOWNLOAD, e)
        }
    }

    /** Adds to what an interrupted download has left in [part], if the server goes along with that. */
    private suspend fun download(url: String, part: File, onStep: (InstallStep) -> Unit) {
        val before = part.length()
        open(url, from = before).use { connection ->
            val goesOn = connection.responseCode == HttpURLConnection.HTTP_PARTIAL
            var done = if (goesOn) before else 0
            // The part may be complete already.
            if (connection.responseCode == RANGE_NOT_SATISFIABLE) return
            val total = connection.getHeaderField("Content-Length")?.toLongOrNull()?.let { it + done } ?: 0
            onStep(InstallStep.Downloading(done, total))
            FileOutputStream(part, goesOn).use { output ->
                val input = connection.inputStream
                val buffer = ByteArray(64 * 1024)
                var shown = System.nanoTime()
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    done += count
                    if (System.nanoTime() - shown > 80_000_000) {
                        shown = System.nanoTime()
                        onStep(InstallStep.Downloading(done, total))
                    }
                }
            }
            // A connection that breaks may look like the end of the file.
            if (done < total) throw IOException("Only $done of $total bytes")
        }
    }

    private fun open(url: String, from: Long = 0): HttpURLConnection {
        @Suppress("DEPRECATION")
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        connection.useCaches = false
        connection.setRequestProperty("User-Agent", "NameCraft")
        // A compressed answer would have another length than the file.
        connection.setRequestProperty("Accept-Encoding", "identity")
        if (from > 0) connection.setRequestProperty("Range", "bytes=$from-")
        val status = connection.responseCode
        if (status in 200..299 || (from > 0 && status == RANGE_NOT_SATISFIABLE)) return connection
        connection.disconnect()
        throw IOException("Status $status for $url")
    }

    private inline fun <T> HttpURLConnection.use(block: (HttpURLConnection) -> T): T = try {
        block(this)
    } finally {
        disconnect()
    }

    private fun InputStream.readSmall(): ByteArray {
        val bytes = ByteArray(MAX_LIST + 1)
        var size = 0
        while (size < bytes.size) {
            val count = read(bytes, size, bytes.size - size)
            if (count < 0) return bytes.copyOf(size)
            size += count
        }
        throw IOException("Too long")
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun isSigned(content: ByteArray, signature: ByteArray): Boolean = try {
        val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.decode(source.publicKey)))
        Signature.getInstance("SHA256withRSA").run {
            initVerify(key)
            update(content)
            verify(Base64.decode(signature.decodeToString().trim()))
        }
    } catch (_: GeneralSecurityException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }

    private fun checksum(sums: String, name: String): String? = sums.lineSequence()
        .map { it.trim().split(Regex("\\s+\\*?"), limit = 2) }
        .firstOrNull { it.size == 2 && it[1] == name }?.first()
        ?.takeIf { Regex("[0-9a-f]{64}").matches(it) }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val SUMS = "SHA256SUMS.txt"
        const val MAX_LIST = 64 * 1024
        const val RANGE_NOT_SATISFIABLE = 416
    }
}
