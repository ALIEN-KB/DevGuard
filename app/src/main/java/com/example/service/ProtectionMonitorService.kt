package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.DevGuardApp
import com.example.MainActivity
import com.example.R
import com.example.data.model.EnginePhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Lightweight, low-importance foreground service that runs only while
 * automatic app protection, accessibility watchdog, or manual Banking Mode is active.
 */
class ProtectionMonitorService : Service() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private var pollingJob: Job? = null
  private var stateCollectorJob: Job? = null
  private var screenReceiverRegistered = false

  private val app: DevGuardApp
    get() = application as DevGuardApp

  private val screenStateReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
      when (intent?.action) {
        Intent.ACTION_SCREEN_OFF -> {
          serviceScope.launch {
            app.automationEngine.onScreenStateChanged(isLocked = true)
          }
        }
        Intent.ACTION_SCREEN_ON -> {
          val locked = app.foregroundAppMonitor.isKeyguardLocked()
          serviceScope.launch {
            app.automationEngine.onScreenStateChanged(isLocked = locked)
          }
        }
        Intent.ACTION_USER_PRESENT -> {
          serviceScope.launch {
            app.automationEngine.onScreenStateChanged(isLocked = false)
            pollOnce()
          }
        }
      }
    }
  }

  override fun onCreate() {
    super.onCreate()
    createNotificationChannel()
    startInForeground("Monitoring active")
    registerScreenReceiver()

    serviceScope.launch {
      app.automationEngine.initialize()
      app.automationEngine.setMonitorServiceRunning(true)
      startAccessibilityObserver()
      startForegroundPolling()
      observeEngineNotification()
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      stopSelf()
      return START_NOT_STICKY
    }
    serviceScope.launch {
      app.automationEngine.initialize()
      app.automationEngine.setMonitorServiceRunning(true)
      val cfg = app.automationEngine.config.value
      val st = app.automationEngine.engineState.value
      if (!cfg.masterAutomationEnabled && !cfg.watchdogEnabled && !st.manualBankingMode) {
        stopSelf()
      }
    }
    return START_STICKY
  }

  override fun onDestroy() {
    pollingJob?.cancel()
    stateCollectorJob?.cancel()
    app.accessibilityWatchdog.stopObserving()
    unregisterScreenReceiver()
    serviceScope.launch {
      app.automationEngine.setMonitorServiceRunning(false)
    }
    serviceScope.cancel()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun startAccessibilityObserver() {
    app.accessibilityWatchdog.startObserving {
      serviceScope.launch {
        // Brief settle window so rapid multi-write system updates coalesce cleanly
        delay(250L)
        app.automationEngine.checkAccessibilityWatchdog(explicitCheck = false)
      }
    }
  }

  private fun startForegroundPolling() {
    pollingJob?.cancel()
    pollingJob = serviceScope.launch {
      while (isActive) {
        val cfg = app.automationEngine.config.value
        val st = app.automationEngine.engineState.value
        val interactive = app.foregroundAppMonitor.isScreenInteractive()
        val locked = app.foregroundAppMonitor.isKeyguardLocked()

        if (cfg.masterAutomationEnabled && interactive && !locked) {
          pollOnce()
        } else if (locked != st.isScreenLocked) {
          app.automationEngine.onScreenStateChanged(locked)
        }

        // Adaptive low-overhead polling: pause faster ticks when screen is off or idle
        val delayMs = when {
          !interactive || locked -> 5_000L
          !cfg.masterAutomationEnabled -> 4_000L
          st.phase == EnginePhase.ACTIVATION_COUNTDOWN ||
            st.phase == EnginePhase.RESTORATION_COUNTDOWN -> 900L
          st.phase == EnginePhase.PROTECTED -> 1_200L
          else -> 1_500L
        }
        delay(delayMs)
      }
    }
  }

  private suspend fun pollOnce() {
    val cfg = app.automationEngine.config.value
    if (!cfg.masterAutomationEnabled || !app.permissionManager.hasUsageAccess()) return

    val locked = app.foregroundAppMonitor.isKeyguardLocked()
    val inCall = app.foregroundAppMonitor.isCallAudioActive()
    val pkg = app.foregroundAppMonitor.queryForegroundPackage(lookbackMillis = 10_000L)
    app.automationEngine.onCallStateChanged(inCall)
    app.automationEngine.onForegroundPackageChanged(
      packageName = pkg,
      isScreenLocked = locked,
      isInCall = inCall,
    )
  }

  private fun observeEngineNotification() {
    stateCollectorJob?.cancel()
    stateCollectorJob = serviceScope.launch {
      var lastText = ""
      app.automationEngine.engineState.collect { state ->
        val text = state.statusMessage
        if (text != lastText) {
          lastText = text
          updateNotification(text)
        }
      }
    }
  }

  private fun startInForeground(contentText: String) {
    val notification = buildNotification(contentText)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      startForeground(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
  }

  private fun updateNotification(contentText: String) {
    val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    manager.notify(NOTIFICATION_ID, buildNotification(contentText))
  }

  private fun buildNotification(contentText: String): Notification {
    val openIntent = PendingIntent.getActivity(
      this,
      0,
      Intent(this, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      },
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_tile_banking_mode)
      .setContentTitle(getString(R.string.fgs_notification_title))
      .setContentText(contentText)
      .setContentIntent(openIntent)
      .setOngoing(true)
      .setSilent(true)
      .setOnlyAlertOnce(true)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
      .build()
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel = NotificationChannel(
        CHANNEL_ID,
        getString(R.string.fgs_channel_name),
        NotificationManager.IMPORTANCE_LOW,
      ).apply {
        description = getString(R.string.fgs_channel_desc)
        setShowBadge(false)
        enableVibration(false)
        setSound(null, null)
      }
      val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      manager.createNotificationChannel(channel)
    }
  }

  private fun registerScreenReceiver() {
    if (screenReceiverRegistered) return
    val filter = IntentFilter().apply {
      addAction(Intent.ACTION_SCREEN_OFF)
      addAction(Intent.ACTION_SCREEN_ON)
      addAction(Intent.ACTION_USER_PRESENT)
    }
    try {
      ContextCompat.registerReceiver(
        this,
        screenStateReceiver,
        filter,
        ContextCompat.RECEIVER_NOT_EXPORTED,
      )
      screenReceiverRegistered = true
    } catch (_: Exception) {
      screenReceiverRegistered = false
    }
  }

  private fun unregisterScreenReceiver() {
    if (!screenReceiverRegistered) return
    try {
      unregisterReceiver(screenStateReceiver)
    } catch (_: Exception) {
      // Ignore if already unregistered
    }
    screenReceiverRegistered = false
  }

  companion object {
    const val CHANNEL_ID = "devguard_monitor_channel"
    const val NOTIFICATION_ID = 4102
    const val ACTION_START = "com.example.action.START_MONITOR"
    const val ACTION_STOP = "com.example.action.STOP_MONITOR"

    fun start(context: Context) {
      val intent = Intent(context, ProtectionMonitorService::class.java).apply {
        action = ACTION_START
      }
      try {
        ContextCompat.startForegroundService(context, intent)
      } catch (_: Exception) {
        // Android 12+ background start restrictions may block starting from certain contexts
      }
    }

    fun stop(context: Context) {
      val intent = Intent(context, ProtectionMonitorService::class.java).apply {
        action = ACTION_STOP
      }
      try {
        context.stopService(intent)
      } catch (_: Exception) {
        // Ignore if not running
      }
    }
  }
}
