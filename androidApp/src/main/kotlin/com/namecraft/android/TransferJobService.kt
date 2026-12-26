package com.namecraft.android

import android.app.job.JobParameters
import android.app.job.JobService
import android.util.Log
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Goes on with a transfer after the system has ended the process or the device was restarted. A
 * job gets some minutes at a time, in which the transfer moves on by as much as fits.
 */
class TransferJobService : JobService() {
    private val scope = MainScope()
    private val works = HashMap<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        if (TransferService.isRunning) return false
        val session = NameCraftSession.of(this)
        running++
        works[params.jobId] = scope.launch {
            val isRunning = session.controller.continueInterrupted()
            Log.i(NameCraftSession.TAG, "Job ${params.jobId}: " + if (isRunning) "going on" else "nothing to do")
            if (isRunning) session.controller.state.first { !it.isExecuting }
            works.remove(params.jobId)
            running--
            jobFinished(params, false)
            if (!session.mustGoOn) session.unwatch()
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        works.remove(params.jobId)?.let {
            it.cancel()
            running--
        }
        val session = NameCraftSession.of(this)
        // Otherwise it would be frozen in the middle of something, which is safe but untidy.
        if (!TransferService.isRunning && !session.isVisible) session.controller.interruptTransfer()
        // The periodic one comes back anyway.
        return params.jobId == SOON
    }

    override fun onDestroy() {
        scope.cancel()
        running -= works.size
        works.clear()
        super.onDestroy()
    }

    companion object {
        private var running = 0

        /** On the main thread only. */
        val isRunning get() = running > 0

        const val WATCH = 1
        const val SOON = 2
    }
}
