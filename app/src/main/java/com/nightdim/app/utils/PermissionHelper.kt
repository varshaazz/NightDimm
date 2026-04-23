package com.nightdim.app.utils

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * PermissionHelper — Utility Object
 *
 * Centralizes all permission-related checks and intent generation.
 * The overlay permission (SYSTEM_ALERT_WINDOW) cannot be requested via
 * the normal requestPermissions() flow — users must be directed to system settings.
 */
object PermissionHelper {

    /**
     * Check if the app has permission to draw overlays.
     * This is the critical permission for the dimming overlay to work.
     */
    fun hasOverlayPermission(context: Context): Boolean {
        return Settings.canDrawOverlays(context)
    }

    /**
     * Check if the app can schedule exact alarms (required for Android 12+).
     */
    fun hasExactAlarmPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarmManager.canScheduleExactAlarms()
        } else {
            true // Not required before Android 12
        }
    }

    /**
     * Create an Intent that takes the user to the overlay permission settings page.
     * Since we can't programmatically grant this, we guide the user there manually.
     */
    fun overlayPermissionIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
    }

    /**
     * Create an Intent for exact alarm permission settings (Android 12+).
     */
    fun exactAlarmPermissionIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:${context.packageName}")
            )
        } else {
            // Shouldn't be called on older versions, but provide a fallback
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        }
    }

    /**
     * Check all required permissions and return a summary.
     */
    fun getPermissionStatus(context: Context): PermissionStatus {
        return PermissionStatus(
            hasOverlay = hasOverlayPermission(context),
            hasExactAlarm = hasExactAlarmPermission(context)
        )
    }
}

/**
 * Data class summarizing the current permission state.
 */
data class PermissionStatus(
    val hasOverlay: Boolean,
    val hasExactAlarm: Boolean
) {
    /** True only when all required permissions are granted */
    val allGranted: Boolean get() = hasOverlay && hasExactAlarm
}
