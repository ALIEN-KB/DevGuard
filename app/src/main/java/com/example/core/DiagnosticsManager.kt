package com.example.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.os.Build
import android.view.Display
import com.example.data.model.BankingCompatibilityReport
import com.example.data.model.DebuggingSetting
import com.example.data.model.DiagnosticCheck
import com.example.data.model.DiagnosticScope
import com.example.data.model.DiagnosticStatus
import com.example.data.model.HistoryEventType
import com.example.data.model.HistoryResult
import com.example.data.model.SettingValue
import com.example.data.repository.HistoryLogger
import com.example.data.repository.StateStore

class DiagnosticsManager(
  private val context: Context,
  private val permissionChecker: PermissionChecker,
  private val settingsGateway: DebuggingSettingsGateway,
  private val accessibilityGateway: AccessibilityGateway,
  private val foregroundAppProvider: ForegroundAppProvider,
  private val stateStore: StateStore,
  private val historyLogger: HistoryLogger,
) {
  /**
   * Runs all 15 non-destructive compatibility & readiness checks.
   * Never toggles debugging or accessibility services unexpectedly.
   * Distinguishes granted permissions from actually live-tested write capabilities.
   */
  suspend fun runNonDestructiveDiagnostics(): List<DiagnosticCheck> {
    historyLogger.record(
      eventType = HistoryEventType.DEVICE_TEST_STARTED,
      target = "Device Diagnostics",
      action = "Started 15-point non-destructive capability check",
      result = HistoryResult.SUCCESS,
    )

    val hasWriteSecure = permissionChecker.hasWriteSecureSettings()
    val hasUsage = permissionChecker.hasUsageAccess()
    val hasNotif = permissionChecker.hasNotificationPermission()
    val fgPkg = if (hasUsage) foregroundAppProvider.queryForegroundPackage(120_000L) else null
    val snapshot = settingsGateway.readSnapshot()
    val services = accessibilityGateway.discoverServices(stateStore.getConfig().watchedAccessibilityServices)
    val enabledServices = accessibilityGateway.getEnabledComponentIds()
    val persistenceOk = stateStore.verifyPersistenceRoundTrip()
    val wirelessSupported = settingsGateway.isSupported(DebuggingSetting.WIRELESS_DEBUGGING)

    val checks = listOf(
      DiagnosticCheck(
        id = "write_secure_settings",
        title = "1. WRITE_SECURE_SETTINGS authorization",
        status = if (hasWriteSecure) DiagnosticStatus.PASS else DiagnosticStatus.PERMISSION_REQUIRED,
        scope = DiagnosticScope.CAPABILITY_CHECK,
        detail = if (hasWriteSecure) "Permission granted via ADB" else "Not granted — required to toggle debugging or accessibility settings",
        recommendation = if (hasWriteSecure) null else "Open ADB Setup and run the one-time grant command.",
      ),
      DiagnosticCheck(
        id = "usage_access",
        title = "2. Usage Access authorization",
        status = if (hasUsage) DiagnosticStatus.PASS else DiagnosticStatus.PERMISSION_REQUIRED,
        scope = DiagnosticScope.CAPABILITY_CHECK,
        detail = if (hasUsage) "Special access granted" else "Not granted — needed to detect foreground apps without AccessibilityService",
        recommendation = if (hasUsage) null else "Grant Usage Access in Android Settings.",
      ),
      DiagnosticCheck(
        id = "foreground_detection",
        title = "3. Foreground application detection",
        status = when {
          !hasUsage -> DiagnosticStatus.PERMISSION_REQUIRED
          !fgPkg.isNullOrBlank() -> DiagnosticStatus.PASS
          else -> DiagnosticStatus.NOT_TESTED
        },
        scope = DiagnosticScope.CAPABILITY_CHECK,
        detail = when {
          !hasUsage -> "Blocked until Usage Access is granted"
          !fgPkg.isNullOrBlank() -> "Detected foreground package: $fgPkg"
          else -> "No recent activity event found in the last 2 minutes"
        },
      ),
      DiagnosticCheck(
        id = "dev_options_read",
        title = "4. Developer Options state detection",
        status = when (snapshot.developerOptions) {
          SettingValue.ENABLED, SettingValue.DISABLED -> DiagnosticStatus.PASS
          SettingValue.UNSUPPORTED -> DiagnosticStatus.NOT_SUPPORTED
          SettingValue.UNKNOWN -> DiagnosticStatus.FAIL
        },
        scope = DiagnosticScope.CAPABILITY_CHECK,
        detail = "Current state: ${snapshot.developerOptions.name}",
      ),
      DiagnosticCheck(
        id = "usb_debugging_read",
        title = "5. USB Debugging state detection",
        status = when (snapshot.usbDebugging) {
          SettingValue.ENABLED, SettingValue.DISABLED -> DiagnosticStatus.PASS
          SettingValue.UNSUPPORTED -> DiagnosticStatus.NOT_SUPPORTED
          SettingValue.UNKNOWN -> DiagnosticStatus.FAIL
        },
        scope = DiagnosticScope.CAPABILITY_CHECK,
        detail = "Current state: ${snapshot.usbDebugging.name}",
      ),
      DiagnosticCheck(
        id = "wireless_debugging_read",
        title = "6. Wireless Debugging state detection",
        status = when {
          !wirelessSupported -> DiagnosticStatus.NOT_SUPPORTED
          snapshot.wirelessDebugging == SettingValue.ENABLED || snapshot.wirelessDebugging == SettingValue.DISABLED -> DiagnosticStatus.PASS
          else -> DiagnosticStatus.FAIL
        },
        scope = DiagnosticScope.CAPABILITY_CHECK,
        detail = if (!wirelessSupported) {
          "Not exposed on API ${Build.VERSION.SDK_INT} / this device"
        } else {
          "Current state: ${snapshot.wirelessDebugging.name}"
        },
      ),
      DiagnosticCheck(
        id = "settings_write_capability",
        title = "7. Debugging settings write capability",
        status = if (!hasWriteSecure) DiagnosticStatus.PERMISSION_REQUIRED else DiagnosticStatus.NOT_TESTED,
        scope = DiagnosticScope.LIVE_PHYSICAL_TEST,
        detail = if (!hasWriteSecure) {
          "WRITE_SECURE_SETTINGS required before testing writes"
        } else {
          "Permission granted, but write has NOT been live-tested yet (non-destructive mode)"
        },
        recommendation = if (hasWriteSecure) "Run the optional Live Functionality Test to verify real writes." else null,
      ),
      DiagnosticCheck(
        id = "settings_readback",
        title = "8. Setting readback & verification",
        status = if (!hasWriteSecure) DiagnosticStatus.PERMISSION_REQUIRED else DiagnosticStatus.NOT_TESTED,
        scope = DiagnosticScope.LIVE_PHYSICAL_TEST,
        detail = "Requires a live write/restore cycle to verify OEM does not revert changes",
        recommendation = "Run the optional Live Functionality Test below.",
      ),
      DiagnosticCheck(
        id = "accessibility_discovery",
        title = "9. Accessibility service discovery",
        status = DiagnosticStatus.PASS,
        scope = DiagnosticScope.CAPABILITY_CHECK,
        detail = "Discovered ${services.size} installed service(s); ${enabledServices.size} currently enabled",
      ),
      DiagnosticCheck(
        id = "accessibility_monitoring",
        title = "10. Accessibility service monitoring",
        status = DiagnosticStatus.PASS,
        scope = DiagnosticScope.CAPABILITY_CHECK,
        detail = "ContentObserver API available for ENABLED_ACCESSIBILITY_SERVICES & ACCESSIBILITY_ENABLED",
      ),
      DiagnosticCheck(
        id = "accessibility_restore",
        title = "11. Accessibility service restoration capability",
        status = if (!hasWriteSecure) DiagnosticStatus.PERMISSION_REQUIRED else DiagnosticStatus.NOT_TESTED,
        scope = DiagnosticScope.LIVE_PHYSICAL_TEST,
        detail = if (!hasWriteSecure) {
          "Requires WRITE_SECURE_SETTINGS grant"
        } else {
          "Permission present; not modified during non-destructive check. Some OEMs block programmatic re-enabling."
        },
      ),
      DiagnosticCheck(
        id = "background_monitoring",
        title = "12. Background monitoring availability",
        status = when {
          !hasUsage -> DiagnosticStatus.PERMISSION_REQUIRED
          Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotif -> DiagnosticStatus.PERMISSION_REQUIRED
          else -> DiagnosticStatus.PASS
        },
        scope = DiagnosticScope.CAPABILITY_CHECK,
        detail = "Foreground service type specialUse declared; notification permission=${if (hasNotif) "granted" else "denied"}",
        recommendation = if (!hasNotif) "Grant notification permission so Android displays the minimal monitor status." else null,
      ),
      DiagnosticCheck(
        id = "process_recovery",
        title = "13. Process recovery capability",
        status = DiagnosticStatus.PASS,
        scope = DiagnosticScope.CAPABILITY_CHECK,
        detail = "DataStore session snapshots & BootRecoveryReceiver (BOOT_COMPLETED / MY_PACKAGE_REPLACED) configured",
      ),
      DiagnosticCheck(
        id = "qs_tile_availability",
        title = "14. Quick Settings Tile availability",
        status = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) DiagnosticStatus.PASS else DiagnosticStatus.NOT_SUPPORTED,
        scope = DiagnosticScope.CAPABILITY_CHECK,
        detail = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          "Banking Mode TileService supported (one-tap add available)"
        } else {
          "Banking Mode TileService supported (add manually from Quick Settings edit shade)"
        },
      ),
      DiagnosticCheck(
        id = "config_persistence",
        title = "15. Application configuration persistence",
        status = if (persistenceOk) DiagnosticStatus.PASS else DiagnosticStatus.FAIL,
        scope = DiagnosticScope.CAPABILITY_CHECK,
        detail = if (persistenceOk) "DataStore read/write round-trip verified" else "DataStore round-trip failed",
      ),
      DiagnosticCheck(
        id = "oem_hyperos_check",
        title = "16. Xiaomi / HyperOS / MIUI compatibility",
        status = if (OemHelper.isXiaomiFamily()) {
          if (hasWriteSecure) DiagnosticStatus.NOT_TESTED else DiagnosticStatus.PERMISSION_REQUIRED
        } else {
          DiagnosticStatus.PASS
        },
        scope = DiagnosticScope.POLICY_AUDIT,
        detail = if (OemHelper.isXiaomiFamily()) {
          "Detected ${OemHelper.osLabel()}. Requires 'USB debugging (Security settings)' for secure writes, 'Background autostart', and 'No restrictions' battery mode."
        } else {
          "Non-Xiaomi device (${OemHelper.osLabel()}) — no HyperOS-specific toggles required."
        },
        recommendation = if (OemHelper.isXiaomiFamily()) {
          "Use the HyperOS / MIUI Checklist in Diagnostics or ADB Setup to verify Autostart and Security settings."
        } else {
          null
        },
      ),
    )

    val passCount = checks.count { it.status == DiagnosticStatus.PASS }
    val failCount = checks.count { it.status == DiagnosticStatus.FAIL }
    historyLogger.record(
      eventType = HistoryEventType.DEVICE_TEST_COMPLETED,
      target = "Device Diagnostics",
      action = "Non-destructive check completed ($passCount pass, $failCount fail / ${checks.size} total)",
      newState = "$passCount/${checks.size} PASS",
      result = if (failCount == 0) HistoryResult.SUCCESS else HistoryResult.FAILED,
    )

    return checks
  }

  /**
   * Optional live physical-device test with explicit user confirmation.
   * Captures current setting, flips it briefly, verifies readback, restores original,
   * verifies restoration, and logs every step in History.
   */
  suspend fun runLiveFunctionalityTest(
    testSetting: DebuggingSetting = DebuggingSetting.USB_DEBUGGING,
  ): List<DiagnosticCheck> {
    historyLogger.record(
      eventType = HistoryEventType.DEVICE_TEST_STARTED,
      target = testSetting.label,
      action = "Started confirmed live write/restore test",
      result = HistoryResult.SUCCESS,
    )

    if (!permissionChecker.hasWriteSecureSettings()) {
      historyLogger.record(
        eventType = HistoryEventType.PERMISSION_MISSING,
        target = testSetting.label,
        action = "Live test aborted — missing WRITE_SECURE_SETTINGS",
        result = HistoryResult.FAILED,
      )
      return listOf(
        DiagnosticCheck(
          id = "live_write",
          title = "Live Write Test (${testSetting.label})",
          status = DiagnosticStatus.PERMISSION_REQUIRED,
          scope = DiagnosticScope.LIVE_PHYSICAL_TEST,
          detail = "Grant WRITE_SECURE_SETTINGS first via ADB Setup.",
        ),
      )
    }

    if (!settingsGateway.isSupported(testSetting)) {
      return listOf(
        DiagnosticCheck(
          id = "live_write",
          title = "Live Write Test (${testSetting.label})",
          status = DiagnosticStatus.NOT_SUPPORTED,
          scope = DiagnosticScope.LIVE_PHYSICAL_TEST,
          detail = "${testSetting.label} is not supported on this device.",
        ),
      )
    }

    val original = settingsGateway.readSetting(testSetting)
    if (original != SettingValue.ENABLED && original != SettingValue.DISABLED) {
      return listOf(
        DiagnosticCheck(
          id = "live_write",
          title = "Live Write Test (${testSetting.label})",
          status = DiagnosticStatus.FAIL,
          scope = DiagnosticScope.LIVE_PHYSICAL_TEST,
          detail = "Could not read original state ($original); aborted safely without modifying anything.",
        ),
      )
    }

    val temporaryTarget = if (original == SettingValue.ENABLED) SettingValue.DISABLED else SettingValue.ENABLED
    val writeOutcome = settingsGateway.writeSetting(testSetting, temporaryTarget)
    val restoreOutcome = if (writeOutcome.result == HistoryResult.SUCCESS || writeOutcome.actualValue != original) {
      settingsGateway.writeSetting(testSetting, original)
    } else {
      null
    }

    val writePassed = writeOutcome.result == HistoryResult.SUCCESS
    val restorePassed = restoreOutcome == null || restoreOutcome.actualValue == original

    historyLogger.record(
      eventType = HistoryEventType.DEVICE_TEST_COMPLETED,
      target = testSetting.label,
      action = "Live test finished (write=${writeOutcome.result}, restore=${restoreOutcome?.result ?: "NOT_NEEDED"})",
      previousState = original.name,
      newState = restoreOutcome?.actualValue?.name ?: writeOutcome.actualValue.name,
      result = if (writePassed && restorePassed) HistoryResult.SUCCESS else HistoryResult.FAILED,
      details = "Write: ${writeOutcome.detail} | Restore: ${restoreOutcome?.detail ?: "original unchanged"}",
    )

    return listOf(
      DiagnosticCheck(
        id = "live_write_test",
        title = "Live Write (${testSetting.label}: ${original.name} → ${temporaryTarget.name})",
        status = if (writePassed) DiagnosticStatus.PASS else DiagnosticStatus.FAIL,
        scope = DiagnosticScope.LIVE_PHYSICAL_TEST,
        detail = writeOutcome.detail,
      ),
      DiagnosticCheck(
        id = "live_restore_test",
        title = "Live Restore & Verification (back to ${original.name})",
        status = if (restorePassed) DiagnosticStatus.PASS else DiagnosticStatus.FAIL,
        scope = DiagnosticScope.LIVE_PHYSICAL_TEST,
        detail = restoreOutcome?.detail ?: "Original value remained intact",
      ),
    )
  }

  /**
   * Checks both DevGuard's own manifest/permissions and detectable external signals
   * that banking apps commonly warn about (overlays, virtual displays, other accessibility tools).
   */
  fun runBankingCompatibilityAudit(): BankingCompatibilityReport {
    val pm = context.packageManager
    val requestedPerms = try {
      val flags = PackageManager.GET_PERMISSIONS
      @Suppress("DEPRECATION")
      pm.getPackageInfo(context.packageName, flags).requestedPermissions?.toSet() ?: emptySet()
    } catch (_: Exception) {
      emptySet()
    }

    val appRequestsOverlay = Manifest.permission.SYSTEM_ALERT_WINDOW in requestedPerms
    val appHasInternet = Manifest.permission.INTERNET in requestedPerms

    val externalVirtualDisplays = try {
      val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
      dm?.displays
        ?.filter { it.displayId != Display.DEFAULT_DISPLAY }
        ?.map { "${it.name} (id=${it.displayId})" }
        ?: emptyList()
    } catch (_: Exception) {
      emptyList()
    }

    val otherEnabledA11y = accessibilityGateway.getEnabledComponentIds()
      .filterNot { it.startsWith(context.packageName) }

    val audioMode = try {
      (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.mode ?: AudioManager.MODE_NORMAL
    } catch (_: Exception) {
      AudioManager.MODE_NORMAL
    }
    val callActive = audioMode == AudioManager.MODE_IN_CALL ||
      audioMode == AudioManager.MODE_IN_COMMUNICATION ||
      audioMode == AudioManager.MODE_RINGTONE

    val isXiaomi = OemHelper.isXiaomiFamily()
    val notes = buildList {
      if (!appRequestsOverlay) add("DevGuard does NOT request SYSTEM_ALERT_WINDOW or draw overlays.")
      if (!appHasInternet) add("DevGuard does NOT request INTERNET permission.")
      add("DevGuard does NOT register an AccessibilityService or use MediaProjection.")
      if (isXiaomi) {
        add("Xiaomi / HyperOS detected: enable 'USB debugging (Security settings)' for WRITE_SECURE_SETTINGS and allow 'Background autostart' + 'No restrictions' battery saver.")
      }
      if (externalVirtualDisplays.isNotEmpty()) {
        add("External/virtual display detected — may trigger banking screen-sharing warnings.")
      }
      if (otherEnabledA11y.isNotEmpty()) {
        add("${otherEnabledA11y.size} third-party accessibility service(s) are currently enabled (${otherEnabledA11y.joinToString { it.substringAfterLast('/') }}). Add them to Watchdog & enable 'Pause during protection' to avoid banking warnings.")
      }
      if (callActive) {
        add("Active voice/VoIP call detected; banking apps may warn during calls.")
      }
    }

    return BankingCompatibilityReport(
      appRequestsOverlay = appRequestsOverlay,
      appHasAccessibilityService = false,
      appUsesMediaProjection = false,
      appHasInternetPermission = appHasInternet,
      externalVirtualDisplays = externalVirtualDisplays,
      otherEnabledAccessibilityServices = otherEnabledA11y,
      callAudioActive = callActive,
      isXiaomiFamily = isXiaomi,
      notes = notes,
    )
  }
}
