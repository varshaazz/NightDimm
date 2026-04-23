package com.nightdim.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nightdim.app.repository.DimmingPreferences
import com.nightdim.app.service.DimmingService
import com.nightdim.app.utils.PermissionHelper
import com.nightdim.app.utils.ScheduleHelper
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first


class AlarmReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_START_DIM = "com.nightdim.app.alarm.START_DIM"
        const val ACTION_STOP_DIM = "com.nightdim.app.alarm.STOP_DIM"
        const val ACTION_RESUME_DIM = "com.nightdim.app.alarm.RESUME_DIM"
    }

    override fun onReceive(context: Context, intent: Intent) {

        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_START_DIM -> handleStartDim(context)
                    ACTION_STOP_DIM -> handleStopDim(context)
                    ACTION_RESUME_DIM -> handleResumeDim(context)
                }
            } finally {

                pendingResult.finish()
            }
        }
    }


    private suspend fun handleStartDim(context: Context) {
        val prefs = DimmingPreferences(context)
        val isEnabled = prefs.isDimmingEnabled.first()

        if (!isEnabled) return // User turned off dimming, don't start

        // Check that we still have the overlay permission
        if (!PermissionHelper.hasOverlayPermission(context)) return

        // Check if override is currently active
        val overrideEndTime = prefs.overrideEndTime.first()
        if (overrideEndTime > System.currentTimeMillis()) return // Override is active

        // Start the dimming service!
        ScheduleHelper.startDimmingService(context)

        // Re-schedule for tomorrow (so it repeats every night)
        val schedule = prefs.schedule.first()
        ScheduleHelper.scheduleNextAlarm(context, schedule)
    }


    private suspend fun handleStopDim(context: Context) {
        ScheduleHelper.stopDimmingService(context)

        // Clear the start time record
        val prefs = DimmingPreferences(context)
        prefs.setDimmingStartTime(0L)
    }


    private suspend fun handleResumeDim(context: Context) {
        val prefs = DimmingPreferences(context)
        val isEnabled = prefs.isDimmingEnabled.first()

        if (!isEnabled) return

        // Clear the override
        prefs.setOverrideEndTime(0L)

        // Check if we're still within the scheduled night window
        val schedule = prefs.schedule.first()
        if (ScheduleHelper.isWithinSchedule(schedule)) {
            // Resume dimming
            val resumeIntent = Intent(context, DimmingService::class.java).apply {
                action = DimmingService.ACTION_RESUME
            }
            context.startForegroundService(resumeIntent)
        }
    }
}
