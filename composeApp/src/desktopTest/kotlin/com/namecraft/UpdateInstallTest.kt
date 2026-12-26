package com.namecraft

import com.namecraft.engine.UpdateSource
import com.namecraft.engine.UpdateStatus
import com.namecraft.platform.DesktopStorage
import com.namecraft.platform.HttpReply
import com.namecraft.platform.InstallException
import com.namecraft.platform.InstallFailure
import com.namecraft.platform.InstallStep
import com.namecraft.platform.UpdateDownload
import com.namecraft.platform.UpdateInstaller
import com.namecraft.state.UpdateChecker
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateInstallTest {
    private val root = Files.createTempDirectory("namecraft-inst-").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val keys = newKeys()
    private val content = Random(1).nextBytes(700_000)
    private val name = "NameCraft-0.2.0-android.apk"
    private val served = mutableMapOf<String, ByteArray>()
    private val ranges = mutableListOf<String?>()

    /** Breaks off after this many bytes. */
    private var limit = Int.MAX_VALUE
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            val body = served[exchange.requestURI.path.substringAfterLast('/')]
            val range = exchange.requestHeaders.getFirst("Range")
            if (exchange.requestURI.path.endsWith(".apk")) ranges += range
            val from = range?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
            exchange.use {
                when {
                    body == null -> it.sendResponseHeaders(404, -1)
                    from >= body.size -> it.sendResponseHeaders(416, -1)
                    else -> {
                        it.sendResponseHeaders(if (range == null) 200 else 206, (body.size - from).toLong())
                        it.responseBody.write(body, from, minOf(body.size - from, limit))
                    }
                }
            }
        }
        start()
    }
    private val directory = File(root, "updates")
    private val download = UpdateDownload(directory, source(keys))

    @AfterTest
    fun cleanUp() {
        server.stop(0)
        scope.cancel()
        root.deleteRecursively()
    }

    private fun newKeys(): KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()

    private fun source(keys: KeyPair) =
        UpdateSource(downloads = "http://127.0.0.1:${server.address.port}", publicKey = Base64.getEncoder().encodeToString(keys.public.encoded))

    private fun publish(file: ByteArray = content, listed: ByteArray = file, fileName: String = name, signer: KeyPair = keys) {
        val sum = MessageDigest.getInstance("SHA-256").digest(listed).joinToString("") { "%02x".format(it) }
        val sums = "${"0".repeat(64)}  other.zip\n$sum  $fileName\n".encodeToByteArray()
        val signature = Signature.getInstance("SHA256withRSA").run {
            initSign(signer.private)
            update(sums)
            sign()
        }
        served[name] = file
        served["SHA256SUMS.txt"] = sums
        served["SHA256SUMS.txt.sig"] = (Base64.getEncoder().encodeToString(signature) + "\n").encodeToByteArray()
    }

    private suspend fun fails(from: UpdateDownload = download) =
        assertFailsWith<InstallException> { from.fetch("0.2.0", name) {} }.reason

    @Test
    fun aSignedFileArrivesWithItsProgress() = runBlocking {
        publish()
        File(directory, "NameCraft-0.1.9-android.apk").apply { parentFile.mkdirs() }.writeText("old")
        val steps = mutableListOf<InstallStep>()
        assertContentEquals(content, download.fetch("0.2.0", name) { steps += it }.readBytes())
        assertEquals(InstallStep.Downloading(0, content.size.toLong()), steps.first())
        assertEquals(InstallStep.Verifying, steps.last())
        assertEquals(listOf(name), directory.list()!!.toList())
        // It is there now, so it does not come again.
        download.fetch("0.2.0", name) {}
        assertEquals(1, ranges.size)
    }

    @Test
    fun nothingWithoutTheRightSignatureStays() = runBlocking {
        publish(signer = newKeys())
        assertEquals(InstallFailure.UNTRUSTED, fails())
        assertEquals(0, ranges.size, "not even downloaded")
        publish(file = Random(2).nextBytes(content.size), listed = content)
        assertEquals(InstallFailure.UNTRUSTED, fails())
        publish(fileName = "NameCraft-0.1.0-android.apk")
        assertEquals(InstallFailure.UNTRUSTED, fails())
        publish()
        served["SHA256SUMS.txt.sig"] = "no Base64 !".encodeToByteArray()
        assertEquals(InstallFailure.UNTRUSTED, fails())
        served -= "SHA256SUMS.txt.sig"
        assertEquals(InstallFailure.DOWNLOAD, fails())
        assertTrue(directory.list().orEmpty().isEmpty())
        // The key in the app can be read at all.
        publish()
        assertEquals(InstallFailure.UNTRUSTED, fails(UpdateDownload(directory, UpdateSource(downloads = source(keys).downloads))))
    }

    @Test
    fun anInterruptedDownloadGoesOn() = runBlocking {
        publish()
        limit = 300_000
        assertEquals(InstallFailure.DOWNLOAD, fails())
        val before = File(directory, "$name.part").length()
        assertTrue(before in 1 until content.size)
        limit = Int.MAX_VALUE
        assertContentEquals(content, download.fetch("0.2.0", name) {}.readBytes())
        assertEquals(listOf(null, "bytes=$before-"), ranges)
        // A complete part that was never checked, and one of another file with the same name.
        for (part in listOf(content, Random(3).nextBytes(content.size))) {
            directory.deleteRecursively()
            File(directory, "$name.part").apply { parentFile.mkdirs() }.writeBytes(part)
            if (part === content) download.fetch("0.2.0", name) {} else assertEquals(InstallFailure.UNTRUSTED, fails())
        }
        assertContentEquals(content, download.fetch("0.2.0", name) {}.readBytes())
    }

    private class Installer(var allowed: Boolean = true) : UpdateInstaller {
        var gate = CompletableDeferred(Unit)
        var isThere = false
        var isClean = false
        override val canInstall = true
        override fun hasDownload(version: String) = isThere
        override fun cleanUp() {
            isClean = true
        }
        override suspend fun install(version: String) = if (allowed) InstallStep.Confirming else InstallStep.NeedsPermission
        override suspend fun download(version: String, onStep: (InstallStep) -> Unit) {
            gate.await()
            isThere = true
        }
    }

    private fun checker(installer: Installer, version: String = "0.1.6") =
        UpdateChecker(scope, DesktopStorage(root), version, isWeb = false, installer = installer) {
            HttpReply(200, """{"tag_name":"v0.2.0","html_url":"","body":"- New"}""")
        }

    private suspend fun UpdateChecker.waitFor(step: InstallStep) = withTimeout(5_000) { state.first { it.install == step } }

    private suspend fun UpdateChecker.found() = also {
        check()
        withTimeout(5_000) { state.first { it.status is UpdateStatus.Available } }
    }

    @Test
    fun aDownloadCanBeCanceledAndStartedAgain() = runBlocking {
        val installer = Installer().apply { gate = CompletableDeferred() }
        val c = checker(installer).found()
        c.install()
        c.dismiss()
        assertTrue(c.state.value.isShown, "it must not close the app out of the blue")
        c.cancelInstall()
        assertEquals(InstallStep.NotStarted, c.state.value.install)
        installer.gate = CompletableDeferred(Unit)
        c.install()
        c.waitFor(InstallStep.Confirming)
        c.dismiss()
        assertEquals(false to InstallStep.NotStarted, c.state.value.isShown to c.state.value.install)
    }

    @Test
    fun thePermissionLeadsOnEvenWhenItEndsTheApp() = runBlocking {
        val installer = Installer(allowed = false)
        val c = checker(installer).found()
        c.install()
        c.waitFor(InstallStep.NeedsPermission)
        delay(50)
        installer.allowed = true
        c.onReturn()
        c.waitFor(InstallStep.Confirming)

        installer.allowed = false
        c.install()
        c.waitFor(InstallStep.NeedsPermission)
        delay(50)
        installer.allowed = true
        checker(installer).run {
            resume()
            assertTrue(waitFor(InstallStep.Confirming).isShown)
        }
        // From now on it is only offered.
        checker(installer).run {
            resume()
            assertEquals(InstallStep.NotStarted, state.value.install)
            assertTrue(state.value.isAnnounced)
            assertEquals("0.2.0", assertIs<UpdateStatus.Available>(state.value.status).version)
        }
        assertFalse(installer.isClean)
        checker(installer, "0.2.0").run {
            resume()
            withTimeout(5_000) { while (!installer.isClean) delay(10) }
            assertEquals(UpdateStatus.NotChecked, state.value.status)
        }
    }
}
