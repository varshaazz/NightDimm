package com.nightdim.app.utils

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.nightdim.app.receiver.AlarmReceiver
import com.nightdim.app.repository.DimSchedule
import com.nightdim.app.service.DimmingService
import java.util.Calendar


object ScheduleHelper {

    // Unique IDs for PendingIntents — must be different for start and stop
    private const val REQUEST_CODE_START = 100
    private const val REQUEST_CODE_STOP = 101
    private const val REQUEST_CODE_OVERRIDE_EXPIRY = 102


    fun scheduleNextAlarm(context: Context, schedule: DimSchedule) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        // Calculate when dimming should START
        val startCalendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, schedule.startHour)
            set(Calendar.MINUTE, schedule.startMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)

            // If start time has already passed today, schedule for tomorrow
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        // Calculate when dimming should STOP
        val endCalendar = calculateEndTime(schedule, startCalendar)

        // Create PendingIntent for START alarm
        val startIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_START_DIM
        }
        val startPendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_START,
            startIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Create PendingIntent for STOP alarm
        val stopIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_STOP_DIM
        }
        val stopPendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_STOP,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Set exact alarms (requires SCHEDULE_EXACT_ALARM permission on Android 12+)
        try {
            // setExactAndAllowWhileIdle works even during Doze mode (critical for night scheduling)
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                startCalendar.timeInMillis,
                startPendingIntent
            )
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                endCalendar.timeInMillis,
                stopPendingIntent
            )
        } catch (e: SecurityException) {
            // SCHEDULE_EXACT_ALARM not granted — fall back to inexact alarm
            alarmManager.set(AlarmManager.RTC_WAKEUP, startCalendar.timeInMillis, startPendingIntent)
            alarmManager.set(AlarmManager.RTC_WAKEUP, endCalendar.timeInMillis, stopPendingIntent)
        }
    }

    /**
     * Calculate when the end alarm should fire.
     * If end time is before start time (e.g., start=10PM, end=6AM), end is next day.
     */
    private fun calculateEndTime(schedule: DimSchedule, startCalendar: Calendar): Calendar {
        return Calendar.getInstance().apply {
            timeInMillis = startCalendar.timeInMillis

            // Set end hour and minute on the same day as start
            set(Calendar.HOUR_OF_DAY, schedule.endHour)
            set(Calendar.MINUTE, schedule.endMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)

            // If end time is earlier than or equal to start time, it's next day
            // (e.g., start = 10 PM, end = 6 AM → end is tomorrow morning)
            if (timeInMillis <= startCalendar.timeInMillis) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
    }

    /**
     * Cancel all scheduled alarms.
     * Called when dimming is disabled by the user.
     */
    fun cancelAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        // Cancel start alarm
        val startIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_START_DIM
        }
        PendingIntent.getBroadcast(
            context, REQUEST_CODE_START, startIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        ).also { alarmManager.cancel(it) }

        // Cancel stop alarm
        val stopIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_STOP_DIM
        }
        PendingIntent.getBroadcast(
            context, REQUEST_CODE_STOP, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        ).also { alarmManager.cancel(it) }
    }

    /**
     * Schedule an alarm to end the override after the specified timestamp.
     * After override expires, dimming automatically resumes.
     */
    fun scheduleOverrideExpiry(context: Context, expiryTimestamp: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val resumeIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_RESUME_DIM
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context, REQUEST_CODE_OVERRIDE_EXPIRY, resumeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP, expiryTimestamp, pendingIntent
            )
        } catch (e: SecurityException) {
            alarmManager.set(AlarmManager.RTC_WAKEUP, expiryTimestamp, pendingIntent)
        }
    }

    /**
     * Start the DimmingService as a foreground service.
     */
    fun startDimmingService(context: Context) {
        val intent = Intent(context, DimmingService::class.java).apply {
            action = DimmingService.ACTION_START_DIMMING
        }
        context.startForegroundService(intent)
    }

    /**
     * Stop the DimmingService.
     */
    fun stopDimmingService(context: Context) {
        val intent = Intent(context, DimmingService::class.java).apply {
            action = DimmingService.ACTION_STOP_DIMMING
        }
        context.startService(intent) // Sending stop action to the running service
    }

    /**
     * Check if the current time falls within the schedule's active window.
     * Used to immediately start dimming if app is opened during active hours.
     */
    fun isWithinSchedule(schedule: DimSchedule): Boolean {
        val now = Calendar.getInstance()
        val nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val startMinutes = schedule.startHour * 60 + schedule.startMinute
        val endMinutes = schedule.endHour * 60 + schedule.endMinute

        return if (startMinutes > endMinutes) {
            // Schedule crosses midnight (e.g., 10 PM – 6 AM)
            nowMinutes >= startMinutes || nowMinutes < endMinutes
        } else {
            // Schedule within same day (e.g., 9 PM – 11 PM)
            nowMinutes in startMinutes until endMinutes
        }
    }
}
