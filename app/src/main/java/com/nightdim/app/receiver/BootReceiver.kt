package com.nightdim.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nightdim.app.repository.DimmingPreferences
import com.nightdim.app.utils.ScheduleHelper
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first


class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                restoreScheduleAfterBoot(context)
            } finally {
                pendingResult.finish()
            }
        }
    }


    private suspend fun restoreScheduleAfterBoot(context: Context) {
        val prefs = DimmingPreferences(context)
        val isEnabled = prefs.isDimmingEnabled.first()

        if (!isEnabled) return // User had dimming disabled, nothing to restore

        val schedule = prefs.schedule.first()

        // Re-schedule the alarm for tonight
        ScheduleHelper.scheduleNextAlarm(context, schedule)

        // If we're currently within the scheduled window, start dimming immediately
        if (ScheduleHelper.isWithinSchedule(schedule)) {
            ScheduleHelper.startDimmingService(context)
        }
    }
}
