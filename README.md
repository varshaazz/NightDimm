# 🌙 NightDim — Adaptive Night Screen Dimming

> Reduce excessive mobile usage at night through gentle, progressive screen dimming.
> Non-restrictive • Privacy-focused • Fully offline • Material Design Dark Theme

---

## Table of Contents

1. [Project Structure](#project-structure)
2. [Architecture Overview](#architecture-overview)
3. [How the Dimming Works](#how-the-dimming-works)
4. [Step-by-Step Setup](#step-by-step-setup)
5. [Running the App](#running-the-app)
6. [Configuration Reference](#configuration-reference)
7. [Permissions Explained](#permissions-explained)
8. [Troubleshooting](#troubleshooting)
9. [Extending the App](#extending-the-app)

---

## Project Structure

```
NightDim/
├── app/
│   ├── build.gradle                          ← App-level dependencies & SDK config
│   ├── proguard-rules.pro                    ← ProGuard keep rules
│   └── src/main/
│       ├── AndroidManifest.xml               ← Permissions, activities, services
│       ├── java/com/nightdim/app/
│       │   ├── NightDimApplication.kt        ← Global app init (forces dark mode)
│       │   ├── repository/
│       │   │   └── DimmingPreferences.kt     ← DataStore storage (all settings)
│       │   ├── viewmodel/
│       │   │   ├── DimmingViewModel.kt       ← Business logic + LiveData
│       │   │   └── DimmingViewModelFactory.kt
│       │   ├── service/
│       │   │   └── DimmingService.kt         ← Foreground service + overlay engine
│       │   ├── receiver/
│       │   │   ├── AlarmReceiver.kt          ← AlarmManager trigger handler
│       │   │   └── BootReceiver.kt           ← Restores schedule after reboot
│       │   ├── utils/
│       │   │   ├── ScheduleHelper.kt         ← AlarmManager + service control
│       │   │   └── PermissionHelper.kt       ← Permission checks + intent helpers
│       │   └── ui/
│       │       ├── onboarding/
│       │       │   └── OnboardingActivity.kt ← 4-page first-launch flow
│       │       ├── home/
│       │       │   └── HomeActivity.kt       ← Dashboard (toggle, status, override)
│       │       └── settings/
│       │           └── SettingsActivity.kt   ← Schedule picker, intensity, prefs
│       └── res/
│           ├── layout/
│           │   ├── activity_onboarding.xml
│           │   ├── activity_home.xml
│           │   └── activity_settings.xml
│           ├── values/
│           │   ├── colors.xml                ← Full dark-theme palette
│           │   ├── strings.xml               ← All user-facing strings
│           │   └── themes.xml                ← Material3 dark theme
│           ├── color/
│           │   ├── switch_thumb_color.xml    ← State-aware switch thumb tint
│           │   └── switch_track_color.xml    ← State-aware switch track tint
│           ├── drawable/
│           │   ├── dot_indicator.xml         ← Onboarding page dots
│           │   ├── bg_warning_banner.xml     ← Override-active banner bg
│           │   └── ic_launcher_foreground.xml← Crescent moon app icon
│           ├── anim/
│           │   ├── fade_in.xml / fade_out.xml
│           │   ├── slide_in_right.xml
│           │   └── slide_out_left.xml
│           └── xml/
│               ├── backup_rules.xml
│               └── data_extraction_rules.xml
├── build.gradle                              ← Project-level Gradle config
├── settings.gradle                           ← Module declarations
└── gradle.properties                         ← Build tuning flags
```

---

## Architecture Overview

```
┌─────────────────────────────────────────────────────────┐
│                        UI LAYER                         │
│  OnboardingActivity → HomeActivity → SettingsActivity   │
│          (observe LiveData, dispatch user actions)       │
└────────────────────────┬────────────────────────────────┘
                         │ observes / calls
┌────────────────────────▼────────────────────────────────┐
│                    VIEWMODEL LAYER                       │
│              DimmingViewModel (AndroidViewModel)         │
│   • Holds LiveData exposed to the UI                     │
│   • Contains all business logic (toggle, override, etc.) │
│   • Survives screen rotations                            │
└───────────────┬─────────────────────┬───────────────────┘
                │ reads/writes        │ uses
┌───────────────▼──────┐  ┌──────────▼──────────────────┐
│   REPOSITORY LAYER   │  │        UTILS / INFRA         │
│  DimmingPreferences  │  │  ScheduleHelper              │
│  (Jetpack DataStore) │  │  PermissionHelper            │
│  • All user settings │  │  AlarmManager scheduling     │
│  • Schedule storage  │  │  DimmingService start/stop   │
└──────────────────────┘  └─────────────────────────────┘
                                        │
                         ┌──────────────▼──────────────┐
                         │      BACKGROUND INFRA        │
                         │  DimmingService (Foreground) │
                         │  AlarmReceiver (Scheduling)  │
                         │  BootReceiver (Reboot fix)   │
                         └─────────────────────────────┘
```

**Pattern:** MVVM (Model–View–ViewModel)
**Storage:** Jetpack DataStore (Preferences)
**Scheduling:** AlarmManager with `setExactAndAllowWhileIdle`
**Overlay:** `WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY`

---

## How the Dimming Works

### The Overlay

`DimmingService` draws a **fullscreen black `FrameLayout`** using `WindowManager`:

```
WindowManager.LayoutParams(
    MATCH_PARENT, MATCH_PARENT,
    TYPE_APPLICATION_OVERLAY,      // Requires SYSTEM_ALERT_WINDOW
    FLAG_NOT_FOCUSABLE             // Touches pass through to apps below
        or FLAG_NOT_TOUCHABLE,
    PixelFormat.TRANSLUCENT        // Alpha transparency works
)
```

The overlay is transparent (`alpha = 0f`) at start and gradually increases.
It is **not** a brightness change — it's a semi-opaque layer sitting above all apps.

### Progressive Dimming Schedule

| Elapsed Time  | Alpha (Medium preset) | Experience        |
|---------------|----------------------|-------------------|
| 0 – 30 min    | 0.0 → 0.25           | Barely noticeable |
| 30 – 60 min   | 0.25 → 0.45          | Noticeably darker |
| 60+ min       | 0.45 → 0.65          | Quite uncomfortable |

The alpha is animated every **30 seconds** in **20-step smooth increments** over 2 seconds, so transitions are never jarring.

### Intensity Presets

| Preset | Stage 1 max | Stage 2 max | Stage 3 max |
|--------|-------------|-------------|-------------|
| Low    | 0.15        | 0.30        | 0.45        |
| Medium | 0.25        | 0.45        | 0.65        |
| High   | 0.40        | 0.60        | 0.80        |

> The overlay alpha never exceeds **0.95** — the screen is never fully blacked out.

### Emergency Override

1. User taps **Override (15 min)** → `ViewModel.activateOverride()`
2. ViewModel calls `ScheduleHelper.stopDimmingService()` + sets override expiry timestamp
3. `ScheduleHelper.scheduleOverrideExpiry()` fires an alarm 15 minutes later
4. `AlarmReceiver` receives `ACTION_RESUME_DIM` → calls `DimmingService.ACTION_RESUME`
5. Dimming resumes automatically

---

## Step-by-Step Setup

### Prerequisites

| Tool            | Required Version    |
|-----------------|---------------------|
| Android Studio  | Hedgehog (2023.1.1) or newer |
| JDK             | 17 (bundled with Android Studio) |
| Android SDK     | API 26 (Android 8.0) minimum |
| Android device/emulator | API 26+ |

### 1 · Clone / Download the Project

```bash
# If you have it as a zip, extract it. Otherwise:
git clone <your-repo-url> NightDim
cd NightDim
```

### 2 · Open in Android Studio

1. Launch **Android Studio**
2. Click **File → Open**
3. Navigate to the `NightDim/` folder and click **OK**
4. Wait for Gradle sync to complete (watch the bottom status bar)

### 3 · Verify SDK Installation

In Android Studio:
- **File → Project Structure → SDK Location**
- Ensure Android SDK is installed
- **SDK Manager → SDK Platforms:** Install **API 34** (target) and **API 26** (minimum)

### 4 · Connect a Device or Start an Emulator

**Physical device (recommended for overlay testing):**
1. Enable **Developer Options** on your Android phone:
   - Settings → About Phone → tap "Build Number" 7 times
2. Enable **USB Debugging**
3. Connect via USB
4. Accept the debugging prompt on your phone

**Emulator:**
1. **Tools → Device Manager → Create Device**
2. Choose Pixel 6 (or any phone)
3. Select system image: **API 34** (x86_64 recommended)
4. Finish and start the emulator

### 5 · Run the App

Click the **▶ Run** button (or press `Shift + F10`).

Select your device/emulator and click **OK**.

---

## Running the App — First Launch Flow

```
Launch App
    │
    ▼
OnboardingActivity (isFirstLaunch = true)
    │
    ├── Page 0: Welcome
    ├── Page 1: How It Works
    ├── Page 2: Grant Permission ──► System Settings ──► Back
    └── Page 3: Ready → "Get Started"
    │
    ▼
HomeActivity (Dashboard)
    │
    ├── Toggle dimming ON
    ├── View schedule (tap card)
    └── Settings button ──► SettingsActivity
                               ├── Set start/end time
                               ├── Choose intensity
                               └── Toggle preferences
```

### Granting the Overlay Permission

This is a **manual step** — Android does not allow apps to request this programmatically.

1. On onboarding Page 2, tap **"Grant Permission"**
2. Android opens Settings → Apps → Special App Access → Display Over Other Apps
3. Find **NightDim** and toggle it **ON**
4. Press **Back** to return to the app
5. The card will update to show ✅

---

## Configuration Reference

### Change Default Schedule

Edit `DimmingPreferences.kt` companion object:

```kotlin
// ── CHANGE THESE ──────────────────────────────
const val DEFAULT_START_HOUR   = 22   // 10:00 PM  (0–23)
const val DEFAULT_START_MINUTE = 0
const val DEFAULT_END_HOUR     = 6    // 6:00 AM
const val DEFAULT_END_MINUTE   = 0
const val DEFAULT_INTENSITY    = 1    // 0=Low 1=Medium 2=High
// ──────────────────────────────────────────────
```

### Change Override Duration (default 15 min)

Edit `DimmingViewModel.kt` → `activateOverride()`:

```kotlin
// Change 15 to any number of minutes
val overrideEndTime = System.currentTimeMillis() + (15 * 60 * 1000L)
//                                                   ^^
//                                            minutes here
```

### Change Dim Alpha Levels

Edit `DimmingService.kt` companion object:

```kotlin
// Each array: [stage1_max, stage2_max, stage3_max]
// Values: 0.0 (invisible) → 1.0 (fully black); never exceed 0.95
private val DIM_ALPHA_LOW    = floatArrayOf(0.15f, 0.30f, 0.45f)
private val DIM_ALPHA_MEDIUM = floatArrayOf(0.25f, 0.45f, 0.65f)
private val DIM_ALPHA_HIGH   = floatArrayOf(0.40f, 0.60f, 0.80f)
```

### Change Dimming Stage Durations

Edit `DimmingService.kt` companion object:

```kotlin
// Stage 1: light dim  (0 → STAGE_1_DURATION)
private const val STAGE_1_DURATION = 30 * 60 * 1000L  // 30 minutes

// Stage 2: medium dim (STAGE_1_DURATION → STAGE_1 + STAGE_2)
private const val STAGE_2_DURATION = 30 * 60 * 1000L  // 30 minutes

// Stage 3: strong dim (60 min onward, ramps over next 30 min to max)
```

### Change Update Interval (how often alpha recalculates)

Edit `DimmingService.kt` → `startProgressiveDimming()`:

```kotlin
delay(30_000L)   // 30 seconds — change to 60_000L for 1-minute intervals
```

### Change App Package Name

1. `app/build.gradle` → `applicationId "com.nightdim.app"`
2. All `package` declarations at top of each `.kt` file
3. `AndroidManifest.xml` → `package` and `intent-filter` actions that contain the package name

### Change App Colors

Edit `res/values/colors.xml`:

```xml
<color name="bg_dark">#0F0F14</color>    <!-- main background -->
<color name="card_dark">#1A1A24</color>  <!-- card surfaces   -->
<color name="accent_blue">#5B8DEF</color><!-- interactive UI  -->
<color name="accent_orange">#F5A623</color><!-- warnings       -->
```

---

## Permissions Explained

| Permission | Why It's Needed | What Happens Without It |
|---|---|---|
| `SYSTEM_ALERT_WINDOW` | Draw the dimming overlay above all apps | App cannot dim — feature entirely non-functional |
| `FOREGROUND_SERVICE` | Keep DimmingService alive in background | Android kills the service when app is backgrounded |
| `RECEIVE_BOOT_COMPLETED` | Re-schedule alarms after device restart | Schedule is lost after every reboot |
| `POST_NOTIFICATIONS` | Show "Dimming Active" notification (Android 13+) | No notification shown; service still runs |
| `SCHEDULE_EXACT_ALARM` | Trigger dimming exactly at scheduled time (Android 12+) | Falls back to inexact alarm; may fire a few minutes late |
| `WAKE_LOCK` | Keep CPU awake when dimming triggers at night | Device Doze mode might prevent alarm from firing |

---

## Troubleshooting

### "Dimming doesn't start at the scheduled time"

1. Check **SCHEDULE_EXACT_ALARM** permission (Android 12+):
   - Settings → Apps → Special App Access → Alarms & Reminders → NightDim → Allow
2. Ensure the device is not in an ultra-low-power mode that blocks alarms
3. On Samsung/MIUI/OxygenOS, check **Battery Optimization**:
   - Settings → Battery → Battery Optimization → NightDim → Don't Optimize

### "Overlay doesn't appear"

1. Verify **SYSTEM_ALERT_WINDOW** is granted:
   - Settings → Apps → Special App Access → Display Over Other Apps → NightDim
2. Confirm Dimming toggle is ON in the app
3. Check that the current time is within the scheduled window

### "App crashes on launch"

1. Make sure you're running **API 26+** (minSdk requirement)
2. Clean & rebuild: **Build → Clean Project → Build → Rebuild Project**
3. Invalidate caches: **File → Invalidate Caches → Invalidate and Restart**

### "Gradle sync fails"

1. Check internet connectivity (Gradle needs to download dependencies on first sync)
2. Ensure JDK 17 is configured: **File → Project Structure → SDK Location → JDK**
3. Try: **File → Sync Project with Gradle Files**

### "ViewBinding error: binding class not found"

Ensure `buildFeatures { viewBinding true }` is in `app/build.gradle` and rebuild.

---

## Extending the App

### Add a Widget (Home Screen)

Create `res/xml/nightdim_widget.xml` and a `DimmingWidgetProvider : AppWidgetProvider`.
Show the current status and a toggle button on the home screen.

### Add Bedtime Wind-Down Reminder

Use `NotificationManager` to show a gentle reminder 30 minutes before the schedule starts.
Schedule it with AlarmManager using the existing `ScheduleHelper` pattern.

### Add Weekly Usage Statistics

Store daily usage minutes in DataStore using date-keyed keys:
```kotlin
val KEY_USAGE_DATE = stringPreferencesKey("usage_${today}")
```
Then show a 7-day bar chart on the home screen using `Canvas` drawing or `MPAndroidChart`.

### Add Sounds / Haptics

In `DimmingService`, when transitioning between dim stages, trigger a subtle haptic
feedback using `Vibrator.createOneShot(50, VibrationEffect.DEFAULT_AMPLITUDE)`.

### Battery Optimization Handling

Add a check in `HomeActivity.onResume()`:
```kotlin
val pm = getSystemService(PowerManager::class.java)
if (!pm.isIgnoringBatteryOptimizations(packageName)) {
    // Show a dialog guiding user to whitelist the app
}
```

---

## Technical Decisions

| Decision | Why |
|---|---|
| AlarmManager over WorkManager | Exact timing is critical; WorkManager is for deferrable work |
| DataStore over SharedPreferences | Type-safe, coroutine-friendly, no main-thread blocking |
| Overlay over brightness control | No WRITE_SETTINGS permission needed; works per-app |
| MVVM over MVC | Separation of concerns; ViewModel survives rotation |
| `setExactAndAllowWhileIdle` | Works during Doze mode; critical for night-time alarms |
| `FLAG_NOT_TOUCHABLE` | Overlay is visual-only; user can still interact with apps |

---

*NightDim — Sleep better, use less.* 🌙
