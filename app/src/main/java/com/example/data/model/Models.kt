package com.example.data.model

enum class DebuggingSetting(val key: String, val label: String, val shortLabel: String) {
  DEVELOPER_OPTIONS(
    key = "development_settings_enabled",
    label = "Developer Options",
    shortLabel = "Dev",
  ),
  USB_DEBUGGING(
    key = "adb_enabled",
    label = "USB Debugging",
    shortLabel = "USB",
  ),
  WIRELESS_DEBUGGING(
    key = "adb_wifi_enabled",
    label = "Wireless Debugging",
    shortLabel = "Wi-Fi",
  ),
}

enum class SettingValue {
  ENABLED,
  DISABLED,
  UNSUPPORTED,
  UNKNOWN,
}

enum class EnginePhase {
  INACTIVE,
  MONITORING,
  ACTIVATION_COUNTDOWN,
  PROTECTED,
  RESTORATION_COUNTDOWN,
  RECOVERY_REQUIRED,
  ERROR,
}

enum class HistoryEventType(val displayName: String) {
  PROTECTED_APP_DETECTED("Protected app detected"),
  APP_FOREGROUND_CONFIRMED("App foreground confirmed"),
  ACTIVATION_COUNTDOWN_STARTED("Activation countdown started"),
  ACTIVATION_COUNTDOWN_CANCELLED("Activation countdown cancelled"),
  SETTINGS_MODIFIED("Debugging settings modified"),
  ORIGINAL_STATES_CAPTURED("Original states captured"),
  MODIFICATION_VERIFIED("Setting modification verified"),
  APP_EXITED("Protected app exited"),
  RESTORATION_COUNTDOWN_STARTED("Restoration countdown started"),
  RESTORATION_COUNTDOWN_CANCELLED("Restoration countdown cancelled"),
  ORIGINAL_STATES_RESTORED("Original states restored"),
  ACCESSIBILITY_STATUS_CHECKED("Accessibility status checked"),
  ACCESSIBILITY_SERVICE_DISABLED("Accessibility service disabled"),
  ACCESSIBILITY_SERVICE_RESTORED("Accessibility service restored"),
  ACCESSIBILITY_SERVICE_PAUSED("Accessibility service paused for protection"),
  ACCESSIBILITY_WATCHDOG_SUSPENDED("Watchdog suspended during protection"),
  ACCESSIBILITY_WATCHDOG_RESUMED("Watchdog resumed"),
  SAFE_LAUNCH_STARTED("Safe Launch started"),
  SAFE_LAUNCH_SUCCEEDED("Safe Launch verified & launched"),
  SAFE_LAUNCH_BLOCKED("Safe Launch blocked — setting still active"),
  MANUAL_MODE_ACTIVATED("Banking Mode activated"),
  MANUAL_MODE_DEACTIVATED("Banking Mode deactivated"),
  DEVICE_TEST_STARTED("Device test started"),
  DEVICE_TEST_COMPLETED("Device test completed"),
  PERMISSION_MISSING("Permission missing"),
  OPERATION_FAILED("Operation failed"),
  UNSUPPORTED_SETTING("Unsupported setting detected"),
  RECOVERY_ACTION("Recovery action performed"),
}

enum class HistoryResult {
  SUCCESS,
  FAILED,
  SKIPPED,
  UNKNOWN,
}

enum class DiagnosticStatus {
  PASS,
  FAIL,
  NOT_SUPPORTED,
  PERMISSION_REQUIRED,
  NOT_TESTED,
}

enum class DiagnosticScope(val label: String) {
  CAPABILITY_CHECK("Capability Check"),
  LIVE_PHYSICAL_TEST("Live Test"),
  POLICY_AUDIT("Compatibility Audit"),
}

data class ProtectedAppConfig(
  val packageName: String,
  val appLabel: String,
  val disableDeveloperOptions: Boolean = true,
  val disableUsbDebugging: Boolean = true,
  val disableWirelessDebugging: Boolean = true,
  val pauseWatchedAccessibility: Boolean = true,
) {
  fun selectedSettings(): Set<DebuggingSetting> = buildSet {
    if (disableDeveloperOptions) add(DebuggingSetting.DEVELOPER_OPTIONS)
    if (disableUsbDebugging) add(DebuggingSetting.USB_DEBUGGING)
    if (disableWirelessDebugging) add(DebuggingSetting.WIRELESS_DEBUGGING)
  }
}

data class AppConfig(
  val masterAutomationEnabled: Boolean = false,
  val protectedApps: Map<String, ProtectedAppConfig> = emptyMap(),
  val activationDelaySeconds: Int = 5,
  val restorationDelaySeconds: Int = 10,
  val watchdogEnabled: Boolean = false,
  val pauseWatchedAccessibilityDuringProtection: Boolean = true,
  val watchedAccessibilityServices: Set<String> = emptySet(),
  val adbSetupSeen: Boolean = false,
  val manualTileSettings: Set<DebuggingSetting> = setOf(
    DebuggingSetting.DEVELOPER_OPTIONS,
    DebuggingSetting.USB_DEBUGGING,
    DebuggingSetting.WIRELESS_DEBUGGING,
  ),
  val darkThemeOverride: Boolean? = null,
) {
  companion object {
    val ACTIVATION_DELAY_OPTIONS = listOf(0, 2, 5, 10)
    val RESTORATION_DELAY_OPTIONS = listOf(0, 5, 10, 15, 30)
  }
}

data class DebuggingSnapshot(
  val developerOptions: SettingValue = SettingValue.UNKNOWN,
  val usbDebugging: SettingValue = SettingValue.UNKNOWN,
  val wirelessDebugging: SettingValue = SettingValue.UNKNOWN,
  val capturedAtMillis: Long = 0L,
) {
  fun valueOf(setting: DebuggingSetting): SettingValue = when (setting) {
    DebuggingSetting.DEVELOPER_OPTIONS -> developerOptions
    DebuggingSetting.USB_DEBUGGING -> usbDebugging
    DebuggingSetting.WIRELESS_DEBUGGING -> wirelessDebugging
  }

  fun withValue(setting: DebuggingSetting, value: SettingValue): DebuggingSnapshot =
    when (setting) {
      DebuggingSetting.DEVELOPER_OPTIONS -> copy(developerOptions = value)
      DebuggingSetting.USB_DEBUGGING -> copy(usbDebugging = value)
      DebuggingSetting.WIRELESS_DEBUGGING -> copy(wirelessDebugging = value)
    }
}

data class SettingWriteOutcome(
  val setting: DebuggingSetting,
  val previousValue: SettingValue,
  val requestedValue: SettingValue,
  val actualValue: SettingValue,
  val result: HistoryResult,
  val detail: String,
)

data class PersistedSession(
  val sessionActive: Boolean = false,
  val manualTriggerActive: Boolean = false,
  val activeAutoPackage: String? = null,
  val originalSnapshot: DebuggingSnapshot? = null,
  val modifiedByApp: Map<DebuggingSetting, SettingValue> = emptyMap(),
  val expectedAfterDisable: Map<DebuggingSetting, SettingValue> = emptyMap(),
  val pausedAccessibilityServices: Set<String> = emptySet(),
  val startedAtMillis: Long = 0L,
  val lastError: String? = null,
) {
  val hasAnyTrigger: Boolean
    get() = manualTriggerActive || activeAutoPackage != null

  val hasModifiedSettings: Boolean
    get() = modifiedByApp.isNotEmpty() || pausedAccessibilityServices.isNotEmpty()
}

data class SafeLaunchBlocker(
  val label: String,
  val detail: String,
  val isAccessibilityService: Boolean = false,
)

sealed interface SafeLaunchResult {
  data class Ready(
    val packageName: String,
    val appLabel: String,
    val disabledSettingsCount: Int,
    val pausedAccessibilityCount: Int,
  ) : SafeLaunchResult

  data class Blocked(
    val packageName: String,
    val appLabel: String,
    val blockers: List<SafeLaunchBlocker>,
    val hint: String,
    val needsAdbPermission: Boolean,
  ) : SafeLaunchResult
}

data class InstalledAppInfo(
  val packageName: String,
  val label: String,
  val isSystemApp: Boolean,
)

data class AccessibilityServiceItem(
  val componentId: String,
  val appLabel: String,
  val serviceLabel: String,
  val packageName: String,
  val serviceClassName: String,
  val isEnabled: Boolean?,
  val isMonitored: Boolean,
)

data class DiagnosticCheck(
  val id: String,
  val title: String,
  val status: DiagnosticStatus,
  val scope: DiagnosticScope,
  val detail: String,
  val recommendation: String? = null,
)

data class EngineState(
  val phase: EnginePhase = EnginePhase.INACTIVE,
  val manualBankingMode: Boolean = false,
  val activeProtectedPackage: String? = null,
  val pendingProtectedPackage: String? = null,
  val currentForegroundPackage: String? = null,
  val countdownRemainingSeconds: Int? = null,
  val countdownTotalSeconds: Int? = null,
  val isScreenLocked: Boolean = false,
  val isInCall: Boolean = false,
  val debuggingSnapshot: DebuggingSnapshot = DebuggingSnapshot(),
  val modifiedSettings: Set<DebuggingSetting> = emptySet(),
  val pausedAccessibilityServices: Set<String> = emptySet(),
  val isWatchdogSuspendedForProtection: Boolean = false,
  val hasWriteSecureSettings: Boolean = false,
  val hasUsageAccess: Boolean = false,
  val hasNotificationPermission: Boolean = true,
  val isMonitorServiceRunning: Boolean = false,
  val lastWatchdogCheckMillis: Long? = null,
  val lastWatchdogMessage: String? = null,
  val lastError: String? = null,
  val statusMessage: String = "Idle",
) {
  val activeTriggerCount: Int
    get() = (if (manualBankingMode) 1 else 0) + (if (activeProtectedPackage != null) 1 else 0)
}

data class BankingCompatibilityReport(
  val appRequestsOverlay: Boolean = false,
  val appHasAccessibilityService: Boolean = false,
  val appUsesMediaProjection: Boolean = false,
  val appHasInternetPermission: Boolean = false,
  val externalVirtualDisplays: List<String> = emptyList(),
  val otherEnabledAccessibilityServices: List<String> = emptyList(),
  val callAudioActive: Boolean = false,
  val isXiaomiFamily: Boolean = false,
  val notes: List<String> = emptyList(),
)
