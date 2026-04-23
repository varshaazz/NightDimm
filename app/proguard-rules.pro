# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.

# Keep DataStore / Preferences classes
-keepclassmembers class * extends androidx.datastore.preferences.core.Preferences$Key { *; }

# Keep WorkManager workers (if used)
-keep class * extends androidx.work.Worker { *; }
-keep class * extends androidx.work.ListenableWorker { *; }

# Keep BroadcastReceivers
-keep class com.nightdim.app.receiver.** { *; }

# Keep Service classes
-keep class com.nightdim.app.service.** { *; }

# Keep ViewModel classes
-keep class com.nightdim.app.viewmodel.** { *; }

# Kotlin coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
