package com.example.core

import com.example.data.model.AppConfig
import com.example.data.model.DebuggingSetting
import com.example.data.model.EnginePhase
import com.example.data.model.EngineState
import com.example.data.model.HistoryEventType
import com.example.data.model.HistoryResult
import com.example.data.model.PersistedSession
import com.example.data.model.SafeLaunchBlocker
import com.example.data.model.SafeLaunchResult
import com.example.data.model.SettingValue
import com.example.data.repository.HistoryLogger
import com.example.data.repository.StateStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Single central state machine coordinating automatic debugging protection,
 * Safe Launch pre-verification, manual Banking Mode Quick Settings tile,
 * accessibility watchdog (with suppression + selective pause/restore during
 * protection), snapshot capture/restoration, countdown timers, recovery, and
 * activity history.
 */
class AutomationEngine(
  private val scope: CoroutineScope,
  private val stateStore: StateStore,
  private val historyLogger: HistoryLogger,
  private val permissionChecker: PermissionChecker,
  private val settingsGateway: DebuggingSettingsGateway,
  private val accessibilityGateway: AccessibilityGateway,
  private val restorationManager: RestorationManager,
  private val clockMillis: () -> Long = { System.currentTimeMillis() },
  private val isXiaomiDevice: () -> Boolean = { OemHelper.isXiaomiFamily() },
  private val onTileStateChanged: ((Boolean) -> Unit)? = null,
) {
  private val mutex = Mutex()

  private val _config = MutableStateFlow(AppConfig())
  val config: StateFlow<AppConfig> = _config.asStateFlow()

  private val _engineState = MutableStateFlow(EngineState())
  val engineState: StateFlow<EngineState> = _engineState.asStateFlow()

  private var session = PersistedSession()
  private var activationJob: Job? = null
  private var restorationJob: Job? = null
  private var initialized = false
  private var lastReportedNonProtectedPkg: String? = null

  suspend fun initialize() = mutex.withLock {
    if (initialized) return@withLock
    initialized = true

    _config.value = stateStore.getConfig()
    session = stateStore.getSession()

    refreshSystemSnapshotLocked()

    if (session.sessionActive || session.hasModifiedSettings) {
      if (session.hasAnyTrigger) {
        historyLogger.record(
          eventType = HistoryEventType.RECOVERY_ACTION,
          target = session.activeAutoPackage ?: "Banking Mode",
          action = "Recovered active protection session after process restart",
          previousState = EnginePhase.PROTECTED.name,
          newState = if (session.manualTriggerActive) "MANUAL_ACTIVE" else "AUTO_RECOVERY",
          result = HistoryResult.SUCCESS,
          details = "Modified settings: ${session.modifiedByApp.keys.joinToString { it.shortLabel }}, paused A11y: ${session.pausedAccessibilityServices.size}",
          timestampMillis = clockMillis(),
        )
        updateEngineStateLocked(
          phase = if (session.manualTriggerActive) EnginePhase.PROTECTED else EnginePhase.RECOVERY_REQUIRED,
          statusMessage = if (session.manualTriggerActive) {
            "Banking Mode recovered"
          } else {
            "Interrupted session detected — verifying"
          },
        )
      } else if (session.hasModifiedSettings) {
        val summary = restorationManager.restoreModifiedSettings(
          session = session,
          sourceLabel = "process recovery",
          nowMillis = clockMillis(),
        )
        val a11yRestored = restorePausedAccessibilityLocked("process recovery")
        session = PersistedSession()
        stateStore.clearSession()
        historyLogger.record(
          eventType = HistoryEventType.RECOVERY_ACTION,
          target = "Managed Settings",
          action = "Restored orphaned settings after process restart",
          newState = "settings=${summary.restoredCount}, a11y=$a11yRestored, failed=${summary.failedCount}",
          result = if (summary.failedCount == 0) HistoryResult.SUCCESS else HistoryResult.FAILED,
          details = summary.messages.joinToString("; "),
          timestampMillis = clockMillis(),
        )
        refreshSystemSnapshotLocked()
      }
    }

    recomputePhaseLocked()
    onTileStateChanged?.invoke(session.manualTriggerActive)
  }

  suspend fun reloadConfig() = mutex.withLock {
    _config.value = stateStore.getConfig()
    refreshSystemSnapshotLocked()
    recomputePhaseLocked()
  }

  suspend fun refreshStatus() = mutex.withLock {
    refreshSystemSnapshotLocked()
    recomputePhaseLocked()
  }

  suspend fun updateConfig(transform: (AppConfig) -> AppConfig) = mutex.withLock {
    val updated = stateStore.updateConfig(transform)
    _config.value = updated
    if (!updated.masterAutomationEnabled && activationJob != null) {
      cancelActivationLocked("Master automation disabled")
    }
    refreshSystemSnapshotLocked()
    recomputePhaseLocked()
  }

  suspend fun setMonitorServiceRunning(running: Boolean) = mutex.withLock {
    _engineState.update { it.copy(isMonitorServiceRunning = running) }
    recomputePhaseLocked()
  }

  suspend fun onScreenStateChanged(isLocked: Boolean) = mutex.withLock {
    _engineState.update { it.copy(isScreenLocked = isLocked) }
    if (isLocked) {
      if (activationJob != null) {
        cancelActivationLocked("Screen locked")
      }
      if (restorationJob != null) {
        cancelRestorationLocked("Screen locked — holding current state")
      }
      recomputePhaseLocked()
    }
  }

  suspend fun onCallStateChanged(isInCall: Boolean) = mutex.withLock {
    _engineState.update { it.copy(isInCall = isInCall) }
    if (isInCall && restorationJob != null) {
      cancelRestorationLocked("Active phone call — deferring restoration")
    }
    recomputePhaseLocked()
  }

  /**
   * Pre-launch protection (Safe Launch):
   * Disables configured debugging toggles and pauses watched Accessibility services
   * BEFORE the target banking app is launched, then strictly verifies readback.
   * Never silently claims success when a setting remains ON.
   */
  suspend fun prepareSafeLaunch(packageName: String): SafeLaunchResult = mutex.withLock {
    val cfg = _config.value
    val appCfg = cfg.protectedApps[packageName]
    val appLabel = appCfg?.appLabel ?: packageName
    val settingsToDisable = appCfg?.selectedSettings() ?: DebuggingSetting.entries.toSet()
    val shouldPauseA11y = cfg.pauseWatchedAccessibilityDuringProtection &&
      (appCfg?.pauseWatchedAccessibility ?: true)

    cancelRestorationLocked("Safe Launch for $appLabel")
    cancelActivationLocked("Safe Launch activated immediately")

    historyLogger.record(
      eventType = HistoryEventType.SAFE_LAUNCH_STARTED,
      target = appLabel,
      action = "Preparing pre-launch protection for $packageName",
      result = HistoryResult.SUCCESS,
      timestampMillis = clockMillis(),
    )

    val prevModifiedCount = session.modifiedByApp.size
    val prevPausedCount = session.pausedAccessibilityServices.size
    session = session.copy(activeAutoPackage = packageName, sessionActive = true)

    applyProtectionDisableLocked(
      targetLabel = appLabel,
      settingsToDisable = settingsToDisable,
      eventType = HistoryEventType.SETTINGS_MODIFIED,
      pauseAccessibility = shouldPauseA11y,
    )

    // Strict verification gate — check every requested debugging toggle AND watched A11y service
    val blockers = mutableListOf<SafeLaunchBlocker>()
    val hasWriteSecure = permissionChecker.hasWriteSecureSettings()

    if (!hasWriteSecure && (settingsToDisable.isNotEmpty() || (shouldPauseA11y && cfg.watchedAccessibilityServices.isNotEmpty()))) {
      val stillOnSettings = settingsToDisable.filter {
        settingsGateway.isSupported(it) && settingsGateway.readSetting(it) == SettingValue.ENABLED
      }
      val stillOnA11y = if (shouldPauseA11y) {
        cfg.watchedAccessibilityServices.filter { accessibilityGateway.isServiceEnabled(it) == true }
      } else {
        emptyList()
      }
      if (stillOnSettings.isNotEmpty() || stillOnA11y.isNotEmpty()) {
        stillOnSettings.forEach { s ->
          blockers.add(SafeLaunchBlocker(s.label, "Still ON — WRITE_SECURE_SETTINGS not granted"))
        }
        stillOnA11y.forEach { id ->
          blockers.add(
            SafeLaunchBlocker(
              id.substringAfterLast('/'),
              "Still ENABLED — WRITE_SECURE_SETTINGS not granted",
              isAccessibilityService = true,
            ),
          )
        }
      }
    } else {
      for (setting in AndroidDebuggingSettingsController.DISABLE_ORDER) {
        if (setting !in settingsToDisable) continue
        if (!settingsGateway.isSupported(setting)) continue
        val actual = settingsGateway.readSetting(setting)
        if (actual == SettingValue.ENABLED) {
          blockers.add(
            SafeLaunchBlocker(
              label = setting.label,
              detail = "Remained ON after write attempt (blocked by OS/OEM)",
            ),
          )
        }
      }
      if (shouldPauseA11y) {
        for (componentId in cfg.watchedAccessibilityServices) {
          if (accessibilityGateway.isServiceEnabled(componentId) == true) {
            blockers.add(
              SafeLaunchBlocker(
                label = componentId.substringAfterLast('/'),
                detail = "Remained ENABLED after pause attempt (blocked by OS/OEM)",
                isAccessibilityService = true,
              ),
            )
          }
        }
      }
    }

    recomputePhaseLocked()

    if (blockers.isNotEmpty()) {
      val hint = when {
        !hasWriteSecure && isXiaomiDevice() ->
          "On Xiaomi / HyperOS, turn on both USB debugging AND USB debugging (Security settings) in Developer Options, then run the ADB grant command."
        !hasWriteSecure ->
          "Grant WRITE_SECURE_SETTINGS once via ADB Setup before Safe Launch can disable these settings."
        isXiaomiDevice() ->
          "HyperOS blocked modifying one or more settings. Verify USB debugging (Security settings) is enabled and try again."
        else ->
          "Android or your device manufacturer prevented changing one or more settings."
      }
      historyLogger.record(
        eventType = HistoryEventType.SAFE_LAUNCH_BLOCKED,
        target = appLabel,
        action = "Blocked launch: ${blockers.joinToString { it.label }} still enabled",
        newState = "BLOCKED",
        result = HistoryResult.FAILED,
        details = hint,
        timestampMillis = clockMillis(),
      )
      SafeLaunchResult.Blocked(
        packageName = packageName,
        appLabel = appLabel,
        blockers = blockers,
        hint = hint,
        needsAdbPermission = !hasWriteSecure,
      )
    } else {
      val newlyDisabled = (session.modifiedByApp.size - prevModifiedCount).coerceAtLeast(0)
      val newlyPaused = (session.pausedAccessibilityServices.size - prevPausedCount).coerceAtLeast(0)
      historyLogger.record(
        eventType = HistoryEventType.SAFE_LAUNCH_SUCCEEDED,
        target = appLabel,
        action = "Verified all targets disabled; ready to launch $packageName",
        newState = "VERIFIED_SAFE",
        result = HistoryResult.SUCCESS,
        details = "Disabled $newlyDisabled setting(s), paused $newlyPaused accessibility service(s)",
        timestampMillis = clockMillis(),
      )
      SafeLaunchResult.Ready(
        packageName = packageName,
        appLabel = appLabel,
        disabledSettingsCount = newlyDisabled,
        pausedAccessibilityCount = newlyPaused,
      )
    }
  }

  /**
   * Called by ForegroundAppMonitor when the foreground package is observed.
   */
  suspend fun onForegroundPackageChanged(
    packageName: String?,
    isScreenLocked: Boolean = _engineState.value.isScreenLocked,
    isInCall: Boolean = _engineState.value.isInCall,
  ) = mutex.withLock {
    _engineState.update {
      it.copy(
        currentForegroundPackage = packageName,
        isScreenLocked = isScreenLocked,
        isInCall = isInCall,
      )
    }

    val cfg = _config.value
    if (isScreenLocked || packageName.isNullOrBlank()) {
      return@withLock
    }

    // If a Safe Launch session is active even when master automation is off, track exit to restore
    val allowExitTracking = session.activeAutoPackage != null
    if (!cfg.masterAutomationEnabled && !allowExitTracking) {
      return@withLock
    }

    val protectedConfig = cfg.protectedApps[packageName]
    if (protectedConfig != null) {
      lastReportedNonProtectedPkg = null

      if (restorationJob != null) {
        cancelRestorationLocked("Returned to ${protectedConfig.appLabel}")
        session = session.copy(activeAutoPackage = packageName, sessionActive = true)
        stateStore.saveSession(session)
        recomputePhaseLocked()
        return@withLock
      }

      if (session.activeAutoPackage != null) {
        if (session.activeAutoPackage != packageName) {
          session = session.copy(activeAutoPackage = packageName)
          stateStore.saveSession(session)
          historyLogger.record(
            eventType = HistoryEventType.APP_FOREGROUND_CONFIRMED,
            target = protectedConfig.appLabel,
            action = "Switched between protected apps; keeping protection active",
            previousState = _engineState.value.activeProtectedPackage,
            newState = packageName,
            result = HistoryResult.SUCCESS,
            timestampMillis = clockMillis(),
          )
          recomputePhaseLocked()
        }
        return@withLock
      }

      if (!cfg.masterAutomationEnabled) return@withLock

      if (session.manualTriggerActive) {
        session = session.copy(activeAutoPackage = packageName, sessionActive = true)
        stateStore.saveSession(session)
        historyLogger.record(
          eventType = HistoryEventType.PROTECTED_APP_DETECTED,
          target = protectedConfig.appLabel,
          action = "Attached automatic trigger to active Banking Mode session",
          newState = "OVERLAPPING_TRIGGERS",
          result = HistoryResult.SUCCESS,
          timestampMillis = clockMillis(),
        )
        recomputePhaseLocked()
        return@withLock
      }

      if (_engineState.value.pendingProtectedPackage == packageName && activationJob?.isActive == true) {
        return@withLock
      }

      if (activationJob != null) {
        cancelActivationLocked("Switched to ${protectedConfig.appLabel}")
      }

      historyLogger.record(
        eventType = HistoryEventType.PROTECTED_APP_DETECTED,
        target = protectedConfig.appLabel,
        action = "Detected protected app ($packageName)",
        newState = "FOREGROUND",
        result = HistoryResult.SUCCESS,
        timestampMillis = clockMillis(),
      )

      val delaySec = cfg.activationDelaySeconds.coerceAtLeast(0)
      if (delaySec == 0) {
        activateAutoProtectionLocked(packageName)
      } else {
        startActivationCountdownLocked(packageName, protectedConfig.appLabel, delaySec)
      }
      return@withLock
    }

    if (packageName != lastReportedNonProtectedPkg) {
      lastReportedNonProtectedPkg = packageName
    }

    // Do not treat DevGuard's own Safe Launch screen as exiting the bank app immediately
    if (activationJob?.isActive == true) {
      val pendingPkg = _engineState.value.pendingProtectedPackage ?: "protected app"
      val pendingLabel = cfg.protectedApps[pendingPkg]?.appLabel ?: pendingPkg
      cancelActivationLocked("Left $pendingLabel before activation completed (now in $packageName)")
      recomputePhaseLocked()
      return@withLock
    }

    if (session.activeAutoPackage != null) {
      if (isInCall || restorationJob?.isActive == true) {
        return@withLock
      }

      val exitedPkg = session.activeAutoPackage
      val exitedLabel = exitedPkg?.let { cfg.protectedApps[it]?.appLabel ?: it } ?: "protected app"
      historyLogger.record(
        eventType = HistoryEventType.APP_EXITED,
        target = exitedLabel,
        action = "Left protected app (now $packageName)",
        previousState = exitedPkg,
        newState = packageName,
        result = HistoryResult.SUCCESS,
        timestampMillis = clockMillis(),
      )

      if (session.manualTriggerActive) {
        session = session.copy(activeAutoPackage = null)
        stateStore.saveSession(session)
        historyLogger.record(
          eventType = HistoryEventType.RESTORATION_COUNTDOWN_CANCELLED,
          target = exitedLabel,
          action = "Kept settings & accessibility paused because manual Banking Mode is active",
          newState = "MANUAL_PROTECTED",
          result = HistoryResult.SKIPPED,
          timestampMillis = clockMillis(),
        )
        recomputePhaseLocked()
        return@withLock
      }

      val restoreDelaySec = cfg.restorationDelaySeconds.coerceAtLeast(0)
      if (restoreDelaySec == 0) {
        completeAutoExitAndRestoreLocked()
      } else {
        startRestorationCountdownLocked(exitedLabel, restoreDelaySec)
      }
    }
  }

  suspend fun toggleManualBankingMode(): Boolean = mutex.withLock {
    if (session.manualTriggerActive) {
      deactivateManualBankingModeLocked()
      false
    } else {
      activateManualBankingModeLocked()
      true
    }
  }

  suspend fun setManualBankingMode(enabled: Boolean) = mutex.withLock {
    if (enabled && !session.manualTriggerActive) {
      activateManualBankingModeLocked()
    } else if (!enabled && session.manualTriggerActive) {
      deactivateManualBankingModeLocked()
    }
  }

  suspend fun emergencyRestoreAll(): RestorationSummary = mutex.withLock {
    activationJob?.cancel()
    activationJob = null
    restorationJob?.cancel()
    restorationJob = null

    val summary = restorationManager.restoreModifiedSettings(
      session = session,
      sourceLabel = "emergency Restore All",
      forceOverwrite = true,
      nowMillis = clockMillis(),
    )
    val a11yRestored = restorePausedAccessibilityLocked("emergency Restore All")

    val wasManual = session.manualTriggerActive
    session = PersistedSession()
    stateStore.clearSession()

    historyLogger.record(
      eventType = HistoryEventType.RECOVERY_ACTION,
      target = "All Managed Settings",
      action = "Emergency Restore All triggered",
      newState = "restored=${summary.restoredCount}, a11y=$a11yRestored, failed=${summary.failedCount}",
      result = if (summary.failedCount == 0) HistoryResult.SUCCESS else HistoryResult.FAILED,
      details = summary.messages.joinToString("; "),
      timestampMillis = clockMillis(),
    )

    if (wasManual) {
      onTileStateChanged?.invoke(false)
    }

    refreshSystemSnapshotLocked()
    _engineState.update {
      it.copy(
        countdownRemainingSeconds = null,
        countdownTotalSeconds = null,
        pendingProtectedPackage = null,
        lastError = summary.messages.firstOrNull { msg -> msg.contains("failed", ignoreCase = true) },
      )
    }
    recomputePhaseLocked()
    summary
  }

  /**
   * Called by AccessibilityWatchdog ContentObserver or manual check.
   * Automatically suppressed while a protection session has paused Accessibility services
   * so the watchdog never fights Banking Mode or Safe Launch.
   */
  suspend fun checkAccessibilityWatchdog(explicitCheck: Boolean = false) = mutex.withLock {
    val cfg = _config.value
    if (!cfg.watchdogEnabled && !explicitCheck) return@withLock

    // Suppression gate: never re-enable services that DevGuard paused for active protection
    if (isWatchdogSuspendedLocked() && !explicitCheck) {
      _engineState.update {
        it.copy(
          lastWatchdogCheckMillis = clockMillis(),
          lastWatchdogMessage = "Paused during active protection (${session.pausedAccessibilityServices.size} paused)",
        )
      }
      return@withLock
    }

    if (cfg.watchedAccessibilityServices.isEmpty()) {
      _engineState.update {
        it.copy(
          lastWatchdogCheckMillis = clockMillis(),
          lastWatchdogMessage = "No services selected",
        )
      }
      return@withLock
    }

    val now = clockMillis()
    var restoredCount = 0
    var failedCount = 0
    var enabledCount = 0

    for (componentId in cfg.watchedAccessibilityServices) {
      val shortName = componentId.substringAfterLast('/')
      if (isWatchdogSuspendedLocked() && componentId in session.pausedAccessibilityServices) {
        continue
      }

      val enabled = accessibilityGateway.isServiceEnabled(componentId)
      if (enabled == true) {
        enabledCount++
        if (explicitCheck) {
          historyLogger.record(
            eventType = HistoryEventType.ACCESSIBILITY_STATUS_CHECKED,
            target = shortName,
            action = "Verified accessibility service is enabled",
            newState = "ENABLED",
            result = HistoryResult.SUCCESS,
            timestampMillis = now,
          )
        }
        continue
      }

      if (enabled == null) {
        failedCount++
        historyLogger.record(
          eventType = HistoryEventType.ACCESSIBILITY_STATUS_CHECKED,
          target = shortName,
          action = "Could not read accessibility service state",
          newState = "UNKNOWN",
          result = HistoryResult.UNKNOWN,
          timestampMillis = now,
        )
        continue
      }

      historyLogger.record(
        eventType = HistoryEventType.ACCESSIBILITY_SERVICE_DISABLED,
        target = shortName,
        action = "Detected monitored accessibility service disabled",
        previousState = "ENABLED",
        newState = "DISABLED",
        result = HistoryResult.SUCCESS,
        timestampMillis = now,
      )

      if (!cfg.watchdogEnabled || isWatchdogSuspendedLocked()) {
        continue
      }

      if (!permissionChecker.hasWriteSecureSettings()) {
        failedCount++
        historyLogger.record(
          eventType = HistoryEventType.PERMISSION_MISSING,
          target = shortName,
          action = "Cannot restore accessibility service without WRITE_SECURE_SETTINGS",
          result = HistoryResult.FAILED,
          timestampMillis = now,
        )
        continue
      }

      val outcome = accessibilityGateway.restoreService(componentId)
      when (outcome.result) {
        HistoryResult.SUCCESS -> {
          restoredCount++
          enabledCount++
          historyLogger.record(
            eventType = HistoryEventType.ACCESSIBILITY_SERVICE_RESTORED,
            target = shortName,
            action = "Automatically restored accessibility service",
            previousState = "DISABLED",
            newState = "ENABLED",
            result = HistoryResult.SUCCESS,
            details = outcome.detail,
            timestampMillis = now,
          )
        }
        HistoryResult.SKIPPED -> enabledCount++
        HistoryResult.FAILED, HistoryResult.UNKNOWN -> {
          failedCount++
          historyLogger.record(
            eventType = HistoryEventType.OPERATION_FAILED,
            target = shortName,
            action = "Failed to restore accessibility service",
            previousState = "DISABLED",
            newState = outcome.isNowEnabled?.let { if (it) "ENABLED" else "DISABLED" } ?: "UNKNOWN",
            result = HistoryResult.FAILED,
            details = outcome.detail,
            timestampMillis = now,
          )
        }
      }
    }

    val summaryMsg = when {
      isWatchdogSuspendedLocked() -> "Paused for protection (${session.pausedAccessibilityServices.size} paused)"
      failedCount > 0 -> "$failedCount issue(s) restoring service"
      restoredCount > 0 -> "Restored $restoredCount service(s)"
      else -> "$enabledCount/${cfg.watchedAccessibilityServices.size} enabled"
    }

    _engineState.update {
      it.copy(
        lastWatchdogCheckMillis = now,
        lastWatchdogMessage = summaryMsg,
      )
    }
  }

  private fun isWatchdogSuspendedLocked(): Boolean {
    return session.hasAnyTrigger &&
      (_config.value.pauseWatchedAccessibilityDuringProtection || session.pausedAccessibilityServices.isNotEmpty())
  }

  private suspend fun activateManualBankingModeLocked() {
    cancelRestorationLocked("Manual Banking Mode activated")
    cancelActivationLocked("Manual Banking Mode activated immediately")

    val settingsToDisable = _config.value.manualTileSettings.ifEmpty {
      DebuggingSetting.entries.toSet()
    }
    session = session.copy(manualTriggerActive = true, sessionActive = true)
    applyProtectionDisableLocked(
      targetLabel = "Banking Mode",
      settingsToDisable = settingsToDisable,
      eventType = HistoryEventType.MANUAL_MODE_ACTIVATED,
      pauseAccessibility = _config.value.pauseWatchedAccessibilityDuringProtection,
    )
    onTileStateChanged?.invoke(true)
    recomputePhaseLocked()
  }

  private suspend fun deactivateManualBankingModeLocked() {
    session = session.copy(manualTriggerActive = false)
    historyLogger.record(
      eventType = HistoryEventType.MANUAL_MODE_DEACTIVATED,
      target = "Banking Mode",
      action = "Manual Banking Mode turned off",
      previousState = "ACTIVE",
      newState = if (session.activeAutoPackage != null) "AUTO_STILL_ACTIVE" else "INACTIVE",
      result = HistoryResult.SUCCESS,
      timestampMillis = clockMillis(),
    )

    if (session.activeAutoPackage != null) {
      stateStore.saveSession(session)
      onTileStateChanged?.invoke(false)
      recomputePhaseLocked()
      return
    }

    val summary = restorationManager.restoreModifiedSettings(
      session = session,
      sourceLabel = "Banking Mode deactivated",
      nowMillis = clockMillis(),
    )
    restorePausedAccessibilityLocked("Banking Mode deactivated")

    session = PersistedSession()
    stateStore.clearSession()
    refreshSystemSnapshotLocked()
    _engineState.update {
      it.copy(
        lastError = summary.messages.firstOrNull { msg -> msg.contains("failed", ignoreCase = true) },
      )
    }
    onTileStateChanged?.invoke(false)
    recomputePhaseLocked()
  }

  private fun startActivationCountdownLocked(
    packageName: String,
    appLabel: String,
    delaySeconds: Int,
  ) {
    activationJob?.cancel()
    _engineState.update {
      it.copy(
        phase = EnginePhase.ACTIVATION_COUNTDOWN,
        pendingProtectedPackage = packageName,
        countdownRemainingSeconds = delaySeconds,
        countdownTotalSeconds = delaySeconds,
        statusMessage = "Activating for $appLabel in ${delaySeconds}s",
      )
    }

    activationJob = scope.launch {
      historyLogger.record(
        eventType = HistoryEventType.ACTIVATION_COUNTDOWN_STARTED,
        target = appLabel,
        action = "Started ${delaySeconds}s activation countdown",
        newState = "${delaySeconds}s",
        result = HistoryResult.SUCCESS,
        timestampMillis = clockMillis(),
      )
      for (remaining in delaySeconds downTo 1) {
        _engineState.update {
          it.copy(
            countdownRemainingSeconds = remaining,
            statusMessage = "Activating for $appLabel in ${remaining}s",
          )
        }
        delay(1_000L)
      }
      mutex.withLock {
        activationJob = null
        val state = _engineState.value
        val cfg = _config.value
        val stillInForeground = state.currentForegroundPackage == packageName
        if (!cfg.masterAutomationEnabled || state.isScreenLocked || !stillInForeground) {
          historyLogger.record(
            eventType = HistoryEventType.ACTIVATION_COUNTDOWN_CANCELLED,
            target = appLabel,
            action = "App no longer in foreground when countdown ended",
            result = HistoryResult.SKIPPED,
            timestampMillis = clockMillis(),
          )
          _engineState.update {
            it.copy(
              pendingProtectedPackage = null,
              countdownRemainingSeconds = null,
              countdownTotalSeconds = null,
            )
          }
          recomputePhaseLocked()
        } else {
          activateAutoProtectionLocked(packageName)
        }
      }
    }
  }

  private suspend fun activateAutoProtectionLocked(packageName: String) {
    val cfg = _config.value
    val appCfg = cfg.protectedApps[packageName] ?: return
    _engineState.update {
      it.copy(
        pendingProtectedPackage = null,
        countdownRemainingSeconds = null,
        countdownTotalSeconds = null,
      )
    }
    historyLogger.record(
      eventType = HistoryEventType.APP_FOREGROUND_CONFIRMED,
      target = appCfg.appLabel,
      action = "Confirmed foreground ($packageName)",
      newState = "PROTECTING",
      result = HistoryResult.SUCCESS,
      timestampMillis = clockMillis(),
    )
    session = session.copy(activeAutoPackage = packageName, sessionActive = true)
    applyProtectionDisableLocked(
      targetLabel = appCfg.appLabel,
      settingsToDisable = appCfg.selectedSettings(),
      eventType = HistoryEventType.SETTINGS_MODIFIED,
      pauseAccessibility = cfg.pauseWatchedAccessibilityDuringProtection && appCfg.pauseWatchedAccessibility,
    )
    recomputePhaseLocked()
  }

  private fun startRestorationCountdownLocked(
    exitedLabel: String,
    delaySeconds: Int,
  ) {
    restorationJob?.cancel()
    _engineState.update {
      it.copy(
        phase = EnginePhase.RESTORATION_COUNTDOWN,
        countdownRemainingSeconds = delaySeconds,
        countdownTotalSeconds = delaySeconds,
        statusMessage = "Restoring in ${delaySeconds}s",
      )
    }

    restorationJob = scope.launch {
      historyLogger.record(
        eventType = HistoryEventType.RESTORATION_COUNTDOWN_STARTED,
        target = exitedLabel,
        action = "Started ${delaySeconds}s restoration countdown",
        newState = "${delaySeconds}s",
        result = HistoryResult.SUCCESS,
        timestampMillis = clockMillis(),
      )
      for (remaining in delaySeconds downTo 1) {
        _engineState.update {
          it.copy(
            countdownRemainingSeconds = remaining,
            statusMessage = "Restoring in ${remaining}s",
          )
        }
        delay(1_000L)
      }
      mutex.withLock {
        restorationJob = null
        if (session.manualTriggerActive) {
          historyLogger.record(
            eventType = HistoryEventType.RESTORATION_COUNTDOWN_CANCELLED,
            target = exitedLabel,
            action = "Manual Banking Mode active at end of countdown",
            result = HistoryResult.SKIPPED,
            timestampMillis = clockMillis(),
          )
          session = session.copy(activeAutoPackage = null)
          stateStore.saveSession(session)
          recomputePhaseLocked()
          return@withLock
        }
        if (_engineState.value.isScreenLocked || _engineState.value.isInCall) {
          _engineState.update {
            it.copy(
              countdownRemainingSeconds = null,
              countdownTotalSeconds = null,
            )
          }
          recomputePhaseLocked()
          return@withLock
        }
        completeAutoExitAndRestoreLocked()
      }
    }
  }

  private suspend fun completeAutoExitAndRestoreLocked() {
    _engineState.update {
      it.copy(
        countdownRemainingSeconds = null,
        countdownTotalSeconds = null,
      )
    }
    val summary = restorationManager.restoreModifiedSettings(
      session = session,
      sourceLabel = "automatic exit",
      nowMillis = clockMillis(),
    )
    restorePausedAccessibilityLocked("automatic exit")
    session = PersistedSession()
    stateStore.clearSession()
    refreshSystemSnapshotLocked()
    _engineState.update {
      it.copy(
        lastError = summary.messages.firstOrNull { msg -> msg.contains("failed", ignoreCase = true) },
      )
    }
    recomputePhaseLocked()
  }

  private suspend fun applyProtectionDisableLocked(
    targetLabel: String,
    settingsToDisable: Set<DebuggingSetting>,
    eventType: HistoryEventType,
    pauseAccessibility: Boolean,
  ) {
    val now = clockMillis()

    val baseSnapshot = session.originalSnapshot ?: settingsGateway.readSnapshot(now).also { snap ->
      historyLogger.record(
        eventType = HistoryEventType.ORIGINAL_STATES_CAPTURED,
        target = targetLabel,
        action = "Captured original debugging states",
        newState = "Dev=${snap.developerOptions.name}, USB=${snap.usbDebugging.name}, Wi-Fi=${snap.wirelessDebugging.name}",
        result = HistoryResult.SUCCESS,
        timestampMillis = now,
      )
    }

    val updatedModified = session.modifiedByApp.toMutableMap()
    val updatedExpected = session.expectedAfterDisable.toMutableMap()
    val updatedPausedA11y = session.pausedAccessibilityServices.toMutableSet()
    var lastErr: String? = null

    if (!permissionChecker.hasWriteSecureSettings()) {
      lastErr = "WRITE_SECURE_SETTINGS not granted"
      historyLogger.record(
        eventType = HistoryEventType.PERMISSION_MISSING,
        target = targetLabel,
        action = "Cannot modify settings without ADB grant",
        result = HistoryResult.FAILED,
        details = permissionChecker.adbGrantCommand(),
        timestampMillis = now,
      )
    } else {
      // 1. Disable requested debugging settings in safe order
      for (setting in AndroidDebuggingSettingsController.DISABLE_ORDER) {
        if (setting !in settingsToDisable) continue
        if (!settingsGateway.isSupported(setting)) {
          historyLogger.record(
            eventType = HistoryEventType.UNSUPPORTED_SETTING,
            target = setting.label,
            action = "Setting not supported on this device/OS",
            result = HistoryResult.SKIPPED,
            timestampMillis = now,
          )
          continue
        }

        val currentBefore = settingsGateway.readSetting(setting)
        if (currentBefore == SettingValue.DISABLED) continue
        if (currentBefore != SettingValue.ENABLED) {
          historyLogger.record(
            eventType = HistoryEventType.OPERATION_FAILED,
            target = setting.label,
            action = "Could not determine current state before disabling",
            previousState = currentBefore.name,
            result = HistoryResult.UNKNOWN,
            timestampMillis = now,
          )
          continue
        }

        val outcome = settingsGateway.writeSetting(setting, SettingValue.DISABLED)
        when (outcome.result) {
          HistoryResult.SUCCESS -> {
            if (!updatedModified.containsKey(setting)) {
              updatedModified[setting] = baseSnapshot.valueOf(setting).takeIf { it == SettingValue.ENABLED }
                ?: outcome.previousValue
            }
            updatedExpected[setting] = outcome.actualValue
            historyLogger.record(
              eventType = eventType,
              target = setting.label,
              action = "Disabled ${setting.label} for $targetLabel",
              previousState = outcome.previousValue.name,
              newState = outcome.actualValue.name,
              result = HistoryResult.SUCCESS,
              details = outcome.detail,
              timestampMillis = now,
            )
            historyLogger.record(
              eventType = HistoryEventType.MODIFICATION_VERIFIED,
              target = setting.label,
              action = "Verified ${setting.label} readback",
              previousState = outcome.previousValue.name,
              newState = outcome.actualValue.name,
              result = HistoryResult.SUCCESS,
              timestampMillis = now,
            )
          }
          HistoryResult.FAILED, HistoryResult.UNKNOWN -> {
            lastErr = outcome.detail
            historyLogger.record(
              eventType = HistoryEventType.OPERATION_FAILED,
              target = setting.label,
              action = "Failed disabling ${setting.label} for $targetLabel",
              previousState = outcome.previousValue.name,
              newState = outcome.actualValue.name,
              result = HistoryResult.FAILED,
              details = outcome.detail,
              timestampMillis = now,
            )
          }
          HistoryResult.SKIPPED -> Unit
        }
      }

      // 2. Selectively pause enabled watched Accessibility services (preserving unrelated services)
      val watched = _config.value.watchedAccessibilityServices
      if (pauseAccessibility && watched.isNotEmpty()) {
        if (_config.value.watchdogEnabled) {
          historyLogger.record(
            eventType = HistoryEventType.ACCESSIBILITY_WATCHDOG_SUSPENDED,
            target = targetLabel,
            action = "Suspended Accessibility Watchdog while protected",
            result = HistoryResult.SUCCESS,
            timestampMillis = now,
          )
        }
        for (componentId in watched) {
          val shortName = componentId.substringAfterLast('/')
          val isEnabled = accessibilityGateway.isServiceEnabled(componentId)
          if (isEnabled != true) continue

          val outcome = accessibilityGateway.disableService(componentId)
          when (outcome.result) {
            HistoryResult.SUCCESS -> {
              updatedPausedA11y.add(componentId)
              historyLogger.record(
                eventType = HistoryEventType.ACCESSIBILITY_SERVICE_PAUSED,
                target = shortName,
                action = "Paused watched accessibility service for $targetLabel",
                previousState = "ENABLED",
                newState = "DISABLED",
                result = HistoryResult.SUCCESS,
                details = outcome.detail,
                timestampMillis = now,
              )
            }
            HistoryResult.FAILED, HistoryResult.UNKNOWN -> {
              lastErr = outcome.detail
              historyLogger.record(
                eventType = HistoryEventType.OPERATION_FAILED,
                target = shortName,
                action = "Failed pausing accessibility service for $targetLabel",
                previousState = "ENABLED",
                newState = outcome.isNowEnabled?.let { if (it) "ENABLED" else "DISABLED" } ?: "UNKNOWN",
                result = HistoryResult.FAILED,
                details = outcome.detail,
                timestampMillis = now,
              )
            }
            HistoryResult.SKIPPED -> Unit
          }
        }
      }
    }

    session = session.copy(
      sessionActive = true,
      originalSnapshot = baseSnapshot,
      modifiedByApp = updatedModified,
      expectedAfterDisable = updatedExpected,
      pausedAccessibilityServices = updatedPausedA11y,
      startedAtMillis = if (session.startedAtMillis == 0L) now else session.startedAtMillis,
      lastError = lastErr,
    )
    stateStore.saveSession(session)
    refreshSystemSnapshotLocked()
    _engineState.update { it.copy(lastError = lastErr) }
  }

  private suspend fun restorePausedAccessibilityLocked(sourceLabel: String): Int {
    val paused = session.pausedAccessibilityServices.toList()
    if (paused.isEmpty()) return 0

    var restored = 0
    val now = clockMillis()
    for (componentId in paused) {
      val shortName = componentId.substringAfterLast('/')
      val outcome = accessibilityGateway.restoreService(componentId)
      when (outcome.result) {
        HistoryResult.SUCCESS -> {
          restored++
          historyLogger.record(
            eventType = HistoryEventType.ACCESSIBILITY_SERVICE_RESTORED,
            target = shortName,
            action = "Restored paused accessibility service ($sourceLabel)",
            previousState = "DISABLED",
            newState = "ENABLED",
            result = HistoryResult.SUCCESS,
            details = outcome.detail,
            timestampMillis = now,
          )
        }
        HistoryResult.SKIPPED -> Unit
        HistoryResult.FAILED, HistoryResult.UNKNOWN -> {
          historyLogger.record(
            eventType = HistoryEventType.OPERATION_FAILED,
            target = shortName,
            action = "Failed restoring paused accessibility service ($sourceLabel)",
            previousState = "DISABLED",
            newState = outcome.isNowEnabled?.let { if (it) "ENABLED" else "DISABLED" } ?: "UNKNOWN",
            result = HistoryResult.FAILED,
            details = outcome.detail,
            timestampMillis = now,
          )
        }
      }
    }

    if (_config.value.watchdogEnabled) {
      historyLogger.record(
        eventType = HistoryEventType.ACCESSIBILITY_WATCHDOG_RESUMED,
        target = "Accessibility Watchdog",
        action = "Resumed monitoring after $sourceLabel",
        result = HistoryResult.SUCCESS,
        timestampMillis = now,
      )
    }
    return restored
  }

  private suspend fun cancelActivationLocked(reason: String) {
    val job = activationJob ?: return
    job.cancel()
    activationJob = null
    val pendingPkg = _engineState.value.pendingProtectedPackage
    val target = pendingPkg?.let { _config.value.protectedApps[it]?.appLabel ?: it } ?: "Protected App"
    historyLogger.record(
      eventType = HistoryEventType.ACTIVATION_COUNTDOWN_CANCELLED,
      target = target,
      action = reason,
      result = HistoryResult.SKIPPED,
      timestampMillis = clockMillis(),
    )
    _engineState.update {
      it.copy(
        pendingProtectedPackage = null,
        countdownRemainingSeconds = null,
        countdownTotalSeconds = null,
      )
    }
  }

  private suspend fun cancelRestorationLocked(reason: String) {
    val job = restorationJob ?: return
    job.cancel()
    restorationJob = null
    historyLogger.record(
      eventType = HistoryEventType.RESTORATION_COUNTDOWN_CANCELLED,
      target = session.activeAutoPackage ?: "Protected App",
      action = reason,
      result = HistoryResult.SKIPPED,
      timestampMillis = clockMillis(),
    )
    _engineState.update {
      it.copy(
        countdownRemainingSeconds = null,
        countdownTotalSeconds = null,
      )
    }
  }

  private fun refreshSystemSnapshotLocked() {
    val snap = settingsGateway.readSnapshot(clockMillis())
    _engineState.update {
      it.copy(
        debuggingSnapshot = snap,
        hasWriteSecureSettings = permissionChecker.hasWriteSecureSettings(),
        hasUsageAccess = permissionChecker.hasUsageAccess(),
        hasNotificationPermission = permissionChecker.hasNotificationPermission(),
        modifiedSettings = session.modifiedByApp.keys,
        pausedAccessibilityServices = session.pausedAccessibilityServices,
        isWatchdogSuspendedForProtection = isWatchdogSuspendedLocked(),
        manualBankingMode = session.manualTriggerActive,
        activeProtectedPackage = session.activeAutoPackage,
      )
    }
  }

  private fun updateEngineStateLocked(phase: EnginePhase, statusMessage: String) {
    _engineState.update {
      it.copy(
        phase = phase,
        statusMessage = statusMessage,
        manualBankingMode = session.manualTriggerActive,
        activeProtectedPackage = session.activeAutoPackage,
        modifiedSettings = session.modifiedByApp.keys,
        pausedAccessibilityServices = session.pausedAccessibilityServices,
        isWatchdogSuspendedForProtection = isWatchdogSuspendedLocked(),
      )
    }
  }

  private fun recomputePhaseLocked() {
    val current = _engineState.value
    val cfg = _config.value
    val (phase, message) = when {
      restorationJob?.isActive == true ->
        EnginePhase.RESTORATION_COUNTDOWN to "Restoring in ${current.countdownRemainingSeconds ?: 0}s"
      activationJob?.isActive == true -> {
        val label = current.pendingProtectedPackage?.let { cfg.protectedApps[it]?.appLabel ?: it } ?: "app"
        EnginePhase.ACTIVATION_COUNTDOWN to "Activating for $label in ${current.countdownRemainingSeconds ?: 0}s"
      }
      session.hasAnyTrigger -> {
        val parts = buildList {
          if (session.manualTriggerActive) add("Banking Mode")
          session.activeAutoPackage?.let { add(cfg.protectedApps[it]?.appLabel ?: it) }
        }
        val pausedInfo = if (session.pausedAccessibilityServices.isNotEmpty()) {
          " · ${session.pausedAccessibilityServices.size} A11y paused"
        } else {
          ""
        }
        EnginePhase.PROTECTED to "Protected (${parts.joinToString(" + ")})$pausedInfo"
      }
      session.hasModifiedSettings ->
        EnginePhase.RECOVERY_REQUIRED to "Recovery needed — tap Restore All"
      current.lastError != null && !current.hasWriteSecureSettings ->
        EnginePhase.ERROR to "WRITE_SECURE_SETTINGS required"
      cfg.masterAutomationEnabled || cfg.watchdogEnabled -> {
        val engines = buildList {
          if (cfg.masterAutomationEnabled) add("Apps")
          if (cfg.watchdogEnabled) add("Watchdog")
        }
        EnginePhase.MONITORING to "Monitoring (${engines.joinToString(" + ")})"
      }
      else -> EnginePhase.INACTIVE to "Inactive"
    }

    _engineState.update {
      it.copy(
        phase = phase,
        statusMessage = message,
        manualBankingMode = session.manualTriggerActive,
        activeProtectedPackage = session.activeAutoPackage,
        modifiedSettings = session.modifiedByApp.keys,
        pausedAccessibilityServices = session.pausedAccessibilityServices,
        isWatchdogSuspendedForProtection = isWatchdogSuspendedLocked(),
      )
    }
  }
}
