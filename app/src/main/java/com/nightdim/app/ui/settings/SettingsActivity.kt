package com.nightdim.app.ui.settings

import android.app.TimePickerDialog
import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.nightdim.app.databinding.ActivitySettingsBinding
import com.nightdim.app.repository.DimSchedule
import com.nightdim.app.viewmodel.DimmingViewModel
import java.util.Calendar

/**
 * SettingsActivity — Configuration Screen
 *
 * Allows users to configure:
 * 1. Night schedule (start time + end time)
 * 2. Dim intensity (Low / Medium / High)
 * 3. Override feature toggle
 * 4. Notifications toggle
 * 5. Reset to defaults
 *
 * Uses TimePickerDialog for schedule selection — feels native to Android.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private val viewModel: DimmingViewModel by viewModels()

    // Temporary state while user is editing schedule
    private var pendingStartHour = 22
    private var pendingStartMinute = 0
    private var pendingEndHour = 6
    private var pendingEndMinute = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbar()
        setupObservers()
        setupClickListeners()
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.apply {
            title = "Settings"
            setDisplayHomeAsUpEnabled(true)  // Back arrow
        }
    }

    private fun setupObservers() {

        // Populate schedule fields when data loads
        viewModel.schedule.observe(this) { schedule ->
            pendingStartHour = schedule.startHour
            pendingStartMinute = schedule.startMinute
            pendingEndHour = schedule.endHour
            pendingEndMinute = schedule.endMinute

            binding.tvStartTime.text = schedule.formattedStartTime()
            binding.tvEndTime.text = schedule.formattedEndTime()
        }

        // Sync intensity radio buttons
        viewModel.dimIntensity.observe(this) { intensity ->
            val btnId = when (intensity) {
                0 -> binding.rbLow.id
                2 -> binding.rbHigh.id
                else -> binding.rbMedium.id
            }
            binding.rgIntensity.check(btnId)
        }

        // Sync override toggle
        viewModel.isOverrideEnabled.observe(this) { isEnabled ->
            binding.switchOverride.isChecked = isEnabled
        }

        // Sync notifications toggle
        viewModel.isNotificationsEnabled.observe(this) { isEnabled ->
            binding.switchNotifications.isChecked = isEnabled
        }
    }

    private fun setupClickListeners() {

        // Start time picker
        binding.btnPickStartTime.setOnClickListener {
            showTimePicker(
                initialHour = pendingStartHour,
                initialMinute = pendingStartMinute,
                title = "Select Start Time"
            ) { hour, minute ->
                pendingStartHour = hour
                pendingStartMinute = minute
                binding.tvStartTime.text = formatTime(hour, minute)
            }
        }

        // End time picker
        binding.btnPickEndTime.setOnClickListener {
            showTimePicker(
                initialHour = pendingEndHour,
                initialMinute = pendingEndMinute,
                title = "Select End Time"
            ) { hour, minute ->
                pendingEndHour = hour
                pendingEndMinute = minute
                binding.tvEndTime.text = formatTime(hour, minute)
            }
        }

        // Save schedule button
        binding.btnSaveSchedule.setOnClickListener {
            val newSchedule = DimSchedule(
                startHour = pendingStartHour,
                startMinute = pendingStartMinute,
                endHour = pendingEndHour,
                endMinute = pendingEndMinute
            )
            viewModel.saveSchedule(newSchedule)
            Snackbar.make(binding.root, "Schedule saved ✓", Snackbar.LENGTH_SHORT).show()
        }

        // Intensity selection
        binding.rgIntensity.setOnCheckedChangeListener { _, checkedId ->
            val intensity = when (checkedId) {
                binding.rbLow.id -> 0
                binding.rbHigh.id -> 2
                else -> 1
            }
            viewModel.setDimIntensity(intensity)
        }

        // Override toggle
        binding.switchOverride.setOnCheckedChangeListener { _, isChecked ->
            if (binding.switchOverride.isPressed) {
                viewModel.setOverrideEnabled(isChecked)
            }
        }

        // Notifications toggle
        binding.switchNotifications.setOnCheckedChangeListener { _, isChecked ->
            if (binding.switchNotifications.isPressed) {
                viewModel.setNotificationsEnabled(isChecked)
            }
        }

        // Reset all settings
        binding.btnReset.setOnClickListener {
            showResetConfirmDialog()
        }
    }

    /**
     * Show a native Android TimePickerDialog.
     * @param initialHour Starting hour to display (0–23)
     * @param initialMinute Starting minute to display
     * @param title Hint shown above the time picker
     * @param onTimeSet Callback with selected hour and minute
     */
    private fun showTimePicker(
        initialHour: Int,
        initialMinute: Int,
        title: String,
        onTimeSet: (Int, Int) -> Unit
    ) {
        TimePickerDialog(
            this,
            android.R.style.Theme_Material_Dialog,  // Dark theme for dialog
            { _, hour, minute ->
                onTimeSet(hour, minute)
            },
            initialHour,
            initialMinute,
            false  // 12-hour format with AM/PM
        ).show()
    }

    /**
     * Format hour (0–23) and minute to "12:00 AM" style string.
     */
    private fun formatTime(hour: Int, minute: Int): String {
        val period = if (hour < 12) "AM" else "PM"
        val h = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        return "%d:%02d %s".format(h, minute, period)
    }

    private fun showResetConfirmDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Reset All Settings?")
            .setMessage(
                "This will reset your schedule, intensity, and all preferences to defaults. " +
                        "Dimming will also be disabled."
            )
            .setPositiveButton("Reset") { _, _ ->
                viewModel.resetAllSettings()
                Snackbar.make(binding.root, "Settings reset to defaults", Snackbar.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }
}
