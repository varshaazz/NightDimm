package com.nightdim.app.ui.onboarding

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.animation.AnimationUtils
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.nightdim.app.R
import com.nightdim.app.databinding.ActivityOnboardingBinding
import com.nightdim.app.repository.DimmingPreferences
import com.nightdim.app.ui.home.HomeActivity
import com.nightdim.app.utils.PermissionHelper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch


class OnboardingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOnboardingBinding

    // Starts at -1 so first showPage(0) is always treated as a forward move.
    private var currentPage = -1
    private val totalPages = 4

    // Returns from the system Overlay Permission settings screen
    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        updatePermissionCard()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        lifecycleScope.launch {
            val prefs = DimmingPreferences(applicationContext)
            if (!prefs.isFirstLaunch.first()) {
                goToHome()          // Already onboarded → skip
                return@launch
            }
            initUi()
        }
    }

    private fun initUi() {
        binding = ActivityOnboardingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        showPage(0)

        binding.btnNext.setOnClickListener {
            if (currentPage < totalPages - 1) showPage(currentPage + 1)
            else finishOnboarding()
        }

        binding.btnSkip.setOnClickListener {
            showPage(totalPages - 2)    // jump to permissions page
        }

        binding.btnGrantPermission.setOnClickListener {
            overlayPermissionLauncher.launch(PermissionHelper.overlayPermissionIntent(this))
        }
    }

    /**
     * Navigate to a page with a slide/fade animation.
     *  Forward  → slide in from right / slide out to left
     *  Backward → simple fade
     */
    private fun showPage(index: Int) {
        val isForward = index > currentPage
        currentPage = index

        val animIn  = if (isForward) R.anim.slide_in_right else R.anim.fade_in
        val animOut = if (isForward) R.anim.slide_out_left  else R.anim.fade_out

        // Animate out
        binding.ivPageIcon.startAnimation(AnimationUtils.loadAnimation(this, animOut))
        binding.tvPageTitle.startAnimation(AnimationUtils.loadAnimation(this, animOut))
        binding.tvPageDescription.startAnimation(AnimationUtils.loadAnimation(this, animOut))

        // Set new content
        when (index) {
            0 -> populateWelcome()
            1 -> populateHowItWorks()
            2 -> populatePermissions()
            3 -> populateReady()
        }

        // Animate in
        binding.ivPageIcon.startAnimation(AnimationUtils.loadAnimation(this, animIn))
        binding.tvPageTitle.startAnimation(AnimationUtils.loadAnimation(this, animIn))
        binding.tvPageDescription.startAnimation(AnimationUtils.loadAnimation(this, animIn))

        updateDots(index)

        binding.btnSkip.visibility = if (index < totalPages - 2) View.VISIBLE else View.GONE
        binding.btnNext.text =
            if (index == totalPages - 1) getString(R.string.btn_get_started)
            else getString(R.string.btn_next)
    }

    // ─── Page content ────────────────────────────────────────────────────────

    private fun populateWelcome() = with(binding) {
        ivPageIcon.setImageResource(android.R.drawable.ic_menu_view)
        tvPageTitle.text = getString(R.string.onboarding_welcome_title)
        tvPageDescription.text = getString(R.string.onboarding_welcome_desc)
        cardPermission.visibility = View.GONE
    }

    private fun populateHowItWorks() = with(binding) {
        ivPageIcon.setImageResource(android.R.drawable.ic_menu_recent_history)
        tvPageTitle.text = getString(R.string.onboarding_how_title)
        tvPageDescription.text =
            "🌙  Set a night schedule (e.g. 10 PM – 6 AM)\n\n" +
            "🔆  Screen dims gradually over the first hour:\n" +
            "    • 0–30 min  →  barely noticeable\n" +
            "    • 30–60 min →  noticeably darker\n" +
            "    • 60+ min   →  quite dark\n\n" +
            "⚡  Need a break? Tap Override for 15 minutes.\n\n" +
            "✅  You stay in full control — always."
        cardPermission.visibility = View.GONE
    }

    private fun populatePermissions() = with(binding) {
        ivPageIcon.setImageResource(android.R.drawable.ic_lock_lock)
        tvPageTitle.text = getString(R.string.onboarding_perm_title)
        tvPageDescription.text =
            "NightDim needs the \"Display over other apps\" permission to draw its " +
            "dimming overlay on top of any app.\n\n" +
            "This is the only permission we need. No internet, no data collection."
        cardPermission.visibility = View.VISIBLE
        updatePermissionCard()
    }

    private fun populateReady() = with(binding) {
        ivPageIcon.setImageResource(android.R.drawable.ic_menu_day)
        tvPageTitle.text = getString(R.string.onboarding_ready_title)
        tvPageDescription.text =
            "NightDim is ready to help you wind down at night.\n\n" +
            "On the next screen, set your schedule and toggle dimming ON.\n\n" +
            "Sweet dreams 🌙"
        cardPermission.visibility = View.GONE
    }

    // ─── Helpers ─────────────────────────────────────────────────────────────

    /** Refresh the permission card to match the current grant state. */
    private fun updatePermissionCard() {
        val granted = PermissionHelper.hasOverlayPermission(this)
        with(binding) {
            if (granted) {
                tvPermissionStatus.text = getString(R.string.permission_granted)
                tvPermissionStatus.setTextColor(getColor(android.R.color.holo_green_light))
                btnGrantPermission.text = getString(R.string.permission_granted)
                btnGrantPermission.isEnabled = false
            } else {
                tvPermissionStatus.text = getString(R.string.permission_not_granted)
                tvPermissionStatus.setTextColor(getColor(android.R.color.holo_orange_light))
                btnGrantPermission.text = getString(R.string.btn_grant_permission)
                btnGrantPermission.isEnabled = true
            }
        }
    }

    /** Active dot = fully opaque; others = 30% opacity. */
    private fun updateDots(active: Int) {
        listOf(binding.dot0, binding.dot1, binding.dot2, binding.dot3)
            .forEachIndexed { i, dot -> dot.alpha = if (i == active) 1f else 0.3f }
    }

    private fun finishOnboarding() {
        lifecycleScope.launch {
            DimmingPreferences(applicationContext).setFirstLaunchComplete()
            goToHome()
        }
    }

    private fun goToHome() {
        startActivity(Intent(this, HomeActivity::class.java))
        finish()
    }
}
