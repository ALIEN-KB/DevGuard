package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AccessibilityServiceItem
import com.example.data.model.AppConfig
import com.example.data.model.DebuggingSetting
import com.example.data.model.EnginePhase
import com.example.data.model.EngineState
import com.example.data.model.ProtectedAppConfig
import com.example.data.model.SafeLaunchResult
import com.example.data.model.SettingValue
import com.example.ui.AppScreen
import com.example.ui.components.BadgeTone
import com.example.ui.components.CollapsibleHeaderRow
import com.example.ui.components.DelayOptionChip
import com.example.ui.components.SectionCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusRow
import com.example.ui.theme.statusColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
  config: AppConfig,
  engineState: EngineState,
  accessibilityServices: List<AccessibilityServiceItem>,
  statusBanner: String?,
  isDarkTheme: Boolean,
  isXiaomiDevice: Boolean,
  onToggleTheme: () -> Unit,
  onRefresh: () -> Unit,
  onDismissBanner: () -> Unit,
  onToggleManualBankingMode: () -> Unit,
  onEmergencyRestoreAll: () -> Unit,
  onSetMasterAutomation: (Boolean) -> Unit,
  onSetActivationDelay: (Int) -> Unit,
  onSetRestorationDelay: (Int) -> Unit,
  onToggleAppSetting: (String, DebuggingSetting) -> Unit,
  onToggleAppPauseAccessibility: (String) -> Unit,
  onRemoveProtectedApp: (String) -> Unit,
  onSafeLaunchApp: (ProtectedAppConfig) -> Unit,
  onPinShortcut: (ProtectedAppConfig) -> Unit,
  isSafeLaunching: Boolean,
  safeLaunchLabel: String?,
  safeLaunchBlocked: SafeLaunchResult.Blocked?,
  onLaunchAnyway: () -> Unit,
  onDismissSafeLaunchBlocked: () -> Unit,
  onSetWatchdogEnabled: (Boolean) -> Unit,
  onSetPauseWatchedAccessibility: (Boolean) -> Unit,
  onToggleWatchedService: (String) -> Unit,
  onRunWatchdogCheck: () -> Unit,
  onOpenUsageAccessSettings: () -> Unit,
  onOpenAccessibilitySettings: () -> Unit,
  onRequestAddTile: () -> Unit,
  onNavigate: (AppScreen) -> Unit,
) {
  val snackbarHostState = remember { SnackbarHostState() }
  var editingAppPackage by remember { mutableStateOf<String?>(null) }
  var timingExpanded by remember { mutableStateOf(false) }
  var statusExpanded by remember { mutableStateOf(false) }

  val unwatchedEnabled = remember(accessibilityServices) {
    accessibilityServices.filter { it.isEnabled == true && !it.isMonitored }
  }
  var watchdogServicesExpanded by remember { mutableStateOf(false) }

  // Auto-expand Accessibility services whenever an unwatched enabled service can trigger banking warnings
  val effectiveServicesExpanded = watchdogServicesExpanded || unwatchedEnabled.isNotEmpty()

  LaunchedEffect(statusBanner) {
    if (!statusBanner.isNullOrBlank()) {
      snackbarHostState.showSnackbar(statusBanner)
      onDismissBanner()
    }
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Shield,
              contentDescription = stringResource(R.string.cd_shield_status),
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(20.dp),
            )
            Text(
              text = stringResource(R.string.app_name),
              style = MaterialTheme.typography.headlineSmall,
            )
          }
        },
        actions = {
          IconButton(
            onClick = onRefresh,
            modifier = Modifier.testTag("dashboard_refresh_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Refresh,
              contentDescription = stringResource(R.string.cd_refresh),
            )
          }
          IconButton(
            onClick = onToggleTheme,
            modifier = Modifier.testTag("theme_toggle_button"),
          ) {
            Icon(
              imageVector = if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
              contentDescription = "Toggle theme",
            )
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background,
          titleContentColor = MaterialTheme.colorScheme.onBackground,
        ),
      )
    },
    snackbarHost = { SnackbarHost(snackbarHostState) },
    containerColor = MaterialTheme.colorScheme.background,
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 640.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // 1. Primary Action Bar: Status + Manual Banking Mode (+ conditional Restore All)
        item(key = "hero_control") {
          ProtectionControlBar(
            engineState = engineState,
            onToggleManualBankingMode = onToggleManualBankingMode,
            onEmergencyRestoreAll = onEmergencyRestoreAll,
          )
        }

        // 2. Unified Conditional "Setup Needed" Checklist (vanishes when all ready)
        val hasSetupBlockers = !engineState.hasWriteSecureSettings ||
          !engineState.hasUsageAccess ||
          unwatchedEnabled.isNotEmpty() ||
          (isXiaomiDevice && !engineState.hasWriteSecureSettings)
        if (hasSetupBlockers) {
          item(key = "setup_needed") {
            SetupNeededChecklistCard(
              engineState = engineState,
              isXiaomiDevice = isXiaomiDevice,
              unwatchedEnabled = unwatchedEnabled,
              onOpenAdbSetup = { onNavigate(AppScreen.ADB_SETUP) },
              onOpenUsageAccess = onOpenUsageAccessSettings,
              onWatchService = onToggleWatchedService,
            )
          }
        }

        // 3. Daily Primary Section: Protected Apps & Safe Launch (configuration collapsed below)
        item(key = "section_protected_apps") {
          ProtectedAppsSection(
            config = config,
            timingExpanded = timingExpanded,
            onToggleTimingExpanded = { timingExpanded = !timingExpanded },
            onSetMasterAutomation = onSetMasterAutomation,
            onSetActivationDelay = onSetActivationDelay,
            onSetRestorationDelay = onSetRestorationDelay,
            onOpenAppPicker = { onNavigate(AppScreen.APP_PICKER) },
            onEditApp = { editingAppPackage = it.packageName },
            onSafeLaunchApp = onSafeLaunchApp,
          )
        }

        // 4. Accessibility Watchdog (services collapsed by default unless unwatched enabled service exists)
        item(key = "section_watchdog") {
          AccessibilityWatchdogSection(
            config = config,
            engineState = engineState,
            services = accessibilityServices,
            servicesExpanded = effectiveServicesExpanded,
            canCollapseServices = unwatchedEnabled.isEmpty(),
            onToggleServicesExpanded = { watchdogServicesExpanded = !watchdogServicesExpanded },
            onSetWatchdogEnabled = onSetWatchdogEnabled,
            onSetPauseWatchedAccessibility = onSetPauseWatchedAccessibility,
            onToggleWatchedService = onToggleWatchedService,
            onRunWatchdogCheck = onRunWatchdogCheck,
            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
          )
        }

        // 5. Collapsible System Status (default collapsed with summary)
        item(key = "section_status") {
          CollapsibleSystemStatusSection(
            config = config,
            engineState = engineState,
            expanded = statusExpanded,
            onToggleExpanded = { statusExpanded = !statusExpanded },
            onOpenAdbSetup = { onNavigate(AppScreen.ADB_SETUP) },
            onOpenUsageAccess = onOpenUsageAccessSettings,
            onRequestAddTile = onRequestAddTile,
          )
        }

        // 6. Compact Tools Row (no duplicate Restore All)
        item(key = "section_tools") {
          ToolsFooterRow(
            onOpenDiagnostics = { onNavigate(AppScreen.DIAGNOSTICS) },
            onOpenHistory = { onNavigate(AppScreen.HISTORY) },
            onOpenAdbSetup = { onNavigate(AppScreen.ADB_SETUP) },
          )
        }

        item(key = "bottom_spacer") {
          Spacer(Modifier.height(16.dp))
        }
      }
    }
  }

  // Per-app Rule Edit Modal Bottom Sheet (progressive disclosure)
  val editingApp = editingAppPackage?.let { config.protectedApps[it] }
  if (editingApp != null) {
    AppRuleEditSheet(
      appConfig = editingApp,
      onToggleSetting = { setting -> onToggleAppSetting(editingApp.packageName, setting) },
      onTogglePauseAccessibility = { onToggleAppPauseAccessibility(editingApp.packageName) },
      onPinShortcut = {
        onPinShortcut(editingApp)
        editingAppPackage = null
      },
      onRemove = {
        onRemoveProtectedApp(editingApp.packageName)
        editingAppPackage = null
      },
      onDismiss = { editingAppPackage = null },
    )
  }

  if (isSafeLaunching) {
    AlertDialog(
      onDismissRequest = {},
      title = { Text("Securing ${safeLaunchLabel ?: "App"}…") },
      text = {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
          Text(
            text = "Disabling debugging toggles and pausing watched Accessibility services before launch.",
            style = MaterialTheme.typography.bodySmall,
          )
        }
      },
      confirmButton = {},
    )
  }

  safeLaunchBlocked?.let { blocked ->
    AlertDialog(
      onDismissRequest = onDismissSafeLaunchBlocked,
      title = {
        Text(
          text = "Safe Launch Paused",
          color = MaterialTheme.colorScheme.error,
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "${blocked.appLabel} was not launched because these protections stayed enabled:",
            style = MaterialTheme.typography.bodySmall,
          )
          blocked.blockers.forEach { blocker ->
            Text(
              text = "• ${blocker.label}: ${blocker.detail}",
              style = MaterialTheme.typography.bodySmall,
              fontWeight = FontWeight.Medium,
            )
          }
          Text(
            text = blocked.hint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onDismissSafeLaunchBlocked()
            onNavigate(AppScreen.ADB_SETUP)
          },
          modifier = Modifier.testTag("safe_launch_fix_setup_button"),
        ) {
          Text("Open Setup")
        }
      },
      dismissButton = {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          TextButton(onClick = onDismissSafeLaunchBlocked) {
            Text("Cancel")
          }
          TextButton(
            onClick = onLaunchAnyway,
            modifier = Modifier.testTag("safe_launch_anyway_button"),
          ) {
            Text("Launch Anyway")
          }
        }
      },
    )
  }
}

@Composable
private fun ProtectionControlBar(
  engineState: EngineState,
  onToggleManualBankingMode: () -> Unit,
  onEmergencyRestoreAll: () -> Unit,
) {
  val isProtected = engineState.phase == EnginePhase.PROTECTED
  val phaseBadge = when (engineState.phase) {
    EnginePhase.PROTECTED -> "Protected" to BadgeTone.SUCCESS
    EnginePhase.ACTIVATION_COUNTDOWN -> "Activating ${engineState.countdownRemainingSeconds ?: 0}s" to BadgeTone.WARNING
    EnginePhase.RESTORATION_COUNTDOWN -> "Restoring ${engineState.countdownRemainingSeconds ?: 0}s" to BadgeTone.WARNING
    EnginePhase.MONITORING -> "Monitoring" to BadgeTone.PRIMARY
    EnginePhase.RECOVERY_REQUIRED -> "Recovery Needed" to BadgeTone.WARNING
    EnginePhase.ERROR -> "Failed" to BadgeTone.ERROR
    EnginePhase.INACTIVE -> "Inactive" to BadgeTone.NEUTRAL
  }

  val containerColor = if (isProtected) {
    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
  } else {
    MaterialTheme.colorScheme.surfaceContainer
  }

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    color = containerColor,
    border = BorderStroke(
      1.dp,
      if (isProtected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
      else MaterialTheme.statusColors.cardBorder.copy(alpha = 0.55f),
    ),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Protection Status",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Spacer(Modifier.height(2.dp))
          Text(
            text = engineState.statusMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Spacer(Modifier.width(8.dp))
        StatusPill(text = phaseBadge.first, tone = phaseBadge.second)
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Button(
          onClick = onToggleManualBankingMode,
          modifier = Modifier
            .weight(1f)
            .testTag("banking_mode_toggle_button"),
          shape = MaterialTheme.shapes.medium,
          colors = if (engineState.manualBankingMode) {
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.primary,
              contentColor = MaterialTheme.colorScheme.onPrimary,
            )
          } else {
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
              contentColor = MaterialTheme.colorScheme.onSurface,
            )
          },
          contentPadding = PaddingValues(vertical = 12.dp, horizontal = 12.dp),
        ) {
          Icon(
            imageVector = if (engineState.manualBankingMode) Icons.Rounded.VerifiedUser else Icons.Outlined.Security,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(8.dp))
          Text(
            text = if (engineState.manualBankingMode) "Banking Mode On" else "Banking Mode",
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            softWrap = false,
          )
        }

        AnimatedVisibility(
          visible = engineState.modifiedSettings.isNotEmpty() ||
            engineState.pausedAccessibilityServices.isNotEmpty() ||
            engineState.phase == EnginePhase.RECOVERY_REQUIRED,
        ) {
          OutlinedButton(
            onClick = onEmergencyRestoreAll,
            modifier = Modifier.testTag("hero_restore_all_button"),
            shape = MaterialTheme.shapes.medium,
            contentPadding = PaddingValues(vertical = 12.dp, horizontal = 14.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Restore,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
              text = "Restore All",
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              softWrap = false,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun SetupNeededChecklistCard(
  engineState: EngineState,
  isXiaomiDevice: Boolean,
  unwatchedEnabled: List<AccessibilityServiceItem>,
  onOpenAdbSetup: () -> Unit,
  onOpenUsageAccess: () -> Unit,
  onWatchService: (String) -> Unit,
) {
  val status = MaterialTheme.statusColors
  Surface(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("setup_needed_card"),
    shape = MaterialTheme.shapes.large,
    color = status.warningContainer.copy(alpha = 0.55f),
    border = BorderStroke(1.dp, status.warning.copy(alpha = 0.4f)),
  ) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(bottom = 8.dp),
      ) {
        Icon(
          imageVector = Icons.Outlined.WarningAmber,
          contentDescription = null,
          tint = status.warning,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = "Setup Needed",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }

      if (!engineState.hasWriteSecureSettings) {
        SetupChecklistRow(
          title = "One-time ADB grant missing",
          detail = "Required to turn off debugging and Accessibility services",
          actionLabel = "Fix Setup",
          onClick = onOpenAdbSetup,
          testTag = "adb_required_banner",
        )
      }

      if (!engineState.hasUsageAccess) {
        if (!engineState.hasWriteSecureSettings) {
          HorizontalDivider(color = status.warning.copy(alpha = 0.2f))
        }
        SetupChecklistRow(
          title = "Usage Access is off",
          detail = "Needed to restore settings after leaving a bank app",
          actionLabel = "Open",
          onClick = onOpenUsageAccess,
          testTag = "setup_usage_action",
        )
      }

      if (isXiaomiDevice && !engineState.hasWriteSecureSettings) {
        HorizontalDivider(color = status.warning.copy(alpha = 0.2f))
        SetupChecklistRow(
          title = "HyperOS security checklist",
          detail = "Enable USB debugging (Security settings) & Autostart",
          actionLabel = "Review",
          onClick = onOpenAdbSetup,
          testTag = "setup_hyperos_action",
        )
      }

      unwatchedEnabled.forEach { svc ->
        HorizontalDivider(color = status.warning.copy(alpha = 0.2f))
        SetupChecklistRow(
          title = "${svc.appLabel} is enabled",
          detail = "May trigger Accessibility warnings in bank apps",
          actionLabel = "Pause",
          onClick = { onWatchService(svc.componentId) },
          testTag = "setup_pause_service_${svc.componentId}",
        )
      }
    }
  }
}

@Composable
private fun SetupChecklistRow(
  title: String,
  detail: String,
  actionLabel: String,
  onClick: () -> Unit,
  testTag: String,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = detail,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Spacer(Modifier.width(8.dp))
    TextButton(
      onClick = onClick,
      modifier = Modifier.testTag(testTag),
    ) {
      Text(actionLabel, fontWeight = FontWeight.SemiBold)
    }
  }
}

@Composable
private fun ProtectedAppsSection(
  config: AppConfig,
  timingExpanded: Boolean,
  onToggleTimingExpanded: () -> Unit,
  onSetMasterAutomation: (Boolean) -> Unit,
  onSetActivationDelay: (Int) -> Unit,
  onSetRestorationDelay: (Int) -> Unit,
  onOpenAppPicker: () -> Unit,
  onEditApp: (ProtectedAppConfig) -> Unit,
  onSafeLaunchApp: (ProtectedAppConfig) -> Unit,
) {
  SectionCard {
    SectionHeader(
      label = "Protected Apps",
      icon = Icons.Outlined.Security,
      trailing = {
        TextButton(
          onClick = onOpenAppPicker,
          modifier = Modifier.testTag("select_apps_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Add,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(Modifier.width(4.dp))
          Text(if (config.protectedApps.isEmpty()) "Add" else "Manage")
        }
      },
    )

    if (config.protectedApps.isEmpty()) {
      Text(
        text = "Add your banking or security-sensitive apps to Safe Launch them with debugging and watched Accessibility services already turned off.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(Modifier.height(10.dp))
      FilledTonalButton(
        onClick = onOpenAppPicker,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
      ) {
        Icon(
          imageVector = Icons.Outlined.Add,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text("Select Protected Apps")
      }
    } else {
      val apps = config.protectedApps.values.sortedBy { it.appLabel.lowercase() }
      apps.forEachIndexed { index, appCfg ->
        if (index > 0) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        ProtectedAppFlatRow(
          appConfig = appCfg,
          onEdit = { onEditApp(appCfg) },
          onSafeLaunch = { onSafeLaunchApp(appCfg) },
        )
      }
    }

    Spacer(Modifier.height(8.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    val autoLabel = if (config.masterAutomationEnabled) "On" else "Off"
    val actLabel = if (config.activationDelaySeconds == 0) "instant" else "${config.activationDelaySeconds}s"
    val resLabel = if (config.restorationDelaySeconds == 0) "instant" else "${config.restorationDelaySeconds}s"

    CollapsibleHeaderRow(
      title = "Automation & Timing",
      summary = "Background detection $autoLabel · $actLabel start / $resLabel restore",
      expanded = timingExpanded,
      onToggle = onToggleTimingExpanded,
      testTag = "toggle_timing_section",
    )

    AnimatedVisibility(visible = timingExpanded) {
      Column(
        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Automatic background detection",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium,
            )
            Text(
              text = "Detect protected apps even when launched outside DevGuard",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Spacer(Modifier.width(8.dp))
          Switch(
            checked = config.masterAutomationEnabled,
            onCheckedChange = onSetMasterAutomation,
            modifier = Modifier.testTag("master_automation_switch"),
          )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "Activation delay",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            AppConfig.ACTIVATION_DELAY_OPTIONS.forEach { sec ->
              DelayOptionChip(
                label = if (sec == 0) "Instant" else "${sec}s",
                selected = config.activationDelaySeconds == sec,
                onClick = { onSetActivationDelay(sec) },
                testTag = "activation_delay_$sec",
              )
            }
          }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "Restoration delay",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            AppConfig.RESTORATION_DELAY_OPTIONS.forEach { sec ->
              DelayOptionChip(
                label = if (sec == 0) "Instant" else "${sec}s",
                selected = config.restorationDelaySeconds == sec,
                onClick = { onSetRestorationDelay(sec) },
                testTag = "restoration_delay_$sec",
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ProtectedAppFlatRow(
  appConfig: ProtectedAppConfig,
  onEdit: () -> Unit,
  onSafeLaunch: () -> Unit,
) {
  val summaryParts = buildList {
    if (appConfig.disableDeveloperOptions) add("Dev")
    if (appConfig.disableUsbDebugging) add("USB")
    if (appConfig.disableWirelessDebugging) add("Wi-Fi")
    if (appConfig.pauseWatchedAccessibility) add("Accessibility paused")
  }
  val summaryText = if (summaryParts.isEmpty()) "No rules enabled" else summaryParts.joinToString(" · ")

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = appConfig.appLabel,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.height(2.dp))
      Text(
        text = summaryText,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
    IconButton(
      onClick = onEdit,
      modifier = Modifier.testTag("edit_app_${appConfig.packageName}"),
    ) {
      Icon(
        imageVector = Icons.Outlined.MoreVert,
        contentDescription = "Edit rules for ${appConfig.appLabel}",
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    FilledTonalButton(
      onClick = onSafeLaunch,
      modifier = Modifier.testTag("safe_launch_${appConfig.packageName}"),
      shape = MaterialTheme.shapes.small,
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    ) {
      Icon(
        imageVector = Icons.Outlined.PlayArrow,
        contentDescription = null,
        modifier = Modifier.size(16.dp),
      )
      Spacer(Modifier.width(4.dp))
      Text(
        text = "Launch",
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        softWrap = false,
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppRuleEditSheet(
  appConfig: ProtectedAppConfig,
  onToggleSetting: (DebuggingSetting) -> Unit,
  onTogglePauseAccessibility: () -> Unit,
  onPinShortcut: () -> Unit,
  onRemove: () -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainer,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(
        text = appConfig.appLabel,
        style = MaterialTheme.typography.titleMedium,
      )
      Text(
        text = appConfig.packageName,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(Modifier.height(10.dp))
      Text(
        text = "Disable before launch & while open",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Medium,
      )

      SheetToggleRow(
        title = "Developer Options",
        checked = appConfig.disableDeveloperOptions,
        onToggle = { onToggleSetting(DebuggingSetting.DEVELOPER_OPTIONS) },
        testTag = "toggle_dev_${appConfig.packageName}",
      )
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      SheetToggleRow(
        title = "USB Debugging",
        checked = appConfig.disableUsbDebugging,
        onToggle = { onToggleSetting(DebuggingSetting.USB_DEBUGGING) },
        testTag = "toggle_usb_${appConfig.packageName}",
      )
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      SheetToggleRow(
        title = "Wireless Debugging",
        checked = appConfig.disableWirelessDebugging,
        onToggle = { onToggleSetting(DebuggingSetting.WIRELESS_DEBUGGING) },
        testTag = "toggle_wifi_${appConfig.packageName}",
      )
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      SheetToggleRow(
        title = "Pause watched Accessibility services",
        checked = appConfig.pauseWatchedAccessibility,
        onToggle = onTogglePauseAccessibility,
        testTag = "toggle_a11y_${appConfig.packageName}",
      )

      Spacer(Modifier.height(14.dp))
      OutlinedButton(
        onClick = onPinShortcut,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("pin_shortcut_${appConfig.packageName}"),
        shape = MaterialTheme.shapes.medium,
      ) {
        Icon(
          imageVector = Icons.Outlined.PushPin,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text("Pin Safe Launch Shortcut to Home Screen")
      }
      Spacer(Modifier.height(4.dp))
      TextButton(
        onClick = onRemove,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("remove_app_${appConfig.packageName}"),
      ) {
        Icon(
          imageVector = Icons.Outlined.DeleteOutline,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.error,
          modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
          text = "Remove ${appConfig.appLabel}",
          color = MaterialTheme.colorScheme.error,
        )
      }
    }
  }
}

@Composable
private fun SheetToggleRow(
  title: String,
  checked: Boolean,
  onToggle: () -> Unit,
  testTag: String,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onToggle)
      .padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.bodyLarge,
      modifier = Modifier.weight(1f),
    )
    Switch(
      checked = checked,
      onCheckedChange = { onToggle() },
      modifier = Modifier.testTag(testTag),
    )
  }
}

@Composable
private fun AccessibilityWatchdogSection(
  config: AppConfig,
  engineState: EngineState,
  services: List<AccessibilityServiceItem>,
  servicesExpanded: Boolean,
  canCollapseServices: Boolean,
  onToggleServicesExpanded: () -> Unit,
  onSetWatchdogEnabled: (Boolean) -> Unit,
  onSetPauseWatchedAccessibility: (Boolean) -> Unit,
  onToggleWatchedService: (String) -> Unit,
  onRunWatchdogCheck: () -> Unit,
  onOpenAccessibilitySettings: () -> Unit,
) {
  val watchedCount = config.watchedAccessibilityServices.size
  val summaryText = if (services.isEmpty()) {
    "No third-party Accessibility services found"
  } else {
    "$watchedCount watched · ${services.size} discovered"
  }

  SectionCard {
    SectionHeader(
      label = "Accessibility Watchdog",
      icon = Icons.Outlined.AccessibilityNew,
      trailing = {
        Switch(
          checked = config.watchdogEnabled,
          onCheckedChange = onSetWatchdogEnabled,
          modifier = Modifier.testTag("watchdog_master_switch"),
        )
      },
    )

    if (engineState.isWatchdogSuspendedForProtection) {
      StatusPill(
        text = "Paused for protection (${engineState.pausedAccessibilityServices.size})",
        tone = BadgeTone.WARNING,
      )
      Spacer(Modifier.height(8.dp))
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(bottom = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Pause watched services during banking",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = "Turns them off while protected & restores afterward",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Spacer(Modifier.width(8.dp))
      Switch(
        checked = config.pauseWatchedAccessibilityDuringProtection,
        onCheckedChange = onSetPauseWatchedAccessibility,
        modifier = Modifier.testTag("pause_a11y_during_protection_switch"),
      )
    }

    if (services.isNotEmpty()) {
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      CollapsibleHeaderRow(
        title = "Services",
        summary = summaryText,
        expanded = servicesExpanded,
        onToggle = { if (canCollapseServices) onToggleServicesExpanded() },
        testTag = "toggle_watchdog_services",
      )

      AnimatedVisibility(visible = servicesExpanded) {
        Column(modifier = Modifier.padding(top = 2.dp)) {
          services.forEachIndexed { index, svc ->
            if (index > 0) {
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            val isPausedNow = svc.componentId in engineState.pausedAccessibilityServices
            val stateNote = when {
              isPausedNow -> "Paused"
              svc.isEnabled == true -> "Enabled"
              svc.isEnabled == false -> "Disabled"
              else -> "Unknown"
            }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleWatchedService(svc.componentId) }
                .padding(vertical = 8.dp)
                .testTag("watchdog_service_${svc.componentId}"),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "${svc.appLabel} · ${svc.serviceLabel}",
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = FontWeight.Medium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  if (isPausedNow) {
                    StatusPill(text = "Paused", tone = BadgeTone.WARNING)
                  } else if (svc.isEnabled == true && !svc.isMonitored) {
                    StatusPill(text = "Enabled · Unwatched", tone = BadgeTone.WARNING)
                  } else {
                    Text(
                      text = "$stateNote · ${if (svc.isMonitored) "Watched" else "Ignored"}",
                      style = MaterialTheme.typography.bodySmall,
                      color = if (svc.isMonitored) MaterialTheme.colorScheme.primary
                      else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
              }
              Spacer(Modifier.width(8.dp))
              Switch(
                checked = svc.isMonitored,
                onCheckedChange = { onToggleWatchedService(svc.componentId) },
              )
            }
          }

          Spacer(Modifier.height(6.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            TextButton(
              onClick = onOpenAccessibilitySettings,
              modifier = Modifier.testTag("open_accessibility_settings_button"),
            ) {
              Text("Android Settings")
            }
            TextButton(
              onClick = onRunWatchdogCheck,
              modifier = Modifier.testTag("check_watchdog_now_button"),
            ) {
              Text("Check Now")
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CollapsibleSystemStatusSection(
  config: AppConfig,
  engineState: EngineState,
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  onOpenAdbSetup: () -> Unit,
  onOpenUsageAccess: () -> Unit,
  onRequestAddTile: () -> Unit,
) {
  val missingCount = (if (!engineState.hasWriteSecureSettings) 1 else 0) +
    (if (!engineState.hasUsageAccess) 1 else 0)
  val summaryText = if (missingCount == 0) "All permissions ready" else "$missingCount permission(s) needed"

  SectionCard {
    CollapsibleHeaderRow(
      title = "System Status",
      summary = summaryText,
      expanded = expanded,
      onToggle = onToggleExpanded,
      summaryTone = if (missingCount == 0) BadgeTone.SUCCESS else BadgeTone.WARNING,
      testTag = "toggle_system_status",
    )

    AnimatedVisibility(visible = expanded) {
      Column(modifier = Modifier.padding(top = 4.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        StatusRow(
          title = "ADB Authorization",
          subtitle = "WRITE_SECURE_SETTINGS",
          statusText = if (engineState.hasWriteSecureSettings) "Granted" else "Required",
          tone = if (engineState.hasWriteSecureSettings) BadgeTone.SUCCESS else BadgeTone.WARNING,
          usePill = !engineState.hasWriteSecureSettings,
          onClick = onOpenAdbSetup,
          testTag = "status_adb_row",
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        StatusRow(
          title = "Usage Access",
          subtitle = "Foreground app detection",
          statusText = if (engineState.hasUsageAccess) "Granted" else "Required",
          tone = if (engineState.hasUsageAccess) BadgeTone.SUCCESS else BadgeTone.WARNING,
          usePill = !engineState.hasUsageAccess,
          onClick = onOpenUsageAccess,
          testTag = "status_usage_row",
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        StatusRow(
          title = "Foreground Monitor",
          statusText = if (engineState.isMonitorServiceRunning) "Running" else "Idle",
          tone = if (engineState.isMonitorServiceRunning) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
          usePill = false,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        StatusRow(
          title = "Developer Options",
          statusText = engineState.debuggingSnapshot.developerOptions.toDisplayLabel(),
          tone = engineState.debuggingSnapshot.developerOptions.toDisplayTone(),
          usePill = engineState.debuggingSnapshot.developerOptions == SettingValue.ENABLED,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        StatusRow(
          title = "USB Debugging",
          statusText = engineState.debuggingSnapshot.usbDebugging.toDisplayLabel(),
          tone = engineState.debuggingSnapshot.usbDebugging.toDisplayTone(),
          usePill = engineState.debuggingSnapshot.usbDebugging == SettingValue.ENABLED,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        StatusRow(
          title = "Wireless Debugging",
          statusText = engineState.debuggingSnapshot.wirelessDebugging.toDisplayLabel(),
          tone = engineState.debuggingSnapshot.wirelessDebugging.toDisplayTone(),
          usePill = engineState.debuggingSnapshot.wirelessDebugging == SettingValue.ENABLED,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        StatusRow(
          title = "Accessibility Watchdog",
          subtitle = "${config.watchedAccessibilityServices.size} service(s) watched",
          statusText = if (config.watchdogEnabled) "Active" else "Off",
          tone = if (config.watchdogEnabled) BadgeTone.PRIMARY else BadgeTone.NEUTRAL,
          usePill = false,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .testTag("status_tile_row"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Banking Mode Tile",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium,
            )
            Text(
              text = "Quick Settings shade toggle",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          TextButton(onClick = onRequestAddTile) {
            Text(if (engineState.manualBankingMode) "Active · Add" else "Add Tile")
          }
        }
      }
    }
  }
}

@Composable
private fun ToolsFooterRow(
  onOpenDiagnostics: () -> Unit,
  onOpenHistory: () -> Unit,
  onOpenAdbSetup: () -> Unit,
) {
  SectionCard {
    Text(
      text = "Tools",
      style = MaterialTheme.typography.titleSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(bottom = 8.dp),
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      CompactToolAction(
        title = "Test Device",
        icon = Icons.Outlined.HealthAndSafety,
        onClick = onOpenDiagnostics,
        modifier = Modifier.weight(1f),
        testTag = "utility_test_device",
      )
      CompactToolAction(
        title = "History",
        icon = Icons.Outlined.History,
        onClick = onOpenHistory,
        modifier = Modifier.weight(1f),
        testTag = "utility_history",
      )
      CompactToolAction(
        title = "ADB Setup",
        icon = Icons.Outlined.Terminal,
        onClick = onOpenAdbSetup,
        modifier = Modifier.weight(1f),
        testTag = "utility_adb_setup",
      )
    }
  }
}

@Composable
private fun CompactToolAction(
  title: String,
  icon: ImageVector,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  testTag: String,
) {
  Column(
    modifier = modifier
      .testTag(testTag)
      .clip(RoundedCornerShape(10.dp))
      .clickable(onClick = onClick)
      .padding(vertical = 10.dp, horizontal = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.primary,
      modifier = Modifier.size(22.dp),
    )
    Text(
      text = title,
      style = MaterialTheme.typography.labelLarge,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

private fun SettingValue.toDisplayLabel(): String = when (this) {
  SettingValue.ENABLED -> "On"
  SettingValue.DISABLED -> "Off"
  SettingValue.UNSUPPORTED -> "Unsupported"
  SettingValue.UNKNOWN -> "Unknown"
}

private fun SettingValue.toDisplayTone(): BadgeTone = when (this) {
  SettingValue.ENABLED -> BadgeTone.WARNING
  SettingValue.DISABLED -> BadgeTone.SUCCESS
  SettingValue.UNSUPPORTED -> BadgeTone.NEUTRAL
  SettingValue.UNKNOWN -> BadgeTone.NEUTRAL
}
