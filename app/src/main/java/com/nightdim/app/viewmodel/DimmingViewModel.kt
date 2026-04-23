package com.nightdim.app.viewmodel

import android.app.Application
import androidx.lifecycle.*
import com.nightdim.app.repository.DimSchedule
import com.nightdim.app.repository.DimmingPreferences
import com.nightdim.app.utils.ScheduleHelper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch


class DimmingViewModel(application: Application) : AndroidViewModel(application) {


    private val prefs = DimmingPreferences(application)




    val isDimmingEnabled: LiveData<Boolean> = prefs.isDimmingEnabled.asLiveData()

    /** Current night schedule */
    val schedule: LiveData<DimSchedule> = prefs.schedule.asLiveData()

    /** Dim intensity: 0=Low, 1=Medium, 2=High */
    val dimIntensity: LiveData<Int> = prefs.dimIntensity.asLiveData()

    /** Whether override feature is enabled in settings */
    val isOverrideEnabled: LiveData<Boolean> = prefs.isOverrideEnabled.asLiveData()

    /** Whether notifications are enabled */
    val isNotificationsEnabled: LiveData<Boolean> = prefs.isNotificationsEnabled.asLiveData()

    /** Timestamp when dimming started (for usage stats) */
    val dimmingStartTime: LiveData<Long> = prefs.dimmingStartTime.asLiveData()

    /** Whether an override is currently active */
    private val _isOverrideActive = MutableLiveData(false)
    val isOverrideActive: LiveData<Boolean> = _isOverrideActive

    /** Status message shown on dashboard (e.g., "Dimming starts at 10:00 PM") */
    private val _statusMessage = MutableLiveData<String>()
    val statusMessage: LiveData<String> = _statusMessage

    /** Usage duration in minutes (how long user used phone after dimming started) */
    val usageDurationMinutes: LiveData<Long> = dimmingStartTime.map { startTime ->
        if (startTime == 0L) 0L
        else (System.currentTimeMillis() - startTime) / 60000L
    }

    init {
        // Check if an override is currently active on startup
        checkOverrideStatus()
    }

    // ===================== ACTIONS =====================

    /**
     * Toggle the master dimming on/off switch.
     * Also schedules or cancels the alarm accordingly.
     */
    fun toggleDimming(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setDimmingEnabled(enabled)
            val currentSchedule = prefs.schedule.first()

            if (enabled) {
                // Schedule the alarm for tonight
                ScheduleHelper.scheduleNextAlarm(getApplication(), currentSchedule)
                updateStatusMessage(currentSchedule, true)
            } else {
                // Cancel all scheduled alarms and stop any active service
                ScheduleHelper.cancelAlarm(getApplication())
                ScheduleHelper.stopDimmingService(getApplication())
                prefs.setDimmingStartTime(0L)
                _statusMessage.value = "Dimming is disabled"
            }
        }
    }

    /**
     * Save a new schedule and reschedule the alarm if dimming is enabled.
     */
    fun saveSchedule(schedule: DimSchedule) {
        viewModelScope.launch {
            prefs.saveSchedule(schedule)
            val isEnabled = prefs.isDimmingEnabled.first()
            if (isEnabled) {
                ScheduleHelper.scheduleNextAlarm(getApplication(), schedule)
            }
            updateStatusMessage(schedule, isEnabled)
        }
    }

    /** Update the dim intensity level */
    fun setDimIntensity(intensity: Int) {
        viewModelScope.launch {
            prefs.setDimIntensity(intensity)
            // If service is running, it will pick up the new intensity on next cycle
        }
    }

    /** Toggle the override feature in settings */
    fun setOverrideEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setOverrideEnabled(enabled)
        }
    }

    /** Toggle notifications in settings */
    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setNotificationsEnabled(enabled)
        }
    }

    /**
     * Activate emergency override — disables dimming for 15 minutes.
     * After 15 minutes, dimming resumes automatically.
     */
    fun activateOverride() {
        viewModelScope.launch {
            val overrideEndTime = System.currentTimeMillis() + (15 * 60 * 1000L)
            prefs.setOverrideEndTime(overrideEndTime)
            _isOverrideActive.value = true

            // Stop the dimming service temporarily
            ScheduleHelper.stopDimmingService(getApplication())

            // Schedule a restart after 15 minutes
            ScheduleHelper.scheduleOverrideExpiry(getApplication(), overrideEndTime)
        }
    }

    /**
     * Deactivate override and resume dimming.
     */
    fun deactivateOverride() {
        viewModelScope.launch {
            prefs.setOverrideEndTime(0L)
            _isOverrideActive.value = false
            // Dimming will resume via the scheduled alarm
        }
    }

    /** Reset all settings to defaults */
    fun resetAllSettings() {
        viewModelScope.launch {
            ScheduleHelper.cancelAlarm(getApplication())
            ScheduleHelper.stopDimmingService(getApplication())
            prefs.resetAll()
            _statusMessage.value = "Settings reset to defaults"
            _isOverrideActive.value = false
        }
    }

    /** Called after onboarding is complete */
    fun markOnboardingComplete() {
        viewModelScope.launch {
            prefs.setFirstLaunchComplete()
        }
    }

    // ===================== PRIVATE HELPERS =====================

    private fun checkOverrideStatus() {
        viewModelScope.launch {
            val overrideEndTime = prefs.overrideEndTime.first()
            _isOverrideActive.value = overrideEndTime > System.currentTimeMillis()
        }
    }

    private suspend fun updateStatusMessage(schedule: DimSchedule, isEnabled: Boolean) {
        _statusMessage.value = if (isEnabled) {
            "Dimming scheduled: ${schedule.formattedStartTime()} – ${schedule.formattedEndTime()}"
        } else {
            "Dimming is disabled"
        }
    }
}
