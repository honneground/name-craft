package com.namecraft.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.namecraft.i18n.BatchStrings
import com.namecraft.state.NameCraftUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch

/** Keeps the process and the processor awake while files are worked on, and shows how far that is. */
class TransferService : Service() {
    private val scope = MainScope()
    private var watching: Job? = null
    private val session by lazy { NameCraftSession.of(this) }
    private val notifications by lazy { getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager }
    private val awake by lazy {
        (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "namecraft:transfer").apply { setReferenceCounted(false) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isRunning = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notifications.createNotificationChannel(NotificationChannel(CHANNEL, BatchStrings.TRANSFERS, NotificationManager.IMPORTANCE_LOW))
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        try {
            ServiceCompat.startForeground(this, RUNNING, progress(session.controller.state.value), type)
        } catch (e: RuntimeException) {
            // The system started this again after it had ended the process, but newer versions may not let it stay.
            Log.i(NameCraftSession.TAG, "The service cannot stay: ${e.message}")
            leave()
            return START_NOT_STICKY
        }
        if (intent?.action == PAUSE) session.controller.pauseTransfer()
        if (watching == null) watching = scope.launch { watch() }
        return START_STICKY
    }

    private suspend fun watch() {
        awake.acquire(AWAKE_MILLIS)
        val state = session.controller.state
        // After a new start by the system nothing is running yet.
        session.controller.continueInterrupted()
        state.takeWhile { it.isExecuting }
            .map { Triple(it.executionDone, percent(it), it.isPausing) }
            .distinctUntilChanged().conflate()
            .collect {
                // Runs out when nothing has moved for long.
                awake.acquire(AWAKE_MILLIS)
                notifications.notify(RUNNING, progress(state.value))
                delay(500)
            }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        if (!session.isVisible) result(state.value)?.let { notifications.notify(RESULT, it) }
        stopSelf()
    }

    /** Android 15 and later: the hours for a day in the background are used up. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.i(NameCraftSession.TAG, "The time for the service is used up")
        session.isOutOfTime = true
        session.controller.interruptTransfer()
        leave()
    }

    private fun leave() {
        session.continueSoon()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        isRunning = false
        scope.cancel()
        if (awake.isHeld) awake.release()
        super.onDestroy()
    }

    private fun percent(state: NameCraftUiState) =
        ((state.executionDone + state.executionPart) * 100 / state.executionTotal.coerceAtLeast(1)).toInt().coerceIn(0, 100)

    private fun builder() = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 0,
                Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE,
            )
        )

    private fun progress(state: NameCraftUiState): Notification = builder()
        .setContentTitle(
            when {
                !state.isExecuting -> BatchStrings.CONTINUING
                state.isPausing -> BatchStrings.PAUSING
                else -> BatchStrings.running(state.executionKind, state.executionDone, state.executionTotal)
            }
        )
        .setProgress(100, percent(state), !state.isExecuting)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setCategory(NotificationCompat.CATEGORY_PROGRESS)
        .apply {
            if (state.isExecuting && state.canPause && !state.isPausing) {
                val pause = Intent(this@TransferService, TransferService::class.java).setAction(PAUSE)
                addAction(0, BatchStrings.PAUSE, PendingIntent.getService(this@TransferService, 1, pause, PendingIntent.FLAG_IMMUTABLE))
            }
        }
        .build()

    /** For whoever has left the app meanwhile. */
    private fun result(state: NameCraftUiState): Notification? {
        val unfinished = state.unfinished
        val (title, text) = when {
            unfinished != null -> BatchStrings.unfinishedTitle(unfinished.kind, unfinished.destination) to
                BatchStrings.unfinishedShort(unfinished.done, unfinished.total, unfinished.reason)
            state.statusBanner != null -> state.statusBanner!! to null
            else -> return null
        }
        return builder().setContentTitle(title).setContentText(text).setAutoCancel(true).build()
    }

    companion object {
        /** On the main thread only. */
        var isRunning = false
            private set

        private const val CHANNEL = "transfers"
        private const val PAUSE = "com.namecraft.PAUSE"
        private const val RUNNING = 1
        private const val RESULT = 2
        private const val AWAKE_MILLIS = 10 * 60 * 1000L
    }
}
