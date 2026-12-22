package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.AppScreen
import com.example.ui.DevGuardViewModel
import com.example.ui.screens.AdbSetupScreen
import com.example.ui.screens.AppPickerScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.theme.DevGuardTheme

class MainActivity : ComponentActivity() {

  private val viewModel: DevGuardViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    setContent {
      val config by viewModel.config.collectAsStateWithLifecycle()
      val engineState by viewModel.engineState.collectAsStateWithLifecycle()
      val currentScreen by viewModel.currentScreen.collectAsStateWithLifecycle()
      val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
      val isLoadingApps by viewModel.isLoadingApps.collectAsStateWithLifecycle()
      val accessibilityServices by viewModel.accessibilityServices.collectAsStateWithLifecycle()
      val historyEntries by viewModel.historyEntries.collectAsStateWithLifecycle()
      val diagnosticChecks by viewModel.diagnosticChecks.collectAsStateWithLifecycle()
      val liveTestResults by viewModel.liveTestResults.collectAsStateWithLifecycle()
      val compatibilityReport by viewModel.compatibilityReport.collectAsStateWithLifecycle()
      val isRunningDiagnostics by viewModel.isRunningDiagnostics.collectAsStateWithLifecycle()
      val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
      val isSafeLaunching by viewModel.isSafeLaunching.collectAsStateWithLifecycle()
      val safeLaunchLabel by viewModel.safeLaunchLabel.collectAsStateWithLifecycle()
      val safeLaunchBlocked by viewModel.safeLaunchBlocked.collectAsStateWithLifecycle()

      val darkTheme = config.darkThemeOverride ?: isSystemInDarkTheme()

      // Optional runtime notification permission request on Android 13+ when monitoring starts
      val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
      ) {
        viewModel.refreshAll()
      }

      LaunchedEffect(config.masterAutomationEnabled, config.watchdogEnabled) {
        if ((config.masterAutomationEnabled || config.watchdogEnabled) &&
          Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
          !viewModel.permissionManager.hasNotificationPermission()
        ) {
          notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
      }

      DevGuardTheme(darkTheme = darkTheme) {
        Crossfade(targetState = currentScreen, label = "screen_crossfade") { screen ->
          when (screen) {
            AppScreen.DASHBOARD -> {
              DashboardScreen(
                config = config,
                engineState = engineState,
                accessibilityServices = accessibilityServices,
                statusBanner = statusBanner,
                isDarkTheme = darkTheme,
                isXiaomiDevice = viewModel.isXiaomiDevice,
                onToggleTheme = { viewModel.toggleThemeMode(darkTheme) },
                onRefresh = viewModel::refreshAll,
                onDismissBanner = viewModel::dismissBanner,
                onToggleManualBankingMode = viewModel::toggleManualBankingMode,
                onEmergencyRestoreAll = viewModel::emergencyRestoreAll,
                onSetMasterAutomation = viewModel::setMasterAutomation,
                onSetActivationDelay = viewModel::setActivationDelay,
                onSetRestorationDelay = viewModel::setRestorationDelay,
                onToggleAppSetting = viewModel::toggleAppSetting,
                onToggleAppPauseAccessibility = viewModel::toggleAppPauseAccessibility,
                onRemoveProtectedApp = viewModel::removeProtectedApp,
                onSafeLaunchApp = viewModel::safeLaunchApp,
                onPinShortcut = viewModel::pinSafeLaunchShortcut,
                isSafeLaunching = isSafeLaunching,
                safeLaunchLabel = safeLaunchLabel,
                safeLaunchBlocked = safeLaunchBlocked,
                onLaunchAnyway = viewModel::launchAnywayFromBlocked,
                onDismissSafeLaunchBlocked = viewModel::dismissSafeLaunchBlocked,
                onSetWatchdogEnabled = viewModel::setWatchdogEnabled,
                onSetPauseWatchedAccessibility = viewModel::setPauseWatchedAccessibility,
                onToggleWatchedService = viewModel::toggleWatchedService,
                onRunWatchdogCheck = viewModel::runWatchdogCheckNow,
                onOpenUsageAccessSettings = { viewModel.permissionManager.openUsageAccessSettings() },
                onOpenAccessibilitySettings = { viewModel.permissionManager.openAccessibilitySettings() },
                onRequestAddTile = viewModel::requestAddQuickSettingsTile,
                onNavigate = viewModel::navigateTo,
              )
            }

            AppScreen.APP_PICKER -> {
              AppPickerScreen(
                config = config,
                installedApps = installedApps,
                isLoading = isLoadingApps,
                onToggleApp = viewModel::toggleProtectedApp,
                onBack = viewModel::navigateBack,
              )
            }

            AppScreen.ADB_SETUP -> {
              AdbSetupScreen(
                adbCommand = viewModel.adbGrantCommand(),
                engineState = engineState,
                isXiaomiDevice = viewModel.isXiaomiDevice,
                onVerifyPermission = viewModel::verifyAdbPermission,
                onOpenUsageAccess = { viewModel.permissionManager.openUsageAccessSettings() },
                onOpenDeveloperOptions = { viewModel.permissionManager.openDeveloperOptions() },
                onOpenMiuiAutostart = viewModel::openMiuiAutostart,
                onOpenBatterySaver = viewModel::openBatterySaverSettings,
                onBack = {
                  viewModel.markAdbSetupSeen()
                  viewModel.navigateBack()
                },
              )
            }

            AppScreen.HISTORY -> {
              HistoryScreen(
                entries = historyEntries,
                onClearHistory = viewModel::clearHistory,
                onBack = viewModel::navigateBack,
              )
            }

            AppScreen.DIAGNOSTICS -> {
              DiagnosticsScreen(
                checks = diagnosticChecks,
                liveTestResults = liveTestResults,
                compatibilityReport = compatibilityReport,
                isRunning = isRunningDiagnostics,
                onRunNonDestructive = viewModel::runDiagnostics,
                onRunLiveTest = viewModel::runLiveFunctionalityTest,
                onOpenDeveloperOptions = { viewModel.permissionManager.openDeveloperOptions() },
                onOpenMiuiAutostart = viewModel::openMiuiAutostart,
                onOpenBatterySaver = viewModel::openBatterySaverSettings,
                onBack = viewModel::navigateBack,
              )
            }
          }
        }
      }
    }
  }

  override fun onResume() {
    super.onResume()
    viewModel.refreshAll()
  }
}
