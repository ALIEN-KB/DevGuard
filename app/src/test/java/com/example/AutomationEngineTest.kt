package com.example

import com.example.core.AccessibilityGateway
import com.example.core.AccessibilityRestoreOutcome
import com.example.core.AutomationEngine
import com.example.core.DebuggingSettingsGateway
import com.example.core.PermissionChecker
import com.example.core.RestorationManager
import com.example.data.db.HistoryEntity
import com.example.data.model.AccessibilityServiceItem
import com.example.data.model.AppConfig
import com.example.data.model.DebuggingSetting
import com.example.data.model.DebuggingSnapshot
import com.example.data.model.EnginePhase
import com.example.data.model.HistoryEventType
import com.example.data.model.HistoryResult
import com.example.data.model.PersistedSession
import com.example.data.model.ProtectedAppConfig
import com.example.data.model.SettingValue
import com.example.data.model.SettingWriteOutcome
import com.example.data.repository.HistoryLogger
import com.example.data.repository.StateStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AutomationEngineTest {

  private class FakePermissionChecker(
    var writeSecure: Boolean = true,
    var usage: Boolean = true,
    var notifications: Boolean = true,
  ) : PermissionChecker {
    override fun hasWriteSecureSettings(): Boolean = writeSecure
    override fun hasUsageAccess(): Boolean = usage
    override fun hasNotificationPermission(): Boolean = notifications
    override fun adbGrantCommand(): String =
      "adb shell pm grant com.aistudio.devguard.qktvmr android.permission.WRITE_SECURE_SETTINGS"
  }

  private class FakeSettingsGateway(
    val values: MutableMap<DebuggingSetting, SettingValue> = mutableMapOf(
      DebuggingSetting.DEVELOPER_OPTIONS to SettingValue.ENABLED,
      DebuggingSetting.USB_DEBUGGING to SettingValue.ENABLED,
      DebuggingSetting.WIRELESS_DEBUGGING to SettingValue.ENABLED,
    ),
    val unsupported: MutableSet<DebuggingSetting> = mutableSetOf(),
    val failWrites: MutableSet<DebuggingSetting> = mutableSetOf(),
  ) : DebuggingSettingsGateway {
    var writeCount = 0

    override fun isSupported(setting: DebuggingSetting): Boolean = setting !in unsupported

    override fun readSetting(setting: DebuggingSetting): SettingValue =
      if (setting in unsupported) SettingValue.UNSUPPORTED else values[setting] ?: SettingValue.UNKNOWN

    override fun readSnapshot(nowMillis: Long): DebuggingSnapshot = DebuggingSnapshot(
      developerOptions = readSetting(DebuggingSetting.DEVELOPER_OPTIONS),
      usbDebugging = readSetting(DebuggingSetting.USB_DEBUGGING),
      wirelessDebugging = readSetting(DebuggingSetting.WIRELESS_DEBUGGING),
      capturedAtMillis = nowMillis,
    )

    override fun writeSetting(setting: DebuggingSetting, target: SettingValue): SettingWriteOutcome {
      writeCount++
      val prev = readSetting(setting)
      if (setting in unsupported) {
        return SettingWriteOutcome(setting, prev, target, SettingValue.UNSUPPORTED, HistoryResult.SKIPPED, "Unsupported")
      }
      if (setting in failWrites) {
        return SettingWriteOutcome(setting, prev, target, prev, HistoryResult.FAILED, "OEM blocked write")
      }
      values[setting] = target
      return SettingWriteOutcome(setting, prev, target, target, HistoryResult.SUCCESS, "OK")
    }
  }

  private class FakeAccessibilityGateway(
    val enabledServices: MutableSet<String> = mutableSetOf("com.other/.KeepMe"),
    val allServices: MutableList<String> = mutableListOf("com.other/.KeepMe", "com.target/.WatchMe"),
  ) : AccessibilityGateway {
    override fun discoverServices(monitoredIds: Set<String>): List<AccessibilityServiceItem> =
      allServices.map { id ->
        AccessibilityServiceItem(
          componentId = id,
          appLabel = id.substringBefore('/'),
          serviceLabel = id.substringAfter('/'),
          packageName = id.substringBefore('/'),
          serviceClassName = id.substringAfter('/'),
          isEnabled = id in enabledServices,
          isMonitored = id in monitoredIds,
        )
      }

    override fun getEnabledComponentIds(): Set<String> = enabledServices.toSet()
    override fun isServiceEnabled(componentId: String): Boolean = componentId in enabledServices

    override fun disableService(componentId: String): AccessibilityRestoreOutcome {
      val wasOn = enabledServices.remove(componentId)
      return AccessibilityRestoreOutcome(
        componentId = componentId,
        wasEnabled = wasOn,
        isNowEnabled = false,
        result = if (wasOn) HistoryResult.SUCCESS else HistoryResult.SKIPPED,
        detail = "Paused preserving others: ${enabledServices.size}",
      )
    }

    override fun restoreService(componentId: String): AccessibilityRestoreOutcome {
      enabledServices.add(componentId)
      return AccessibilityRestoreOutcome(
        componentId = componentId,
        wasEnabled = false,
        isNowEnabled = true,
        result = HistoryResult.SUCCESS,
        detail = "Restored preserving others: ${enabledServices.size - 1}",
      )
    }

    override fun startObserving(onChanged: () -> Unit) = Unit
    override fun stopObserving() = Unit
  }

  private class FakeStateStore(
    initialConfig: AppConfig = AppConfig(),
    initialSession: PersistedSession = PersistedSession(),
  ) : StateStore {
    val cfgFlow = MutableStateFlow(initialConfig)
    val sessFlow = MutableStateFlow(initialSession)
    override val configFlow: Flow<AppConfig> = cfgFlow
    override val sessionFlow: Flow<PersistedSession> = sessFlow
    override suspend fun getConfig(): AppConfig = cfgFlow.value
    override suspend fun updateConfig(transform: (AppConfig) -> AppConfig): AppConfig {
      val updated = transform(cfgFlow.value)
      cfgFlow.value = updated
      return updated
    }
    override suspend fun getSession(): PersistedSession = sessFlow.value
    override suspend fun saveSession(session: PersistedSession) { sessFlow.value = session }
    override suspend fun clearSession() { sessFlow.value = PersistedSession() }
    override suspend fun verifyPersistenceRoundTrip(): Boolean = true
  }

  private class FakeHistoryLogger : HistoryLogger {
    val entries = mutableListOf<HistoryEntity>()
    private val flow = MutableStateFlow<List<HistoryEntity>>(emptyList())
    private var nextId = 1L

    override fun observeHistory(): Flow<List<HistoryEntity>> = flow

    override suspend fun record(
      eventType: HistoryEventType,
      target: String,
      action: String,
      previousState: String?,
      newState: String?,
      result: HistoryResult,
      details: String?,
      timestampMillis: Long,
    ) {
      entries.add(
        0,
        HistoryEntity(
          id = nextId++,
          timestampMillis = timestampMillis,
          eventType = eventType.name,
          eventName = eventType.displayName,
          target = target,
          action = action,
          previousState = previousState,
          newState = newState,
          result = result.name,
          details = details,
        ),
      )
      flow.value = entries.toList()
    }

    override suspend fun clearAll() {
      entries.clear()
      flow.value = emptyList()
    }

    override suspend fun count(): Int = entries.size
  }

  private fun TestScope.buildFixture(
    config: AppConfig = defaultConfig(),
    session: PersistedSession = PersistedSession(),
    permissions: FakePermissionChecker = FakePermissionChecker(),
    settings: FakeSettingsGateway = FakeSettingsGateway(),
    accessibility: FakeAccessibilityGateway = FakeAccessibilityGateway(),
    history: FakeHistoryLogger = FakeHistoryLogger(),
    tileEvents: MutableList<Boolean> = mutableListOf(),
    isXiaomi: Boolean = false,
  ): Triple<AutomationEngine, FakeSettingsGateway, FakeHistoryLogger> {
    val store = FakeStateStore(config, session)
    val restoration = RestorationManager(settings, history)
    val engine = AutomationEngine(
      scope = backgroundScope,
      stateStore = store,
      historyLogger = history,
      permissionChecker = permissions,
      settingsGateway = settings,
      accessibilityGateway = accessibility,
      restorationManager = restoration,
      clockMillis = { testScheduler.currentTime },
      isXiaomiDevice = { isXiaomi },
      onTileStateChanged = { tileEvents.add(it) },
    )
    return Triple(engine, settings, history)
  }

  private fun defaultConfig(
    activationDelay: Int = 5,
    restorationDelay: Int = 10,
    watchdogEnabled: Boolean = false,
  ) = AppConfig(
    masterAutomationEnabled = true,
    activationDelaySeconds = activationDelay,
    restorationDelaySeconds = restorationDelay,
    watchdogEnabled = watchdogEnabled,
    protectedApps = mapOf(
      "com.bank.one" to ProtectedAppConfig("com.bank.one", "Bank One"),
      "com.bank.two" to ProtectedAppConfig("com.bank.two", "Bank Two"),
    ),
    watchedAccessibilityServices = setOf("com.target/.WatchMe"),
  )

  @Test
  fun `protected app opens and activates after 5s countdown`() = runTest {
    val (engine, settings, history) = buildFixture()
    engine.initialize()

    engine.onForegroundPackageChanged("com.bank.one")
    runCurrent()
    assertEquals(EnginePhase.ACTIVATION_COUNTDOWN, engine.engineState.value.phase)
    assertEquals(SettingValue.ENABLED, settings.readSetting(DebuggingSetting.USB_DEBUGGING))

    advanceTimeBy(4_000L)
    runCurrent()
    assertEquals(EnginePhase.ACTIVATION_COUNTDOWN, engine.engineState.value.phase)

    advanceTimeBy(1_500L)
    runCurrent()
    assertEquals(EnginePhase.PROTECTED, engine.engineState.value.phase)
    assertEquals(SettingValue.DISABLED, settings.readSetting(DebuggingSetting.DEVELOPER_OPTIONS))
    assertEquals(SettingValue.DISABLED, settings.readSetting(DebuggingSetting.USB_DEBUGGING))
    assertEquals(SettingValue.DISABLED, settings.readSetting(DebuggingSetting.WIRELESS_DEBUGGING))
    assertTrue(history.entries.any { it.eventType == HistoryEventType.ORIGINAL_STATES_CAPTURED.name })
    assertTrue(history.entries.any { it.eventType == HistoryEventType.MODIFICATION_VERIFIED.name })
  }

  @Test
  fun `exiting during activation countdown cancels protection`() = runTest {
    val (engine, settings, history) = buildFixture()
    engine.initialize()

    engine.onForegroundPackageChanged("com.bank.one")
    advanceTimeBy(2_000L)
    runCurrent()
    engine.onForegroundPackageChanged("com.android.launcher")
    advanceTimeBy(10_000L)
    runCurrent()

    assertEquals(EnginePhase.MONITORING, engine.engineState.value.phase)
    assertEquals(SettingValue.ENABLED, settings.readSetting(DebuggingSetting.USB_DEBUGGING))
    assertTrue(history.entries.any { it.eventType == HistoryEventType.ACTIVATION_COUNTDOWN_CANCELLED.name })
  }

  @Test
  fun `switching between protected apps does not restore settings`() = runTest {
    val (engine, settings, _) = buildFixture(defaultConfig(activationDelay = 0, restorationDelay = 5))
    engine.initialize()

    engine.onForegroundPackageChanged("com.bank.one")
    runCurrent()
    val writesAfterFirst = settings.writeCount
    assertEquals(EnginePhase.PROTECTED, engine.engineState.value.phase)

    engine.onForegroundPackageChanged("com.bank.two")
    advanceTimeBy(15_000L)
    runCurrent()

    assertEquals(EnginePhase.PROTECTED, engine.engineState.value.phase)
    assertEquals("com.bank.two", engine.engineState.value.activeProtectedPackage)
    assertEquals(writesAfterFirst, settings.writeCount)
    assertEquals(SettingValue.DISABLED, settings.readSetting(DebuggingSetting.USB_DEBUGGING))
  }

  @Test
  fun `brief recents or shade transition cancelled when returning to protected app`() = runTest {
    val (engine, settings, history) = buildFixture(defaultConfig(activationDelay = 0, restorationDelay = 10))
    engine.initialize()

    engine.onForegroundPackageChanged("com.bank.one")
    runCurrent()
    engine.onForegroundPackageChanged("com.android.systemui")
    advanceTimeBy(4_000L)
    runCurrent()
    assertEquals(EnginePhase.RESTORATION_COUNTDOWN, engine.engineState.value.phase)
    assertEquals(SettingValue.DISABLED, settings.readSetting(DebuggingSetting.USB_DEBUGGING))

    engine.onForegroundPackageChanged("com.bank.one")
    advanceTimeBy(15_000L)
    runCurrent()

    assertEquals(EnginePhase.PROTECTED, engine.engineState.value.phase)
    assertEquals(SettingValue.DISABLED, settings.readSetting(DebuggingSetting.USB_DEBUGGING))
    assertTrue(history.entries.any { it.eventType == HistoryEventType.RESTORATION_COUNTDOWN_CANCELLED.name })
  }

  @Test
  fun `incoming call defers restoration countdown`() = runTest {
    val (engine, settings, _) = buildFixture(defaultConfig(activationDelay = 0, restorationDelay = 5))
    engine.initialize()

    engine.onForegroundPackageChanged("com.bank.one")
    runCurrent()
    engine.onCallStateChanged(true)
    engine.onForegroundPackageChanged("com.android.dialer", isInCall = true)
    advanceTimeBy(20_000L)
    runCurrent()

    assertEquals(EnginePhase.PROTECTED, engine.engineState.value.phase)
    assertEquals(SettingValue.DISABLED, settings.readSetting(DebuggingSetting.USB_DEBUGGING))
  }

  @Test
  fun `screen lock pauses countdown without toggling settings`() = runTest {
    val (engine, settings, _) = buildFixture(defaultConfig(activationDelay = 5, restorationDelay = 5))
    engine.initialize()

    engine.onForegroundPackageChanged("com.bank.one")
    advanceTimeBy(2_000L)
    engine.onScreenStateChanged(isLocked = true)
    advanceTimeBy(10_000L)
    runCurrent()

    assertEquals(SettingValue.ENABLED, settings.readSetting(DebuggingSetting.USB_DEBUGGING))
  }

  @Test
  fun `manual banking mode overlaps with automatic protection and never restores early`() = runTest {
    val tileEvents = mutableListOf<Boolean>()
    val (engine, settings, _) = buildFixture(
      config = defaultConfig(activationDelay = 0, restorationDelay = 5),
      tileEvents = tileEvents,
    )
    engine.initialize()

    // Activate manual Banking Mode
    assertTrue(engine.toggleManualBankingMode())
    assertEquals(SettingValue.DISABLED, settings.readSetting(DebuggingSetting.USB_DEBUGGING))
    assertTrue(tileEvents.last())

    // Open protected app while manual mode is active
    engine.onForegroundPackageChanged("com.bank.one")
    runCurrent()
    assertEquals(2, engine.engineState.value.activeTriggerCount)

    // Turn OFF manual Banking Mode while protected app remains open -> MUST stay disabled!
    assertFalse(engine.toggleManualBankingMode())
    assertFalse(tileEvents.last())
    assertEquals(SettingValue.DISABLED, settings.readSetting(DebuggingSetting.USB_DEBUGGING))
    assertEquals(EnginePhase.PROTECTED, engine.engineState.value.phase)

    // Exit protected app and wait for restoration countdown -> NOW restores!
    engine.onForegroundPackageChanged("com.android.launcher")
    advanceTimeBy(6_000L)
    runCurrent()
    assertEquals(SettingValue.ENABLED, settings.readSetting(DebuggingSetting.USB_DEBUGGING))
  }

  @Test
  fun `closing protected app while manual banking mode active keeps protection on`() = runTest {
    val (engine, settings, _) = buildFixture(defaultConfig(activationDelay = 0, restorationDelay = 2))
    engine.initialize()

    engine.onForegroundPackageChanged("com.bank.one")
    engine.toggleManualBankingMode()
    engine.onForegroundPackageChanged("com.android.launcher")
    advanceTimeBy(10_000L)
    runCurrent()

    assertEquals(EnginePhase.PROTECTED, engine.engineState.value.phase)
    assertEquals(SettingValue.DISABLED, settings.readSetting(DebuggingSetting.USB_DEBUGGING))
  }

  @Test
  fun `restoration never enables settings that were originally disabled`() = runTest {
    val settings = FakeSettingsGateway(
      values = mutableMapOf(
        DebuggingSetting.DEVELOPER_OPTIONS to SettingValue.ENABLED,
        DebuggingSetting.USB_DEBUGGING to SettingValue.DISABLED,
        DebuggingSetting.WIRELESS_DEBUGGING to SettingValue.DISABLED,
      ),
    )
    val (engine, _, _) = buildFixture(
      config = defaultConfig(activationDelay = 0, restorationDelay = 0),
      settings = settings,
    )
    engine.initialize()

    engine.onForegroundPackageChanged("com.bank.one")
    runCurrent()
    assertEquals(SettingValue.DISABLED, settings.readSetting(DebuggingSetting.DEVELOPER_OPTIONS))

    engine.onForegroundPackageChanged("com.android.launcher")
    runCurrent()
    assertEquals(SettingValue.ENABLED, settings.readSetting(DebuggingSetting.DEVELOPER_OPTIONS))
    assertEquals(SettingValue.DISABLED, settings.readSetting(DebuggingSetting.USB_DEBUGGING))
    assertEquals(SettingValue.DISABLED, settings.readSetting(DebuggingSetting.WIRELESS_DEBUGGING))
  }

  @Test
  fun `accessibility watchdog restores only selected service and preserves others`() = runTest {
    val a11y = FakeAccessibilityGateway(
      enabledServices = mutableSetOf("com.other/.KeepMe"),
    )
    val (engine, _, history) = buildFixture(
      config = defaultConfig(watchdogEnabled = true),
      accessibility = a11y,
    )
    engine.initialize()

    engine.checkAccessibilityWatchdog(explicitCheck = false)
    assertTrue("com.other/.KeepMe" in a11y.enabledServices)
    assertTrue("com.target/.WatchMe" in a11y.enabledServices)
    assertTrue(history.entries.any { it.eventType == HistoryEventType.ACCESSIBILITY_SERVICE_RESTORED.name })
  }

  @Test
  fun `orphaned modified settings are recovered safely after process restart`() = runTest {
    val settings = FakeSettingsGateway(
      values = mutableMapOf(
        DebuggingSetting.DEVELOPER_OPTIONS to SettingValue.DISABLED,
        DebuggingSetting.USB_DEBUGGING to SettingValue.DISABLED,
        DebuggingSetting.WIRELESS_DEBUGGING to SettingValue.DISABLED,
      ),
    )
    val orphanSession = PersistedSession(
      sessionActive = true,
      manualTriggerActive = false,
      activeAutoPackage = null,
      modifiedByApp = mapOf(
        DebuggingSetting.DEVELOPER_OPTIONS to SettingValue.ENABLED,
        DebuggingSetting.USB_DEBUGGING to SettingValue.ENABLED,
      ),
      expectedAfterDisable = mapOf(
        DebuggingSetting.DEVELOPER_OPTIONS to SettingValue.DISABLED,
        DebuggingSetting.USB_DEBUGGING to SettingValue.DISABLED,
      ),
    )
    val (engine, _, history) = buildFixture(session = orphanSession, settings = settings)
    engine.initialize()

    assertEquals(SettingValue.ENABLED, settings.readSetting(DebuggingSetting.DEVELOPER_OPTIONS))
    assertEquals(SettingValue.ENABLED, settings.readSetting(DebuggingSetting.USB_DEBUGGING))
    assertEquals(SettingValue.DISABLED, settings.readSetting(DebuggingSetting.WIRELESS_DEBUGGING))
    assertTrue(history.entries.any { it.eventType == HistoryEventType.RECOVERY_ACTION.name })
  }

  @Test
  fun `missing permission, unsupported setting, and failed writes report honestly in history`() = runTest {
    // Missing permission
    val (noPermEngine, noPermSettings, noPermHistory) = buildFixture(
      config = defaultConfig(activationDelay = 0),
      permissions = FakePermissionChecker(writeSecure = false),
    )
    noPermEngine.initialize()
    noPermEngine.toggleManualBankingMode()
    assertEquals(SettingValue.ENABLED, noPermSettings.readSetting(DebuggingSetting.USB_DEBUGGING))
    assertTrue(noPermHistory.entries.any { it.eventType == HistoryEventType.PERMISSION_MISSING.name })

    // Unsupported Wireless Debugging + failed USB Debugging write
    val partialSettings = FakeSettingsGateway(
      unsupported = mutableSetOf(DebuggingSetting.WIRELESS_DEBUGGING),
      failWrites = mutableSetOf(DebuggingSetting.USB_DEBUGGING),
    )
    val (partialEngine, _, partialHistory) = buildFixture(
      config = defaultConfig(activationDelay = 0),
      settings = partialSettings,
    )
    partialEngine.initialize()
    partialEngine.toggleManualBankingMode()
    assertEquals(SettingValue.DISABLED, partialSettings.readSetting(DebuggingSetting.DEVELOPER_OPTIONS))
    assertEquals(SettingValue.ENABLED, partialSettings.readSetting(DebuggingSetting.USB_DEBUGGING))
    assertTrue(partialHistory.entries.any { it.eventType == HistoryEventType.UNSUPPORTED_SETTING.name })
    assertTrue(partialHistory.entries.any { it.eventType == HistoryEventType.OPERATION_FAILED.name })
  }

  @Test
  fun `emergency restore all restores settings and clears triggers`() = runTest {
    val tileEvents = mutableListOf<Boolean>()
    val (engine, settings, _) = buildFixture(tileEvents = tileEvents)
    engine.initialize()

    engine.toggleManualBankingMode()
    assertEquals(SettingValue.DISABLED, settings.readSetting(DebuggingSetting.USB_DEBUGGING))

    val summary = engine.emergencyRestoreAll()
    assertEquals(3, summary.restoredCount)
    assertEquals(0, summary.failedCount)
    assertEquals(SettingValue.ENABLED, settings.readSetting(DebuggingSetting.DEVELOPER_OPTIONS))
    assertEquals(SettingValue.ENABLED, settings.readSetting(DebuggingSetting.USB_DEBUGGING))
    assertEquals(SettingValue.ENABLED, settings.readSetting(DebuggingSetting.WIRELESS_DEBUGGING))
    assertFalse(engine.engineState.value.manualBankingMode)
    assertFalse(tileEvents.last())
  }

  @Test
  fun `safe launch disables debugging and pauses watched accessibility before ready, suppressing watchdog`() = runTest {
    val a11y = FakeAccessibilityGateway(
      enabledServices = mutableSetOf("com.other/.KeepMe", "com.target/.WatchMe"),
    )
    val (engine, settings, history) = buildFixture(
      config = defaultConfig(activationDelay = 5, restorationDelay = 5, watchdogEnabled = true),
      accessibility = a11y,
    )
    engine.initialize()

    val result = engine.prepareSafeLaunch("com.bank.one")
    assertTrue(result is com.example.data.model.SafeLaunchResult.Ready)
    val ready = result as com.example.data.model.SafeLaunchResult.Ready
    assertEquals(3, ready.disabledSettingsCount)
    assertEquals(1, ready.pausedAccessibilityCount)

    // Watched service is paused, unrelated service stays enabled, debugging is OFF
    assertFalse("com.target/.WatchMe" in a11y.enabledServices)
    assertTrue("com.other/.KeepMe" in a11y.enabledServices)
    assertEquals(SettingValue.DISABLED, settings.readSetting(DebuggingSetting.USB_DEBUGGING))
    assertTrue(engine.engineState.value.isWatchdogSuspendedForProtection)

    // Watchdog MUST NOT re-enable the paused service while protected
    engine.checkAccessibilityWatchdog(explicitCheck = false)
    assertFalse("com.target/.WatchMe" in a11y.enabledServices)

    // Exiting bank app restores both debugging AND the paused accessibility service
    engine.onForegroundPackageChanged("com.android.launcher")
    advanceTimeBy(6_000L)
    runCurrent()
    assertTrue("com.target/.WatchMe" in a11y.enabledServices)
    assertTrue("com.other/.KeepMe" in a11y.enabledServices)
    assertEquals(SettingValue.ENABLED, settings.readSetting(DebuggingSetting.USB_DEBUGGING))
    assertFalse(engine.engineState.value.isWatchdogSuspendedForProtection)
    assertTrue(history.entries.any { it.eventType == HistoryEventType.SAFE_LAUNCH_SUCCEEDED.name })
    assertTrue(history.entries.any { it.eventType == HistoryEventType.ACCESSIBILITY_SERVICE_PAUSED.name })
  }

  @Test
  fun `safe launch blocks with hyperos hint when write fails`() = runTest {
    val settings = FakeSettingsGateway(
      failWrites = mutableSetOf(DebuggingSetting.USB_DEBUGGING),
    )
    val (engine, _, history) = buildFixture(
      config = defaultConfig(activationDelay = 0, restorationDelay = 5),
      settings = settings,
      isXiaomi = true,
    )
    engine.initialize()

    val result = engine.prepareSafeLaunch("com.bank.one")
    assertTrue(result is com.example.data.model.SafeLaunchResult.Blocked)
    val blocked = result as com.example.data.model.SafeLaunchResult.Blocked
    assertTrue(blocked.blockers.any { it.label == "USB Debugging" })
    assertTrue(blocked.hint.contains("HyperOS", ignoreCase = true))
    assertTrue(history.entries.any { it.eventType == HistoryEventType.SAFE_LAUNCH_BLOCKED.name })
  }

  @Test
  fun `emergency restore all restores paused accessibility services and never enables originally disabled`() = runTest {
    val a11y = FakeAccessibilityGateway(
      enabledServices = mutableSetOf("com.other/.KeepMe", "com.target/.WatchMe"),
    )
    val config = defaultConfig(watchdogEnabled = true).copy(
      watchedAccessibilityServices = setOf("com.target/.WatchMe", "com.target/.AlreadyOff"),
    )
    val (engine, _, _) = buildFixture(config = config, accessibility = a11y)
    engine.initialize()

    engine.toggleManualBankingMode()
    assertFalse("com.target/.WatchMe" in a11y.enabledServices)
    assertFalse("com.target/.AlreadyOff" in a11y.enabledServices)

    engine.emergencyRestoreAll()
    assertTrue("com.target/.WatchMe" in a11y.enabledServices)
    assertTrue("com.other/.KeepMe" in a11y.enabledServices)
    assertFalse("com.target/.AlreadyOff" in a11y.enabledServices)
  }
}
