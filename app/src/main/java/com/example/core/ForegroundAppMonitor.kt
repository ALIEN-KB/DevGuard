package com.example.core

import android.app.KeyguardManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager

interface ForegroundAppProvider {
  fun queryForegroundPackage(lookbackMillis: Long = 10_000L): String?
  fun isScreenInteractive(): Boolean
  fun isKeyguardLocked(): Boolean
  fun isCallAudioActive(): Boolean
}

class ForegroundAppMonitor(
  private val context: Context,
  private val permissionChecker: PermissionChecker,
) : ForegroundAppProvider {

  @Volatile
  private var lastKnownPackage: String? = null

  private val usageStatsManager: UsageStatsManager?
    get() = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager

  private val powerManager: PowerManager?
    get() = context.getSystemService(Context.POWER_SERVICE) as? PowerManager

  private val keyguardManager: KeyguardManager?
    get() = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager

  private val audioManager: AudioManager?
    get() = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

  @Suppress("DEPRECATION")
  override fun queryForegroundPackage(lookbackMillis: Long): String? {
    if (!permissionChecker.hasUsageAccess()) return null
    val usm = usageStatsManager ?: return null
    val endTime = System.currentTimeMillis()
    val startTime = endTime - lookbackMillis.coerceAtLeast(2_000L)

    return try {
      val events = usm.queryEvents(startTime, endTime)
      val event = UsageEvents.Event()
      var latestResumedPackage: String? = null
      var latestTimestamp = -1L

      val resumedType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        UsageEvents.Event.ACTIVITY_RESUMED
      } else {
        UsageEvents.Event.MOVE_TO_FOREGROUND
      }

      while (events.hasNextEvent()) {
        events.getNextEvent(event)
        val pkg = event.packageName
        if (event.eventType == resumedType && !pkg.isNullOrBlank() && event.timeStamp >= latestTimestamp) {
          latestTimestamp = event.timeStamp
          latestResumedPackage = pkg
        }
      }

      if (latestResumedPackage != null) {
        lastKnownPackage = latestResumedPackage
        return latestResumedPackage
      }

      // If no recent event happened inside the short window, return cached foreground app
      // rather than falsely treating stillness inside an app as exiting the app.
      if (lastKnownPackage != null) {
        return lastKnownPackage
      }

      // Cold-start fallback with slightly broader window
      val widerEvents = usm.queryEvents(endTime - 120_000L, endTime)
      while (widerEvents.hasNextEvent()) {
        widerEvents.getNextEvent(event)
        val pkg = event.packageName
        if (event.eventType == resumedType && !pkg.isNullOrBlank() && event.timeStamp >= latestTimestamp) {
          latestTimestamp = event.timeStamp
          latestResumedPackage = pkg
        }
      }
      if (latestResumedPackage != null) {
        lastKnownPackage = latestResumedPackage
      }
      latestResumedPackage
    } catch (_: Exception) {
      lastKnownPackage
    }
  }

  override fun isScreenInteractive(): Boolean {
    return try {
      powerManager?.isInteractive ?: true
    } catch (_: Exception) {
      true
    }
  }

  override fun isKeyguardLocked(): Boolean {
    return try {
      keyguardManager?.isKeyguardLocked ?: false
    } catch (_: Exception) {
      false
    }
  }

  override fun isCallAudioActive(): Boolean {
    return try {
      val mode = audioManager?.mode ?: AudioManager.MODE_NORMAL
      mode == AudioManager.MODE_RINGTONE ||
        mode == AudioManager.MODE_IN_CALL ||
        mode == AudioManager.MODE_IN_COMMUNICATION
    } catch (_: Exception) {
      false
    }
  }

  fun resetCache() {
    lastKnownPackage = null
  }
}
