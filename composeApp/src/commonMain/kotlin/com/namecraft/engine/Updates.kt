package com.namecraft.engine

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

sealed interface UpdateStatus {
    data object NotChecked : UpdateStatus
    data object Checking : UpdateStatus
    data object UpToDate : UpdateStatus

    /** Nothing has been published so far. */
    data object NothingPublished : UpdateStatus

    /** [url] is the page to download from; null where loading the app again is all it takes. */
    data class Available(val version: String, val notes: String, val url: String?, val date: String? = null) : UpdateStatus
    data class Failed(val reason: UpdateFailure) : UpdateStatus
}

enum class UpdateFailure { UNREACHABLE, TOO_MANY_REQUESTS, UNREADABLE }

/** Understands what GitHub, or the website of the browser version, says about the latest version. */
object Updates {
    private const val REPOSITORY = "honneground/name-craft"
    private const val PAGE = "https://github.com/$REPOSITORY"
    const val RELEASES_PAGE = "$PAGE/releases"

    /** Leaves out drafts and pre-releases. */
    const val LATEST_RELEASE = "https://api.github.com/repos/$REPOSITORY/releases/latest"

    const val DOWNLOADS = "$RELEASES_PAGE/download"

    /** Names the files of the latest release, and with them its version. */
    const val LATEST_SUMS = "$RELEASES_PAGE/latest/download/SHA256SUMS.txt"

    /** Written by the build, next to the browser version. */
    const val WEB_VERSION = "./version.json"

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class Release(
        @SerialName("tag_name") val tag: String = "",
        @SerialName("html_url") val url: String? = null,
        val body: String? = null,
        @SerialName("published_at") val published: String? = null,
    )

    @Serializable
    private data class WebVersion(val version: String = "")

    fun readRelease(current: String, status: Int, body: String): UpdateStatus = read(current, status) {
        val release = json.decodeFromString<Release>(body)
        // The address is opened in the browser, so it has to be a page of this project.
        val page = release.url?.takeIf { it.startsWith("$PAGE/") } ?: RELEASES_PAGE
        val date = release.published?.take(10)?.takeIf { Regex("""\d{4}-\d\d-\d\d""").matches(it) }
        UpdateStatus.Available(release.tag.trim().removePrefix("v"), plainNotes(release.body ?: ""), page, date)
    }

    /** Takes the version from the list of checksums, which GitHub hands out without counting. */
    fun readSums(current: String, status: Int, body: String): UpdateStatus = read(current, status) {
        val version = Regex("""\bNameCraft-(\d+(\.\d+)+)-""").find(body)?.groupValues?.get(1) ?: ""
        UpdateStatus.Available(version, "", "$PAGE/releases/tag/v$version")
    }

    fun readWebVersion(current: String, status: Int, body: String): UpdateStatus = read(current, status) {
        UpdateStatus.Available(json.decodeFromString<WebVersion>(body).version.trim(), "", null)
    }

    private fun read(current: String, status: Int, parse: () -> UpdateStatus.Available): UpdateStatus = when (status) {
        200 -> try {
            val latest = parse()
            when {
                !Regex("""\d+(\.\d+)*([-+].*)?""").matches(latest.version) -> UpdateStatus.Failed(UpdateFailure.UNREADABLE)
                compare(latest.version, current) > 0 -> latest
                else -> UpdateStatus.UpToDate
            }
        } catch (_: IllegalArgumentException) {
            UpdateStatus.Failed(UpdateFailure.UNREADABLE)
        }
        404 -> UpdateStatus.NothingPublished
        403, 429 -> UpdateStatus.Failed(UpdateFailure.TOO_MANY_REQUESTS)
        else -> UpdateStatus.Failed(UpdateFailure.UNREACHABLE)
    }

    /** Orders versions like semver does: 0.3.10 is newer than 0.3.9, and 0.4.0 newer than 0.4.0-rc.1. */
    fun compare(a: String, b: String): Int {
        val (coreA, preA) = split(a)
        val (coreB, preB) = split(b)
        for (i in 0 until maxOf(coreA.size, coreB.size)) {
            val order = (coreA.getOrNull(i) ?: "0").compareNumber(coreB.getOrNull(i) ?: "0")
            if (order != 0) return order
        }
        if (preA.isEmpty() || preB.isEmpty()) return preB.size.coerceAtMost(1) - preA.size.coerceAtMost(1)
        for (i in 0 until minOf(preA.size, preB.size)) {
            val (x, y) = preA[i] to preB[i]
            val (isX, isY) = x.all(Char::isDigit) to y.all(Char::isDigit)
            val order = if (isX && isY) x.compareNumber(y) else if (isX != isY) (if (isX) -1 else 1) else x.compareTo(y)
            if (order != 0) return order
        }
        return preA.size.compareTo(preB.size)
    }

    private fun split(version: String): Pair<List<String>, List<String>> {
        val plain = version.trim().removePrefix("v").substringBefore('+')
        return plain.substringBefore('-').split('.') to plain.substringAfter('-', "").split('.').filter { it.isNotEmpty() }
    }

    private fun String.compareNumber(other: String): Int {
        val (a, b) = trimStart('0') to other.trimStart('0')
        return if (a.length != b.length) a.length.compareTo(b.length) else a.compareTo(b)
    }

    /** What is new, as plain text: the section that starts with "New" if there is one, or else everything but tables. */
    fun plainNotes(markdown: String): String {
        val lines = markdown.replace("\r\n", "\n").split('\n')
        val start = lines.indexOfFirst { Regex("""#{1,6}\s+(New|What's new)\b.*""", RegexOption.IGNORE_CASE).matches(it) }
        val wanted = if (start < 0) lines else lines.drop(start + 1).takeWhile { !Regex("""#{1,6}\s.*""").matches(it) }
        return wanted
            .filterNot { it.trimStart().startsWith("|") || "Full Changelog" in it }
            .joinToString("\n") {
                it.replace(Regex("""^#{1,6}\s+"""), "")
                    .replace(Regex("""^(\s*)[-*]\s+"""), "$1• ")
                    .replace(Regex("""\[([^\]]+)]\([^)]+\)"""), "$1")
                    .replace("**", "").replace("`", "")
                    .replace(Regex("""(?<!\w)\*([^*]+)\*(?!\w)"""), "$1")
            }
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }
}
