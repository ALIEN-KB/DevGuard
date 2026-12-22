package com.example

import android.app.Application
import android.content.ComponentName
import android.os.Build
import android.service.quicksettings.TileService
import com.example.core.AndroidAccessibilityWatchdog
import com.example.core.AndroidDebuggingSettingsController
import com.example.core.AutomationEngine
import com.example.core.DiagnosticsManager
import com.example.core.ForegroundAppMonitor
import com.example.core.PermissionManager
import com.example.core.RestorationManager
import com.example.data.db.DevGuardDatabase
import com.example.data.repository.HistoryRepository
import com.example.data.repository.StateRepository
import com.example.service.BankingModeTileService
import com.example.service.ProtectionMonitorService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DevGuardApp : Application() {

  val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  lateinit var database: DevGuardDatabase
    private set
  lateinit var historyRepository: HistoryRepository
    private set
  lateinit var stateRepository: StateRepository
    private set
  lateinit var permissionManager: PermissionManager
    private set
  lateinit var debuggingSettingsController: AndroidDebuggingSettingsController
    private set
  lateinit var accessibilityWatchdog: AndroidAccessibilityWatchdog
    private set
  lateinit var foregroundAppMonitor: ForegroundAppMonitor
    private set
  lateinit var restorationManager: RestorationManager
    private set
  lateinit var automationEngine: AutomationEngine
    private set
  lateinit var diagnosticsManager: DiagnosticsManager
    private set

  override fun onCreate() {
    super.onCreate()

    database = DevGuardDatabase.getInstance(this)
    historyRepository = HistoryRepository(database.historyDao())
    stateRepository = StateRepository(this)
    permissionManager = PermissionManager(this)
    debuggingSettingsController = AndroidDebuggingSettingsController(this, permissionManager)
    accessibilityWatchdog = AndroidAccessibilityWatchdog(this, permissionManager)
    foregroundAppMonitor = ForegroundAppMonitor(this, permissionManager)
    restorationManager = RestorationManager(debuggingSettingsController, historyRepository)

    automationEngine = AutomationEngine(
      scope = appScope,
      stateStore = stateRepository,
      historyLogger = historyRepository,
      permissionChecker = permissionManager,
      settingsGateway = debuggingSettingsController,
      accessibilityGateway = accessibilityWatchdog,
      restorationManager = restorationManager,
      onTileStateChanged = { requestTileSync() },
    )

    diagnosticsManager = DiagnosticsManager(
      context = this,
      permissionChecker = permissionManager,
      settingsGateway = debuggingSettingsController,
      accessibilityGateway = accessibilityWatchdog,
      foregroundAppProvider = foregroundAppMonitor,
      stateStore = stateRepository,
      historyLogger = historyRepository,
    )

    appScope.launch {
      automationEngine.initialize()
      syncMonitorServiceState()
    }
  }

  fun syncMonitorServiceState() {
    val cfg = automationEngine.config.value
    val st = automationEngine.engineState.value
    val shouldRun = cfg.masterAutomationEnabled || cfg.watchdogEnabled || st.manualBankingMode
    if (shouldRun) {
      ProtectionMonitorService.start(this)
    } else {
      ProtectionMonitorService.stop(this)
    }
  }

  fun requestTileSync() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      try {
        TileService.requestListeningState(
          this,
          ComponentName(this, BankingModeTileService::class.java),
        )
      } catch (_: Exception) {
        // Ignore if tile not yet added or system rejects request
      }
    }
  }
}
