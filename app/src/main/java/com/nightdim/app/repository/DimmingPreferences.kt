package com.nightdim.app.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException


private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "nightdim_prefs")


class DimmingPreferences(private val context: Context) {



    companion object {
        // Master on/off toggle for the dimming system
        val KEY_DIMMING_ENABLED = booleanPreferencesKey("dimming_enabled")

        // Night schedule: hour component (0–23)
        val KEY_START_HOUR = intPreferencesKey("start_hour")
        val KEY_START_MINUTE = intPreferencesKey("start_minute")
        val KEY_END_HOUR = intPreferencesKey("end_hour")
        val KEY_END_MINUTE = intPreferencesKey("end_minute")

        // Dim intensity: 0 = Low, 1 = Medium, 2 = High
        val KEY_DIM_INTENSITY = intPreferencesKey("dim_intensity")

        // Whether the emergency override button is enabled
        val KEY_OVERRIDE_ENABLED = booleanPreferencesKey("override_enabled")

        // Whether notifications are enabled
        val KEY_NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")

        // Timestamp when dimming started (used for usage tracking)
        val KEY_DIMMING_START_TIME = longPreferencesKey("dimming_start_time")

        // Whether this is the first launch (for onboarding)
        val KEY_FIRST_LAUNCH = booleanPreferencesKey("first_launch")

        // Override end time (timestamp in ms when override expires)
        val KEY_OVERRIDE_END_TIME = longPreferencesKey("override_end_time")

        // Default values
        const val DEFAULT_START_HOUR = 22      // 10:00 PM
        const val DEFAULT_START_MINUTE = 0
        const val DEFAULT_END_HOUR = 6         // 6:00 AM
        const val DEFAULT_END_MINUTE = 0
        const val DEFAULT_INTENSITY = 1        // Medium
    }




    val isDimmingEnabled: Flow<Boolean> = context.dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> prefs[KEY_DIMMING_ENABLED] ?: false }


    val schedule: Flow<DimSchedule> = context.dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs ->
            DimSchedule(
                startHour = prefs[KEY_START_HOUR] ?: DEFAULT_START_HOUR,
                startMinute = prefs[KEY_START_MINUTE] ?: DEFAULT_START_MINUTE,
                endHour = prefs[KEY_END_HOUR] ?: DEFAULT_END_HOUR,
                endMinute = prefs[KEY_END_MINUTE] ?: DEFAULT_END_MINUTE
            )
        }

    /** Flow emitting the dim intensity level (0=Low, 1=Medium, 2=High) */
    val dimIntensity: Flow<Int> = context.dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> prefs[KEY_DIM_INTENSITY] ?: DEFAULT_INTENSITY }

    /** Flow emitting whether override button feature is enabled */
    val isOverrideEnabled: Flow<Boolean> = context.dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> prefs[KEY_OVERRIDE_ENABLED] ?: true }

    /** Flow emitting whether notifications should be shown */
    val isNotificationsEnabled: Flow<Boolean> = context.dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> prefs[KEY_NOTIFICATIONS_ENABLED] ?: true }

    /** Flow emitting the timestamp when dimming started (0 if not active) */
    val dimmingStartTime: Flow<Long> = context.dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> prefs[KEY_DIMMING_START_TIME] ?: 0L }

    /** Flow emitting whether this is the first time the app is launched */
    val isFirstLaunch: Flow<Boolean> = context.dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> prefs[KEY_FIRST_LAUNCH] ?: true }

    /** Flow emitting the timestamp when override expires (0 if no active override) */
    val overrideEndTime: Flow<Long> = context.dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> prefs[KEY_OVERRIDE_END_TIME] ?: 0L }

    // ===================== WRITE FUNCTIONS =====================

    /** Enable or disable the dimming system */
    suspend fun setDimmingEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_DIMMING_ENABLED] = enabled
        }
    }

    /** Save the night schedule */
    suspend fun saveSchedule(schedule: DimSchedule) {
        context.dataStore.edit { prefs ->
            prefs[KEY_START_HOUR] = schedule.startHour
            prefs[KEY_START_MINUTE] = schedule.startMinute
            prefs[KEY_END_HOUR] = schedule.endHour
            prefs[KEY_END_MINUTE] = schedule.endMinute
        }
    }

    /** Set dim intensity level: 0=Low, 1=Medium, 2=High */
    suspend fun setDimIntensity(intensity: Int) {
        context.dataStore.edit { prefs ->
            prefs[KEY_DIM_INTENSITY] = intensity.coerceIn(0, 2)
        }
    }

    /** Enable or disable the emergency override feature */
    suspend fun setOverrideEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_OVERRIDE_ENABLED] = enabled
        }
    }

    /** Enable or disable notifications */
    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_NOTIFICATIONS_ENABLED] = enabled
        }
    }

    /** Record when dimming started (for usage tracking) */
    suspend fun setDimmingStartTime(timestamp: Long) {
        context.dataStore.edit { prefs ->
            prefs[KEY_DIMMING_START_TIME] = timestamp
        }
    }

    /** Mark the app as no longer being on first launch */
    suspend fun setFirstLaunchComplete() {
        context.dataStore.edit { prefs ->
            prefs[KEY_FIRST_LAUNCH] = false
        }
    }

    /** Set when an override expires (timestamp in ms) */
    suspend fun setOverrideEndTime(timestamp: Long) {
        context.dataStore.edit { prefs ->
            prefs[KEY_OVERRIDE_END_TIME] = timestamp
        }
    }

    /** Reset all settings to defaults */
    suspend fun resetAll() {
        context.dataStore.edit { prefs ->
            prefs.clear()
        }
    }
}

/**
 * Data class representing the night schedule.
 * Using a data class makes it easy to compare and copy.
 */
data class DimSchedule(
    val startHour: Int = 22,
    val startMinute: Int = 0,
    val endHour: Int = 6,
    val endMinute: Int = 0
) {
    /** Returns start time as a formatted string like "10:00 PM" */
    fun formattedStartTime(): String = formatTime(startHour, startMinute)

    /** Returns end time as a formatted string like "6:00 AM" */
    fun formattedEndTime(): String = formatTime(endHour, endMinute)

    private fun formatTime(hour: Int, minute: Int): String {
        val period = if (hour < 12) "AM" else "PM"
        val h = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        return "%d:%02d %s".format(h, minute, period)
    }
}
