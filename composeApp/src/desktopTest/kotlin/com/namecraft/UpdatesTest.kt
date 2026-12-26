package com.namecraft

import com.namecraft.engine.UpdateFailure
import com.namecraft.engine.UpdateStatus
import com.namecraft.engine.Updates
import com.namecraft.platform.DesktopStorage
import com.namecraft.platform.HttpReply
import com.namecraft.state.UpdateChecker
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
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
class UpdatesTest {
    private val root = Files.createTempDirectory("namecraft-upd-").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val asked = mutableListOf<String>()

    @AfterTest
    fun cleanUp() {
        scope.cancel()
        root.deleteRecursively()
    }

    private fun checker(isWeb: Boolean = false, reply: suspend () -> HttpReply) =
        UpdateChecker(scope, DesktopStorage(root), "0.1.2", isWeb) {
            asked += it
            reply()
        }

    private suspend fun UpdateChecker.result() = withTimeout(5_000) {
        state.first { it.status != UpdateStatus.Checking && it.status != UpdateStatus.NotChecked }
    }

    private fun release(tag: String, url: String = "https://github.com/honneground/name-craft/releases/tag/$tag") =
        """{"tag_name":"$tag","html_url":"$url","body":"## New in it\n\n- **Faster**","draft":false}"""

    @Test
    fun versionsAreComparedByNumber() {
        val ordered = listOf("0.1.0", "0.1.2-beta", "0.1.2-rc.1", "0.1.2-rc.2", "0.1.2-rc.10", "0.1.2", "0.1.10", "0.2", "1.0.0", "1.0.1", "10.0.0", "2026.99999999999999999999")
        for ((i, a) in ordered.withIndex()) for ((j, b) in ordered.withIndex()) {
            assertEquals(i.compareTo(j), Updates.compare(a, b).coerceIn(-1, 1), "$a and $b")
        }
        assertEquals(0, Updates.compare("v0.2", "0.2.0"))
        assertEquals(0, Updates.compare("0.2.0+build.5", "0.2.0"))
    }

    @Test
    fun onlyANewerReleaseIsOffered() {
        val newer = assertIs<UpdateStatus.Available>(Updates.readRelease("0.1.2", 200, release("v0.1.10")))
        assertEquals(UpdateStatus.Available("0.1.10", "• Faster", "https://github.com/honneground/name-craft/releases/tag/v0.1.10"), newer)
        assertEquals(UpdateStatus.UpToDate, Updates.readRelease("0.1.2", 200, release("v0.1.2")))
        assertEquals(UpdateStatus.UpToDate, Updates.readRelease("0.1.2", 200, release("v0.1.1")))
        assertEquals(UpdateStatus.NothingPublished, Updates.readRelease("0.1.2", 404, ""))
        assertEquals(UpdateStatus.Failed(UpdateFailure.TOO_MANY_REQUESTS), Updates.readRelease("0.1.2", 403, ""))
        assertEquals(UpdateStatus.Failed(UpdateFailure.UNREACHABLE), Updates.readRelease("0.1.2", 500, ""))
        for (odd in listOf("", "<html>", "[]", "{}", release("latest"))) {
            assertEquals(UpdateStatus.Failed(UpdateFailure.UNREADABLE), Updates.readRelease("0.1.2", 200, odd), odd)
        }
    }

    @Test
    fun onlyPagesOfThisProjectAreOpened() {
        for (url in listOf("https://evil.example/x", "https://github.com/honneground/name-craft.evil/x", "https://github.com/honneground/name-crafty", "javascript:alert(1)")) {
            val found = assertIs<UpdateStatus.Available>(Updates.readRelease("0.1.2", 200, release("v9.0.0", url)))
            assertEquals(Updates.RELEASES_PAGE, found.url)
        }
    }

    @Test
    fun notesShowWhatIsNewWithoutTheMarkup() {
        val notes = Updates.plainNotes(File("../RELEASE_NOTES.md").readText())
        assertTrue(notes.startsWith("• "), notes)
        assertFalse(Regex("[|#`]|\\*\\*|]\\(").containsMatchIn(notes), notes)
        assertFalse("SHA256SUMS" in notes, notes)
        assertEquals("Fixes\n\n• One, see here\n• Two", Updates.plainNotes("### Fixes\r\n\r\n* One, see [here](https://x.y)\r\n- *Two*\r\n\r\n**Full Changelog**: z"))
    }

    @Test
    fun askingOpensTheNews() = runBlocking {
        val c = checker { delay(50); HttpReply(200, release("v0.2.0")) }
        c.check()
        c.check()
        assertEquals("0.2.0", assertIs<UpdateStatus.Available>(c.result().status).version)
        assertEquals(listOf(Updates.LATEST_RELEASE), asked)
        assertTrue(c.state.value.isShown && !c.state.value.isAnnounced)
        c.dismiss()
        assertFalse(c.state.value.isShown)
        c.show()
        assertTrue(c.state.value.isShown)
    }

    @Test
    fun theStartAsksOnceADayAndStaysQuiet() = runBlocking {
        val c = checker { HttpReply(200, release("v0.2.0")) }
        c.checkAtStart()
        val found = c.result()
        assertTrue(found.isAnnounced && !found.isShown)
        // Started again on the same day.
        checker { HttpReply(200, release("v0.2.0")) }.checkAtStart()
        delay(100)
        assertEquals(1, asked.size)
        // With the time in the future, as after setting back the clock, and from two days ago.
        for (time in listOf(System.currentTimeMillis() + 999_999_999, System.currentTimeMillis() - 2 * 86_400_000L)) {
            DesktopStorage(root).writeText("update_check", "$time")
            asked.clear()
            checker { HttpReply(200, release("v0.1.2")) }.run {
                checkAtStart()
                assertEquals(UpdateStatus.UpToDate, result().status)
            }
            assertEquals(1, asked.size)
        }
    }

    @Test
    fun aFailureIsOnlyReportedToWhoAsked() = runBlocking {
        val c = checker { throw IOException("offline") }
        c.checkAtStart()
        withTimeout(5_000) { c.state.first { asked.size == 1 && it.status == UpdateStatus.NotChecked } }
        assertEquals(null, DesktopStorage(root).readText("update_check"))
        c.check()
        assertEquals(UpdateStatus.Failed(UpdateFailure.UNREACHABLE), c.result().status)
    }

    @Test
    fun theListOfFilesAnswersWhenGitHubCountsTooMuch() = runBlocking {
        val c = UpdateChecker(scope, DesktopStorage(root), "0.1.2", isWeb = false) {
            if (it == Updates.LATEST_RELEASE) HttpReply(403, "") else HttpReply(200, "${"0".repeat(64)}  NameCraft-0.2.0-android.apk\n")
        }
        c.check()
        val found = assertIs<UpdateStatus.Available>(c.result().status)
        assertEquals("0.2.0" to "${Updates.RELEASES_PAGE}/tag/v0.2.0", found.version to found.url)
        assertEquals(UpdateStatus.UpToDate, Updates.readSums("0.2.0", 200, "x  NameCraft-0.2.0-web.zip"))
        assertIs<UpdateStatus.Failed>(Updates.readSums("0.2.0", 200, "nothing"))
        Unit
    }

    @Test
    fun theBrowserVersionAsksItsOwnSite() = runBlocking {
        val c = checker(isWeb = true) { HttpReply(200, "{\"version\":\"0.1.3\"}\n") }
        c.check()
        assertEquals(UpdateStatus.Available("0.1.3", "", null), c.result().status)
        assertEquals(listOf(Updates.WEB_VERSION), asked)
    }
}
