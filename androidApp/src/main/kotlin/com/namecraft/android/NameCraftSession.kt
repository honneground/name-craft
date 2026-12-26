package com.namecraft.android

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.namecraft.platform.AndroidFileSystemBridge
import com.namecraft.platform.AndroidPlatformContext
import com.namecraft.platform.AndroidStorage
import com.namecraft.platform.AndroidUpdateInstaller
import com.namecraft.state.NameCraftController
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * What lives as long as the process, with or without a window. Files are worked on here, so that
 * leaving the app does not stop it.
 *
 * Three things keep a transfer going. [TransferService] keeps the process alive while it runs. If
 * the system ends it anyway, or the device restarts, [TransferJobService] goes on from the journal.
 * And so does the app itself when it is opened, which is all that is left after a forced stop.
 *
 * Used on the main thread only.
 */
class NameCraftSession private constructor(private val app: Context) {
    private val scope = MainScope()
    val fileSystem = AndroidFileSystemBridge(app)
    val controller: NameCraftController

    var isVisible = false
        private set

    /** The system has no more time for the service until the app is opened again. */
    var isOutOfTime = false

    /** Asked at most once per start, and only when there is something to show. */
    var hasAskedForNotifications = false

    /** An interrupted transfer that nobody but the system has stopped. */
    val mustGoOn get() = controller.state.value.unfinished?.goesOnByItself == true

    init {
        AndroidPlatformContext.init(app)
        val source = AndroidUpdateInstaller.source(app)
        controller = NameCraftController(scope, fileSystem, AndroidStorage(app), source, AndroidUpdateInstaller(app, source))
        scope.launch {
            controller.state.map { it.isExecuting }.distinctUntilChanged().drop(1).collect { isExecuting ->
                if (isExecuting) onWorkStarted() else if (!mustGoOn) unwatch()
            }
        }
        // The controller may have found something to go on with before anybody listened.
        if (controller.state.value.isExecuting) onWorkStarted()
    }

    private fun onWorkStarted() {
        if (controller.state.value.canPause) watch()
        startService()
    }

    fun onShown() {
        isVisible = true
        isOutOfTime = false
        controller.updates.onReturn()
        scope.launch {
            // Only a visible app may always start the service, so this also makes up for earlier refusals.
            if (controller.continueInterrupted()) startService()
        }
    }

    fun onHidden() {
        isVisible = false
    }

    private fun startService() {
        if (TransferService.isRunning || isOutOfTime) return
        try {
            ContextCompat.startForegroundService(app, Intent(app, TransferService::class.java))
        } catch (e: IllegalStateException) {
            // Not from the background. The job that got us here gives us a few minutes instead.
            Log.i(TAG, "No service: ${e.message}")
        }
    }

    private val jobs get() = app.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler

    /** Has the system look after the transfer from time to time, also after a restart of the device. */
    private fun watch() {
        if (jobs.allPendingJobs.none { it.id == TransferJobService.WATCH }) {
            jobs.schedule(job(TransferJobService.WATCH).setPeriodic(WATCH_MILLIS).build())
        }
    }

    fun unwatch() {
        jobs.cancel(TransferJobService.WATCH)
        jobs.cancel(TransferJobService.SOON)
    }

    /** For when the service had to end before the transfer did. */
    fun continueSoon() {
        // Scheduling it again would end the one that is already at it.
        if (TransferJobService.isRunning) return
        jobs.schedule(job(TransferJobService.SOON).setMinimumLatency(1_000).setBackoffCriteria(30_000, JobInfo.BACKOFF_POLICY_LINEAR).build())
    }

    private fun job(id: Int) = JobInfo.Builder(id, ComponentName(app, TransferJobService::class.java)).setPersisted(true)

    companion object {
        const val TAG = "NameCraft"

        /** The shortest the system allows. */
        private const val WATCH_MILLIS = 15 * 60 * 1000L

        private var instance: NameCraftSession? = null

        fun of(context: Context): NameCraftSession =
            instance ?: NameCraftSession(context.applicationContext).also { instance = it }
    }
}
