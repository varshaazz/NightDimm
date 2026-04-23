package com.nightdim.app.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.*
import android.view.*
import android.widget.FrameLayout
import androidx.core.app.NotificationCompat
import com.nightdim.app.R
import com.nightdim.app.repository.DimmingPreferences
import com.nightdim.app.ui.home.HomeActivity
import com.nightdim.app.utils.ScheduleHelper
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first


class DimmingService : Service() {

    companion object {

        const val ACTION_START_DIMMING = "com.nightdim.app.START_DIMMING"
        const val ACTION_STOP_DIMMING = "com.nightdim.app.STOP_DIMMING"
        const val ACTION_OVERRIDE = "com.nightdim.app.OVERRIDE"
        const val ACTION_RESUME = "com.nightdim.app.RESUME"

        // Notification configuration
        const val NOTIFICATION_ID = 1001
        const val CHANNEL_ID = "nightdim_channel"
        const val CHANNEL_NAME = "Night Dimming"


        private val DIM_ALPHA_LOW = floatArrayOf(0.15f, 0.30f, 0.45f)    // Low preset stages
        private val DIM_ALPHA_MEDIUM = floatArrayOf(0.25f, 0.45f, 0.65f)  // Medium preset stages
        private val DIM_ALPHA_HIGH = floatArrayOf(0.40f, 0.60f, 0.80f)    // High preset stages

        // Time thresholds for progressive dimming (in milliseconds)
        private const val STAGE_1_DURATION = 30 * 60 * 1000L  // 0–30 minutes: light dim
        private const val STAGE_2_DURATION = 30 * 60 * 1000L  // 30–60 minutes: medium dim

    }


    private lateinit var windowManager: WindowManager

    // The actual overlay view that creates the dim effect
    private var overlayView: View? = null

    // FrameLayout to hold the overlay (required for WindowManager)
    private var overlayLayout: FrameLayout? = null

    // Coroutine scope for async operations within the service
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    // Job for the dimming update loop
    private var dimmingJob: Job? = null

    // Repository for reading settings
    private lateinit var prefs: DimmingPreferences

    // When did the current dim session start?
    private var dimmingStartTime: Long = 0L

    // Current overlay alpha (0f to 1f)
    private var currentAlpha: Float = 0f

    // Is dimming currently paused due to override?
    private var isOverriding = false

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = DimmingPreferences(applicationContext)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_DIMMING -> {
                dimmingStartTime = System.currentTimeMillis()
                startForeground(NOTIFICATION_ID, buildNotification(false))
                startDimming()
                recordDimmingStart()
            }
            ACTION_STOP_DIMMING -> {
                stopDimming()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            ACTION_OVERRIDE -> {
                // Temporarily hide the overlay for 15 minutes
                activateOverride()
            }
            ACTION_RESUME -> {
                // Resume dimming after override expires
                deactivateOverride()
            }
        }
        // START_STICKY: If service is killed, system will try to restart it
        return START_STICKY
    }


    private fun startDimming() {
        if (!isOverriding) {
            createOverlay()
            startProgressiveDimming()
        }
    }


    private fun createOverlay() {
        if (overlayView != null) return // Already created

        // Create a black view — this IS the dim overlay
        overlayLayout = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            alpha = 0f // Start invisible, will fade in
        }

        // WindowManager layout parameters define how the overlay behaves
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,  // Full screen width
            WindowManager.LayoutParams.MATCH_PARENT,  // Full screen height
            // TYPE_APPLICATION_OVERLAY: Appears on top of all apps (requires SYSTEM_ALERT_WINDOW)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // NOT_FOCUSABLE: User can still interact with apps underneath
            // NOT_TOUCHABLE: Touches pass through the overlay to the app below
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT  // Allows transparency
        )

        try {
            windowManager.addView(overlayLayout, params)
            overlayView = overlayLayout
        } catch (e: Exception) {
            // Permission not granted — stop service gracefully
            stopSelf()
        }
    }


    private fun startProgressiveDimming() {
        dimmingJob?.cancel()
        dimmingJob = serviceScope.launch {
            while (isActive && !isOverriding) {
                updateDimLevel()
                delay(30_000L) // Update every 30 seconds
            }
        }
    }


    private suspend fun updateDimLevel() {
        val intensity = try { prefs.dimIntensity.first() } catch (e: Exception) { 1 }
        val alphaLevels = when (intensity) {
            0 -> DIM_ALPHA_LOW
            2 -> DIM_ALPHA_HIGH
            else -> DIM_ALPHA_MEDIUM
        }

        val elapsed = System.currentTimeMillis() - dimmingStartTime
        val targetAlpha = when {
            elapsed < STAGE_1_DURATION -> {
                // Stage 1: Gradually fade in to light dim over 30 minutes
                val progress = elapsed.toFloat() / STAGE_1_DURATION
                alphaLevels[0] * progress
            }
            elapsed < STAGE_1_DURATION + STAGE_2_DURATION -> {
                // Stage 2: Increase to medium dim between 30–60 minutes
                val progress = (elapsed - STAGE_1_DURATION).toFloat() / STAGE_2_DURATION
                alphaLevels[0] + (alphaLevels[1] - alphaLevels[0]) * progress
            }
            else -> {
                // Stage 3: Strong dim after 60 minutes (stays here)
                val extraTime = elapsed - STAGE_1_DURATION - STAGE_2_DURATION
                val progress = (extraTime.toFloat() / (30 * 60 * 1000L)).coerceAtMost(1f)
                alphaLevels[1] + (alphaLevels[2] - alphaLevels[1]) * progress
            }
        }

        // Animate smoothly to the target alpha
        animateToAlpha(targetAlpha)
    }


    private fun animateToAlpha(targetAlpha: Float) {
        overlayLayout?.let { overlay ->
            // Use ValueAnimator for smooth transition over 2 seconds
            val startAlpha = overlay.alpha
            val diff = targetAlpha - startAlpha

            // Only animate if there's a meaningful change
            if (Math.abs(diff) < 0.01f) return

            // Animate in small steps for smoothness
            serviceScope.launch {
                val steps = 20
                val stepDuration = 100L // 100ms per step = 2 second total
                for (i in 1..steps) {
                    val newAlpha = startAlpha + diff * (i.toFloat() / steps)
                    overlay.alpha = newAlpha.coerceIn(0f, 0.95f) // Never fully black
                    delay(stepDuration)
                }
                currentAlpha = targetAlpha
            }
        }
    }


    private fun activateOverride() {
        isOverriding = true
        dimmingJob?.cancel()

        // Fade out the overlay smoothly
        overlayLayout?.let { overlay ->
            serviceScope.launch {
                val startAlpha = overlay.alpha
                val steps = 30
                for (i in steps downTo 0) {
                    overlay.alpha = startAlpha * (i.toFloat() / steps)
                    delay(50L)
                }
            }
        }

        // Update notification to show override is active
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(NOTIFICATION_ID, buildNotification(true))
    }


    private fun deactivateOverride() {
        isOverriding = false
        startProgressiveDimming()

        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(NOTIFICATION_ID, buildNotification(false))
    }


    private fun stopDimming() {
        dimmingJob?.cancel()
        overlayView?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
                // View may have already been removed
            }
        }
        overlayView = null
        overlayLayout = null
        isOverriding = false
    }


    private fun recordDimmingStart() {
        serviceScope.launch {
            prefs.setDimmingStartTime(System.currentTimeMillis())
        }
    }


    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_LOW  // Low importance = no sound, no popup
        ).apply {
            description = "Shows when night dimming is active"
            setShowBadge(false)
        }
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
    }


    private fun buildNotification(isOverrideActive: Boolean): Notification {
        // Tap notification → open app
        val openAppIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, HomeActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Override action button in notification
        val overrideIntent = Intent(this, DimmingService::class.java).apply {
            action = ACTION_OVERRIDE
        }
        val overridePendingIntent = PendingIntent.getService(
            this, 1, overrideIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Stop dimming action in notification
        val stopIntent = Intent(this, DimmingService::class.java).apply {
            action = ACTION_STOP_DIMMING
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 2, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(if (isOverrideActive) "🌙 Dimming Paused" else "🌙 Night Dimming Active")
            .setContentText(
                if (isOverrideActive) "Override active — dimming resumes in 15 min"
                else "Gradually dimming your screen to reduce usage"
            )
            .setSmallIcon(android.R.drawable.ic_lock_idle_low_battery)
            .setContentIntent(openAppIntent)
            .setOngoing(true)  // User can't swipe away
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .apply {
                if (!isOverrideActive) {
                    addAction(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        "Override (15 min)",
                        overridePendingIntent
                    )
                }
                addAction(
                    android.R.drawable.ic_delete,
                    "Stop Dimming",
                    stopPendingIntent
                )
            }
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopDimming()
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
