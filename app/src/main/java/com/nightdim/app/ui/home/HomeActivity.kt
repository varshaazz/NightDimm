package com.nightdim.app.ui.home

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.nightdim.app.databinding.ActivityHomeBinding
import com.nightdim.app.ui.settings.SettingsActivity
import com.nightdim.app.utils.PermissionHelper
import com.nightdim.app.utils.ScheduleHelper
import com.nightdim.app.viewmodel.DimmingViewModel
import kotlinx.coroutines.launch


class HomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHomeBinding

    // Shared ViewModel — survives rotation and is shared with settings
    private val viewModel: DimmingViewModel by viewModels()

    // Launcher for overlay permission (in case user navigates here without granting)
    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        // Check result and update UI
        if (PermissionHelper.hasOverlayPermission(this)) {
            showSnackbar("Permission granted! You can now enable dimming.")
        } else {
            showSnackbar("Permission needed for dimming to work.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbar()
        setupObservers()
        setupClickListeners()

        // If currently within schedule, check if service should be running
        checkAndSyncDimmingState()
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.title = "NightDim"
    }


    private fun setupObservers() {

        // Master toggle state
        viewModel.isDimmingEnabled.observe(this) { isEnabled ->
            binding.switchDimming.isChecked = isEnabled
            updateStatusIndicator(isEnabled)
        }

        // Night schedule display
        viewModel.schedule.observe(this) { schedule ->
            binding.tvScheduleValue.text =
                "${schedule.formattedStartTime()} – ${schedule.formattedEndTime()}"
        }

        // Status message (e.g., "Dimming scheduled for 10:00 PM")
        viewModel.statusMessage.observe(this) { message ->
            binding.tvStatusMessage.text = message
        }

        // Override state — show/hide override buttons
        viewModel.isOverrideActive.observe(this) { isActive ->
            binding.btnOverride.visibility = if (isActive) View.GONE else View.VISIBLE
            binding.btnResumeFromOverride.visibility = if (isActive) View.VISIBLE else View.GONE
            binding.tvOverrideStatus.visibility = if (isActive) View.VISIBLE else View.GONE
        }

        // Whether the override button is enabled in settings
        viewModel.isOverrideEnabled.observe(this) { isEnabled ->
            val isDimming = viewModel.isDimmingEnabled.value == true
            binding.btnOverride.visibility =
                if (isEnabled && isDimming && ScheduleHelper.isWithinSchedule(
                        viewModel.schedule.value ?: return@observe
                    )
                ) View.VISIBLE else View.GONE
        }

        // Usage stats
        viewModel.usageDurationMinutes.observe(this) { minutes ->
            if (minutes > 0) {
                binding.cardUsageStats.visibility = View.VISIBLE
                binding.tvUsageDuration.text = "$minutes min"
                binding.tvUsageMessage.text = when {
                    minutes < 15 -> "Just getting started tonight 🌙"
                    minutes < 30 -> "You've been on your phone for a bit"
                    minutes < 60 -> "Consider putting your phone down soon"
                    else -> "Time to rest! Your eyes will thank you 😴"
                }
            } else {
                binding.cardUsageStats.visibility = View.GONE
            }
        }
    }

    /**
     * Set up all button click handlers.
     */
    private fun setupClickListeners() {

        // Master dimming toggle
        binding.switchDimming.setOnCheckedChangeListener { _, isChecked ->
            // Only act if the toggle was changed by user (not by observer update)
            if (binding.switchDimming.isPressed) {
                onDimmingToggled(isChecked)
            }
        }

        // Settings button
        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        // Emergency override button (disables dimming for 15 min)
        binding.btnOverride.setOnClickListener {
            showOverrideConfirmDialog()
        }

        // Resume button (cancels the override early)
        binding.btnResumeFromOverride.setOnClickListener {
            viewModel.deactivateOverride()
            showSnackbar("Override cancelled. Dimming is resuming.")
        }

        // Status card tap → go to settings for schedule
        binding.cardSchedule.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
    }

    /**
     * Handle the master toggle being switched by the user.
     */
    private fun onDimmingToggled(isEnabled: Boolean) {
        if (isEnabled) {
            // Check overlay permission before enabling
            if (!PermissionHelper.hasOverlayPermission(this)) {
                // Revert the toggle and show permission dialog
                binding.switchDimming.isChecked = false
                showPermissionRequiredDialog()
                return
            }
        }

        viewModel.toggleDimming(isEnabled)
        showSnackbar(if (isEnabled) "Night dimming enabled" else "Night dimming disabled")
    }

    /**
     * Update the visual status indicator (Active/Inactive chip).
     */
    private fun updateStatusIndicator(isEnabled: Boolean) {
        binding.chipStatus.apply {
            text = if (isEnabled) "● Active" else "○ Inactive"
            setChipBackgroundColorResource(
                if (isEnabled) android.R.color.holo_green_dark
                else android.R.color.darker_gray
            )
        }
    }

    /**
     * Show a confirmation dialog before activating override.
     */
    private fun showOverrideConfirmDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Pause Dimming?")
            .setMessage("This will pause dimming for 15 minutes, then it will resume automatically.")
            .setPositiveButton("Pause for 15 min") { _, _ ->
                viewModel.activateOverride()
                showSnackbar("Dimming paused for 15 minutes")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /**
     * Show permission required dialog.
     */
    private fun showPermissionRequiredDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Permission Required")
            .setMessage(
                "NightDim needs the \"Display over other apps\" permission to draw " +
                        "the dimming overlay.\n\nTap Grant to open Settings and enable it."
            )
            .setPositiveButton("Grant Permission") { _, _ ->
                val intent = PermissionHelper.overlayPermissionIntent(this)
                overlayPermissionLauncher.launch(intent)
            }
            .setNegativeButton("Not Now", null)
            .show()
    }

    /**
     * Check if dimming should be active right now (e.g., app opened during scheduled window).
     */
    private fun checkAndSyncDimmingState() {
        val isEnabled = viewModel.isDimmingEnabled.value ?: false
        val schedule = viewModel.schedule.value ?: return

        if (isEnabled && ScheduleHelper.isWithinSchedule(schedule)) {
            // We're in the dimming window — make sure the service is running
            ScheduleHelper.startDimmingService(this)
        }
    }

    private fun showSnackbar(message: String) {
        Snackbar.make(binding.root, message, Snackbar.LENGTH_SHORT).show()
    }

    override fun onResume() {
        super.onResume()
        // Refresh permission status in case user just came back from settings
        if (!PermissionHelper.hasOverlayPermission(this) && viewModel.isDimmingEnabled.value == true) {
            showSnackbar("Overlay permission was revoked — dimming disabled")
            viewModel.toggleDimming(false)
        }
    }
}
