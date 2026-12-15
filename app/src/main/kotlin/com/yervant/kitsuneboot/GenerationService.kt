/*
 * Kitsune Boot - Boot Animation Maker for Android
 * Copyright (C) 2026 Yervant
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.yervant.kitsuneboot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps the process alive (and shows progress) while [GenerationManager]
 * runs a generation. The work itself is owned by the manager, not by this service.
 */
class GenerationService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = GenerationManager.instance

        if (intent?.action == ACTION_CANCEL) {
            manager.cancel()
            if (collectJob == null) stopSelf()
            return START_NOT_STICKY
        }

        if (collectJob != null) return START_NOT_STICKY // already tracking

        ensureChannel()
        val initial = manager.state.value as? GenerationState.Running
            ?: GenerationState.Running(getString(R.string.generation_starting), 0f)
        ServiceCompat.startForeground(
            this,
            PROGRESS_NOTIFICATION_ID,
            buildProgressNotification(initial),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
        acquireWakeLock()

        collectJob = scope.launch {
            manager.state.collect { state ->
                when (state) {
                    is GenerationState.Running -> notificationManager().notify(
                        PROGRESS_NOTIFICATION_ID,
                        buildProgressNotification(state)
                    )
                    is GenerationState.Finished -> {
                        postResultNotification(getString(R.string.notif_generation_done), state.sizeBytes)
                        finishService()
                    }
                    is GenerationState.Failed -> {
                        postResultNotification(getString(R.string.notif_generation_failed), null)
                        finishService()
                    }
                    GenerationState.Idle -> finishService()
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Android 15+: dataSync foreground services have a time limit. Stop cleanly instead of being killed. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        GenerationManager.instance.cancel()
        finishService()
    }

    override fun onDestroy() {
        collectJob?.cancel()
        scope.cancel()
        releaseWakeLock()
        super.onDestroy()
    }

    private fun finishService() {
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notificationManager() = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun ensureChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        notificationManager().createNotificationChannel(channel)
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun buildProgressNotification(state: GenerationState.Running): Notification {
        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, GenerationService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_generation)
            .setContentTitle(getString(R.string.notif_generation_title))
            .setContentText(state.step)
            .setProgress(100, (state.progress * 100).toInt().coerceIn(0, 100), false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openAppIntent())
            .addAction(0, getString(R.string.cancel_generation_button), cancelIntent)
            .build()
    }

    private fun postResultNotification(title: String, sizeBytes: Long?) {
        if (GenerationManager.appInForeground) return // the UI already shows the result
        val text = sizeBytes?.let { String.format(java.util.Locale.US, "%.1f MB", it / (1024f * 1024f)) }
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_generation)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())
            .build()
        notificationManager().notify(RESULT_NOTIFICATION_ID, notification)
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "KitsuneBoot:Generation").apply {
            setReferenceCounted(false)
            acquire(WAKE_LOCK_TIMEOUT_MS)
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.takeIf { it.isHeld }?.release()
        } catch (ignored: RuntimeException) {
            // Already released
        }
        wakeLock = null
    }

    companion object {
        private const val CHANNEL_ID = "generation"
        private const val PROGRESS_NOTIFICATION_ID = 1001
        private const val RESULT_NOTIFICATION_ID = 1002
        private const val WAKE_LOCK_TIMEOUT_MS = 30 * 60 * 1000L
        private const val ACTION_CANCEL = "com.yervant.kitsuneboot.action.CANCEL_GENERATION"
    }
}
