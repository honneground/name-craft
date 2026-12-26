package com.namecraft.state

import com.namecraft.engine.UpdateFailure
import com.namecraft.engine.UpdateSource
import com.namecraft.engine.UpdateStatus
import com.namecraft.engine.Updates
import com.namecraft.platform.HttpReply
import com.namecraft.platform.InstallException
import com.namecraft.platform.InstallFailure
import com.namecraft.platform.InstallStep
import com.namecraft.platform.PlatformStorage
import com.namecraft.platform.UpdateInstaller
import com.namecraft.platform.currentTimeMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class UpdateUiState(
    val status: UpdateStatus = UpdateStatus.NotChecked,
    /** True while the user reads about the new version. */
    val isShown: Boolean = false,
    /** Set when a check nobody asked for has found something. */
    val isAnnounced: Boolean = false,
    val install: InstallStep = InstallStep.NotStarted,
)

/**
 * Looks for a newer version when the user asks, or once a day at the start if they switched that
 * on. This is the only time the app connects to anything. It downloads and installs only when told to.
 */
class UpdateChecker(
    private val scope: CoroutineScope,
    private val storage: PlatformStorage,
    private val currentVersion: String,
    private val isWeb: Boolean,
    private val source: UpdateSource = UpdateSource(),
    private val installer: UpdateInstaller? = null,
    private val get: suspend (url: String) -> HttpReply,
) {
    private val _state = MutableStateFlow(UpdateUiState())
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    /** Whether the new version can come in here, or only through the download page. */
    val canInstall get() = installer?.canInstall == true

    private var installation: Job? = null

    fun check() = start(isAutomatic = false)

    /** Offers a version again that was downloaded and never installed, and clears away what an update has left. */
    fun resume() {
        val installer = installer ?: return
        val ready = storage.readText(KEY_READY)?.let { runCatching { Json.decodeFromString<Ready>(it) }.getOrNull() }
        if (ready != null && Updates.compare(ready.version, currentVersion) <= 0) {
            storage.writeText(KEY_READY, "")
            scope.launch(Dispatchers.Default) { installer.cleanUp() }
        } else if (ready != null && installer.hasDownload(ready.version)) {
            val known = UpdateStatus.Available(ready.version, ready.notes, ready.url, ready.date)
            _state.update { if (it.status == UpdateStatus.NotChecked) it.copy(status = known, isAnnounced = !ready.isWaiting, isShown = ready.isWaiting) else it }
            if (ready.isWaiting) install()
        }
        if (source.installAtStart) scope.launch {
            check()
            if (state.first { it.status != UpdateStatus.Checking }.status is UpdateStatus.Available) install()
        }
    }

    /** Downloads the new version and puts it in the place of this one, or goes on with that. */
    fun install() {
        val update = _state.value.status as? UpdateStatus.Available ?: return
        val installer = installer ?: return
        val before = installation
        if (before?.isActive == true) return
        _state.update { it.copy(install = InstallStep.Downloading(0, 0)) }
        installation = scope.launch {
            val self = currentCoroutineContext().job
            fun show(step: InstallStep) = _state.update { if (self.isActive) it.copy(install = step) else it }
            // A canceled one may still wait for the network, and both write to the same file.
            before?.join()
            try {
                remember(update, isWaiting = false)
                installer.download(update.version, ::show)
                show(InstallStep.Verifying)
                val step = installer.install(update.version)
                // Newer versions of Android end the app while they give the permission.
                if (step == InstallStep.NeedsPermission) remember(update, isWaiting = true)
                show(step)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                show(InstallStep.Failed((e as? InstallException)?.reason ?: InstallFailure.DOWNLOAD))
            }
        }
    }

    private fun remember(update: UpdateStatus.Available, isWaiting: Boolean) {
        storage.writeText(KEY_READY, Json.encodeToString(Ready(update.version, update.notes, update.url, update.date, isWaiting)))
    }

    /** What has arrived so far stays for the next time. After the download there is no way back. */
    fun cancelInstall() {
        if (_state.value.install !is InstallStep.Downloading) return
        installation?.cancel()
        _state.update { it.copy(install = InstallStep.NotStarted) }
    }

    fun askForPermission() {
        installer?.askForPermission()
    }

    /** The user comes back to the app, maybe from giving the permission. */
    fun onReturn() {
        if (_state.value.install == InstallStep.NeedsPermission) install()
    }

    fun checkAtStart() {
        val last = storage.readText(KEY_LAST_CHECK)?.trim()?.toLongOrNull() ?: 0
        // A clock that was set back must not keep it from checking for years.
        if (currentTimeMillis() - last !in 0 until DAY_MILLIS) start(isAutomatic = true)
    }

    fun show() = _state.update { it.copy(isShown = it.status is UpdateStatus.Available, isAnnounced = false) }

    /** An installation under way stays in sight, since the app closes at its end. */
    fun dismiss() {
        if (installation?.isActive == true || _state.value.install == InstallStep.Restarting) return
        (_state.value.status as? UpdateStatus.Available)?.let {
            if (_state.value.install == InstallStep.NeedsPermission) remember(it, isWaiting = false)
        }
        _state.update { it.copy(isShown = false, install = InstallStep.NotStarted) }
    }

    fun dismissAnnouncement() = _state.update { it.copy(isAnnounced = false) }

    private fun start(isAutomatic: Boolean) {
        if (installation?.isActive == true) return
        // Claimed before launching, so a double click asks once.
        var claimed = false
        var before: UpdateStatus = UpdateStatus.NotChecked
        _state.update {
            before = it.status
            claimed = it.status != UpdateStatus.Checking
            if (claimed) it.copy(status = UpdateStatus.Checking) else it
        }
        if (!claimed) return
        scope.launch {
            val status = try {
                if (isWeb) get(Updates.WEB_VERSION).let { Updates.readWebVersion(currentVersion, it.status, it.body) }
                else askGitHub()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                UpdateStatus.Failed(UpdateFailure.UNREACHABLE)
            }
            if (status !is UpdateStatus.Failed) storage.writeText(KEY_LAST_CHECK, "${currentTimeMillis()}")
            _state.update {
                when {
                    // Nobody asked, so nobody needs to hear that it did not work.
                    isAutomatic && status is UpdateStatus.Failed -> it.copy(status = before)
                    else -> it.copy(
                        status = status,
                        isShown = !isAutomatic && status is UpdateStatus.Available,
                        isAnnounced = isAutomatic && status is UpdateStatus.Available,
                    )
                }
            }
        }
    }

    private suspend fun askGitHub(): UpdateStatus {
        val status = get(source.latest).let { Updates.readRelease(currentVersion, it.status, it.body) }
        if (status != UpdateStatus.Failed(UpdateFailure.TOO_MANY_REQUESTS)) return status
        // It counts the questions of everybody behind the same address, but not the downloads.
        val other = try {
            get(source.latestSums).let { Updates.readSums(currentVersion, it.status, it.body) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            return status
        }
        return other.takeIf { it is UpdateStatus.Available || it == UpdateStatus.UpToDate } ?: status
    }

    @Serializable
    private class Ready(val version: String, val notes: String, val url: String?, val date: String? = null, val isWaiting: Boolean = false)

    private companion object {
        const val KEY_LAST_CHECK = "update_check"
        const val KEY_READY = "update_ready"
        const val DAY_MILLIS = 24 * 60 * 60 * 1000L
    }
}
