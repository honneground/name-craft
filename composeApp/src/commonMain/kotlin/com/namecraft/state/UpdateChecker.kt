package com.namecraft.state

import com.namecraft.engine.UpdateFailure
import com.namecraft.engine.UpdateStatus
import com.namecraft.engine.Updates
import com.namecraft.platform.HttpReply
import com.namecraft.platform.PlatformStorage
import com.namecraft.platform.currentTimeMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UpdateUiState(
    val status: UpdateStatus = UpdateStatus.NotChecked,
    /** True while the user reads about the new version. */
    val isShown: Boolean = false,
    /** Set when a check nobody asked for has found something. */
    val isAnnounced: Boolean = false,
)

/**
 * Looks for a newer version when the user asks, or once a day at the start if they switched that
 * on. This is the only time the app connects to anything. It never downloads or installs.
 */
class UpdateChecker(
    private val scope: CoroutineScope,
    private val storage: PlatformStorage,
    private val currentVersion: String,
    private val isWeb: Boolean,
    private val get: suspend (url: String) -> HttpReply,
) {
    private val _state = MutableStateFlow(UpdateUiState())
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    fun check() = start(isAutomatic = false)

    fun checkAtStart() {
        if (_state.value.status != UpdateStatus.NotChecked) return
        val last = storage.readText(KEY_LAST_CHECK)?.trim()?.toLongOrNull() ?: 0
        // A clock that was set back must not keep it from checking for years.
        if (currentTimeMillis() - last !in 0 until DAY_MILLIS) start(isAutomatic = true)
    }

    fun show() = _state.update { it.copy(isShown = it.status is UpdateStatus.Available, isAnnounced = false) }

    fun dismiss() = _state.update { it.copy(isShown = false) }

    fun dismissAnnouncement() = _state.update { it.copy(isAnnounced = false) }

    private fun start(isAutomatic: Boolean) {
        // Claimed before launching, so a double click asks once.
        var claimed = false
        _state.update {
            claimed = it.status != UpdateStatus.Checking
            if (claimed) it.copy(status = UpdateStatus.Checking) else it
        }
        if (!claimed) return
        scope.launch {
            val status = try {
                val reply = get(if (isWeb) Updates.WEB_VERSION else Updates.LATEST_RELEASE)
                if (isWeb) Updates.readWebVersion(currentVersion, reply.status, reply.body)
                else Updates.readRelease(currentVersion, reply.status, reply.body)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                UpdateStatus.Failed(UpdateFailure.UNREACHABLE)
            }
            if (status !is UpdateStatus.Failed) storage.writeText(KEY_LAST_CHECK, "${currentTimeMillis()}")
            _state.update {
                when {
                    // Nobody asked, so nobody needs to hear that it did not work.
                    isAutomatic && status is UpdateStatus.Failed -> it.copy(status = UpdateStatus.NotChecked)
                    else -> it.copy(
                        status = status,
                        isShown = !isAutomatic && status is UpdateStatus.Available,
                        isAnnounced = isAutomatic && status is UpdateStatus.Available,
                    )
                }
            }
        }
    }

    private companion object {
        const val KEY_LAST_CHECK = "update_check"
        const val DAY_MILLIS = 24 * 60 * 60 * 1000L
    }
}
