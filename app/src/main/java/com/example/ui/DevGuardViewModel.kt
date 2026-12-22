package com.example.ui

import android.app.Application
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.DevGuardApp
import com.example.R
import com.example.data.db.HistoryEntity
import com.example.data.model.AccessibilityServiceItem
import com.example.data.model.AppConfig
import com.example.data.model.BankingCompatibilityReport
import com.example.data.model.DebuggingSetting
import com.example.data.model.DiagnosticCheck
import com.example.data.model.EngineState
import com.example.data.model.InstalledAppInfo
import com.example.core.OemHelper
import com.example.core.ShortcutHelper
import com.example.data.model.ProtectedAppConfig
import com.example.data.model.SafeLaunchResult
import com.example.service.BankingModeTileService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppScreen {
  DASHBOARD,
  APP_PICKER,
  ADB_SETUP,
  HISTORY,
  DIAGNOSTICS,
}

class DevGuardViewModel(application: Application) : AndroidViewModel(application) {

  private val app = application as DevGuardApp
  private val engine = app.automationEngine
  val permissionManager = app.permissionManager

  val config: StateFlow<AppConfig> = engine.config
  val engineState: StateFlow<EngineState> = engine.engineState

  val historyEntries: StateFlow<List<HistoryEntity>> = app.historyRepository.observeHistory()
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000L),
      initialValue = emptyList(),
    )

  private val _currentScreen = MutableStateFlow(AppScreen.DASHBOARD)
  val currentScreen: StateFlow<AppScreen> = _currentScreen.asStateFlow()

  private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
  val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

  private val _isLoadingApps = MutableStateFlow(false)
  val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

  private val _accessibilityServices = MutableStateFlow<List<AccessibilityServiceItem>>(emptyList())
  val accessibilityServices: StateFlow<List<AccessibilityServiceItem>> = _accessibilityServices.asStateFlow()

  private val _diagnosticChecks = MutableStateFlow<List<DiagnosticCheck>>(emptyList())
  val diagnosticChecks: StateFlow<List<DiagnosticCheck>> = _diagnosticChecks.asStateFlow()

  private val _liveTestResults = MutableStateFlow<List<DiagnosticCheck>>(emptyList())
  val liveTestResults: StateFlow<List<DiagnosticCheck>> = _liveTestResults.asStateFlow()

  private val _compatibilityReport = MutableStateFlow<BankingCompatibilityReport?>(null)
  val compatibilityReport: StateFlow<BankingCompatibilityReport?> = _compatibilityReport.asStateFlow()

  private val _isRunningDiagnostics = MutableStateFlow(false)
  val isRunningDiagnostics: StateFlow<Boolean> = _isRunningDiagnostics.asStateFlow()

  private val _statusBanner = MutableStateFlow<String?>(null)
  val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

  private val _isSafeLaunching = MutableStateFlow(false)
  val isSafeLaunching: StateFlow<Boolean> = _isSafeLaunching.asStateFlow()

  private val _safeLaunchLabel = MutableStateFlow<String?>(null)
  val safeLaunchLabel: StateFlow<String?> = _safeLaunchLabel.asStateFlow()

  private val _safeLaunchBlocked = MutableStateFlow<SafeLaunchResult.Blocked?>(null)
  val safeLaunchBlocked: StateFlow<SafeLaunchResult.Blocked?> = _safeLaunchBlocked.asStateFlow()

  val isXiaomiDevice: Boolean
    get() = OemHelper.isXiaomiFamily()

  init {
    viewModelScope.launch {
      engine.initialize()
      refreshAll()
    }
  }

  fun navigateTo(screen: AppScreen) {
    _currentScreen.value = screen
    if (screen == AppScreen.APP_PICKER && _installedApps.value.isEmpty()) {
      loadInstalledApps()
    }
    if (screen == AppScreen.DIAGNOSTICS && _diagnosticChecks.value.isEmpty()) {
      runDiagnostics()
    }
  }

  fun navigateBack() {
    _currentScreen.value = AppScreen.DASHBOARD
  }

  fun dismissBanner() {
    _statusBanner.value = null
  }

  fun refreshAll() {
    viewModelScope.launch {
      engine.refreshStatus()
      val watched = engine.config.value.watchedAccessibilityServices
      val discovered = withContext(Dispatchers.Default) {
        app.accessibilityWatchdog.discoverServices(watched)
      }
      _accessibilityServices.value = discovered
      _compatibilityReport.value = withContext(Dispatchers.Default) {
        app.diagnosticsManager.runBankingCompatibilityAudit()
      }
    }
  }

  fun loadInstalledApps() {
    if (_isLoadingApps.value) return
    _isLoadingApps.value = true
    viewModelScope.launch {
      val apps = withContext(Dispatchers.IO) {
        val pm = app.packageManager
        val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(launchIntent, PackageManager.MATCH_ALL)
        val selfPkg = app.packageName
        resolved
          .mapNotNull { it.activityInfo?.applicationInfo }
          .distinctBy { it.packageName }
          .filter { it.packageName != selfPkg }
          .map { info ->
            InstalledAppInfo(
              packageName = info.packageName,
              label = try {
                pm.getApplicationLabel(info).toString()
              } catch (_: Exception) {
                info.packageName
              },
              isSystemApp = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            )
          }
          .sortedBy { it.label.lowercase() }
      }
      _installedApps.value = apps
      _isLoadingApps.value = false
    }
  }

  fun setMasterAutomation(enabled: Boolean) {
    viewModelScope.launch {
      engine.updateConfig { it.copy(masterAutomationEnabled = enabled) }
      app.syncMonitorServiceState()
      if (enabled && !permissionManager.hasUsageAccess()) {
        _statusBanner.value = "Grant Usage Access to detect protected apps."
      }
    }
  }

  fun setActivationDelay(seconds: Int) {
    viewModelScope.launch {
      engine.updateConfig { it.copy(activationDelaySeconds = seconds) }
    }
  }

  fun setRestorationDelay(seconds: Int) {
    viewModelScope.launch {
      engine.updateConfig { it.copy(restorationDelaySeconds = seconds) }
    }
  }

  fun toggleProtectedApp(appInfo: InstalledAppInfo) {
    viewModelScope.launch {
      engine.updateConfig { current ->
        val mutable = current.protectedApps.toMutableMap()
        if (mutable.containsKey(appInfo.packageName)) {
          mutable.remove(appInfo.packageName)
        } else {
          mutable[appInfo.packageName] = ProtectedAppConfig(
            packageName = appInfo.packageName,
            appLabel = appInfo.label,
          )
        }
        current.copy(protectedApps = mutable)
      }
    }
  }

  fun removeProtectedApp(packageName: String) {
    viewModelScope.launch {
      engine.updateConfig { current ->
        val mutable = current.protectedApps.toMutableMap()
        mutable.remove(packageName)
        current.copy(protectedApps = mutable)
      }
    }
  }

  fun toggleAppSetting(packageName: String, setting: DebuggingSetting) {
    viewModelScope.launch {
      engine.updateConfig { current ->
        val existing = current.protectedApps[packageName] ?: return@updateConfig current
        val updated = when (setting) {
          DebuggingSetting.DEVELOPER_OPTIONS ->
            existing.copy(disableDeveloperOptions = !existing.disableDeveloperOptions)
          DebuggingSetting.USB_DEBUGGING ->
            existing.copy(disableUsbDebugging = !existing.disableUsbDebugging)
          DebuggingSetting.WIRELESS_DEBUGGING ->
            existing.copy(disableWirelessDebugging = !existing.disableWirelessDebugging)
        }
        current.copy(protectedApps = current.protectedApps + (packageName to updated))
      }
    }
  }

  fun toggleAppPauseAccessibility(packageName: String) {
    viewModelScope.launch {
      engine.updateConfig { current ->
        val existing = current.protectedApps[packageName] ?: return@updateConfig current
        val updated = existing.copy(pauseWatchedAccessibility = !existing.pauseWatchedAccessibility)
        current.copy(protectedApps = current.protectedApps + (packageName to updated))
      }
    }
  }

  fun setPauseWatchedAccessibility(enabled: Boolean) {
    viewModelScope.launch {
      engine.updateConfig { it.copy(pauseWatchedAccessibilityDuringProtection = enabled) }
    }
  }

  fun safeLaunchApp(appConfig: ProtectedAppConfig) {
    if (_isSafeLaunching.value) return
    _isSafeLaunching.value = true
    _safeLaunchLabel.value = appConfig.appLabel
    _safeLaunchBlocked.value = null
    viewModelScope.launch {
      val result = engine.prepareSafeLaunch(appConfig.packageName)
      app.syncMonitorServiceState()
      app.requestTileSync()
      refreshAll()
      _isSafeLaunching.value = false
      when (result) {
        is SafeLaunchResult.Ready -> {
          val launched = ShortcutHelper.launchTargetApp(app, result.packageName)
          if (!launched) {
            _statusBanner.value = "Protected, but could not open ${result.appLabel}"
          }
        }
        is SafeLaunchResult.Blocked -> {
          _safeLaunchBlocked.value = result
        }
      }
    }
  }

  fun launchAnywayFromBlocked() {
    val blocked = _safeLaunchBlocked.value ?: return
    _safeLaunchBlocked.value = null
    ShortcutHelper.launchTargetApp(app, blocked.packageName)
  }

  fun dismissSafeLaunchBlocked() {
    _safeLaunchBlocked.value = null
  }

  fun pinSafeLaunchShortcut(appConfig: ProtectedAppConfig) {
    val ok = ShortcutHelper.pinSafeLaunchShortcut(app, appConfig)
    _statusBanner.value = if (ok) {
      "Shortcut request sent for ${appConfig.appLabel}"
    } else {
      "Home-screen shortcut pinning is not supported by your launcher"
    }
  }

  fun openMiuiAutostart() {
    OemHelper.openMiuiAutostartSettings(app)
  }

  fun openBatterySaverSettings() {
    OemHelper.openBatterySaverSettings(app)
  }

  fun setWatchdogEnabled(enabled: Boolean) {
    viewModelScope.launch {
      engine.updateConfig { it.copy(watchdogEnabled = enabled) }
      app.syncMonitorServiceState()
      if (enabled) {
        engine.checkAccessibilityWatchdog(explicitCheck = true)
        refreshAll()
      }
    }
  }

  fun toggleWatchedService(componentId: String) {
    viewModelScope.launch {
      engine.updateConfig { current ->
        val mutable = current.watchedAccessibilityServices.toMutableSet()
        if (!mutable.add(componentId)) {
          mutable.remove(componentId)
        }
        current.copy(watchedAccessibilityServices = mutable)
      }
      refreshAll()
    }
  }

  fun runWatchdogCheckNow() {
    viewModelScope.launch {
      engine.checkAccessibilityWatchdog(explicitCheck = true)
      refreshAll()
      _statusBanner.value = engine.engineState.value.lastWatchdogMessage ?: "Watchdog check completed"
    }
  }

  fun toggleManualBankingMode() {
    viewModelScope.launch {
      val nowOn = engine.toggleManualBankingMode()
      app.syncMonitorServiceState()
      app.requestTileSync()
      _statusBanner.value = if (nowOn) {
        if (permissionManager.hasWriteSecureSettings()) {
          "Banking Mode active"
        } else {
          "Banking Mode active — ADB grant required to change settings"
        }
      } else {
        "Banking Mode turned off"
      }
    }
  }

  fun emergencyRestoreAll() {
    viewModelScope.launch {
      val summary = engine.emergencyRestoreAll()
      app.syncMonitorServiceState()
      app.requestTileSync()
      _statusBanner.value = if (summary.failedCount == 0) {
        "Restore All complete (${summary.restoredCount} restored, ${summary.skippedConflictCount} unchanged)"
      } else {
        "Restore finished with ${summary.failedCount} error(s) — check History"
      }
    }
  }

  fun markAdbSetupSeen() {
    viewModelScope.launch {
      engine.updateConfig { it.copy(adbSetupSeen = true) }
    }
  }

  fun verifyAdbPermission(): Boolean {
    val granted = permissionManager.hasWriteSecureSettings()
    refreshAll()
    _statusBanner.value = if (granted) {
      "WRITE_SECURE_SETTINGS verified!"
    } else {
      "Permission not granted yet. Run the ADB command and try again."
    }
    return granted
  }

  fun toggleThemeMode(currentlyDark: Boolean) {
    viewModelScope.launch {
      engine.updateConfig { it.copy(darkThemeOverride = !currentlyDark) }
    }
  }

  fun clearHistory() {
    viewModelScope.launch {
      app.historyRepository.clearAll()
      _statusBanner.value = "Activity history cleared"
    }
  }

  fun runDiagnostics() {
    if (_isRunningDiagnostics.value) return
    _isRunningDiagnostics.value = true
    viewModelScope.launch {
      val checks = withContext(Dispatchers.Default) {
        app.diagnosticsManager.runNonDestructiveDiagnostics()
      }
      val compat = withContext(Dispatchers.Default) {
        app.diagnosticsManager.runBankingCompatibilityAudit()
      }
      _diagnosticChecks.value = checks
      _compatibilityReport.value = compat
      _isRunningDiagnostics.value = false
    }
  }

  fun runLiveFunctionalityTest(setting: DebuggingSetting = DebuggingSetting.USB_DEBUGGING) {
    if (_isRunningDiagnostics.value) return
    _isRunningDiagnostics.value = true
    viewModelScope.launch {
      val results = withContext(Dispatchers.Default) {
        app.diagnosticsManager.runLiveFunctionalityTest(setting)
      }
      _liveTestResults.value = results
      refreshAll()
      _isRunningDiagnostics.value = false
      _statusBanner.value = "Live functionality test completed — see results below"
    }
  }

  fun requestAddQuickSettingsTile() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      try {
        val statusBarManager = app.getSystemService(StatusBarManager::class.java)
        statusBarManager?.requestAddTileService(
          ComponentName(app, BankingModeTileService::class.java),
          app.getString(R.string.tile_banking_mode_label),
          Icon.createWithResource(app, R.drawable.ic_tile_banking_mode),
          app.mainExecutor,
        ) { resultCode ->
          val msg = when (resultCode) {
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Banking Mode tile added"
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "Banking Mode tile is already added"
            else -> "Add Banking Mode manually from Quick Settings edit menu"
          }
          Toast.makeText(app, msg, Toast.LENGTH_SHORT).show()
        }
      } catch (_: Exception) {
        _statusBanner.value = "Pull down Quick Settings, tap Edit, and drag Banking Mode into active tiles."
      }
    } else {
      _statusBanner.value = "Pull down Quick Settings, tap Edit, and drag Banking Mode into active tiles."
    }
  }

  fun adbGrantCommand(): String = permissionManager.adbGrantCommand()
}
