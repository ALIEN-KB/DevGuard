package com.example.core

import com.example.data.model.DebuggingSetting
import com.example.data.model.HistoryEventType
import com.example.data.model.HistoryResult
import com.example.data.model.PersistedSession
import com.example.data.model.SettingValue
import com.example.data.repository.HistoryLogger

data class RestorationSummary(
  val restoredCount: Int,
  val skippedConflictCount: Int,
  val failedCount: Int,
  val messages: List<String>,
)

class RestorationManager(
  private val settingsGateway: DebuggingSettingsGateway,
  private val historyLogger: HistoryLogger,
) {
  /**
   * Restores only settings that DevGuard itself previously changed.
   * Respects conflict detection when [forceOverwrite] is false: if another actor
   * changed the setting while protected, skip blindly overwriting it.
   */
  suspend fun restoreModifiedSettings(
    session: PersistedSession,
    sourceLabel: String,
    forceOverwrite: Boolean = false,
    nowMillis: Long = System.currentTimeMillis(),
  ): RestorationSummary {
    if (session.modifiedByApp.isEmpty()) {
      return RestorationSummary(0, 0, 0, listOf("No modified settings recorded to restore"))
    }

    var restored = 0
    var skipped = 0
    var failed = 0
    val messages = mutableListOf<String>()

    for (setting in AndroidDebuggingSettingsController.RESTORE_ORDER) {
      val originalValue = session.modifiedByApp[setting] ?: continue
      val currentValue = settingsGateway.readSetting(setting)
      val expectedDisabled = session.expectedAfterDisable[setting]

      // Conflict detection: another actor re-enabled or changed the setting during the session
      if (!forceOverwrite && expectedDisabled != null && currentValue != expectedDisabled && currentValue != originalValue) {
        skipped++
        val msg = "${setting.label} changed externally (expected $expectedDisabled, found $currentValue); skipped"
        messages.add(msg)
        historyLogger.record(
          eventType = HistoryEventType.ORIGINAL_STATES_RESTORED,
          target = setting.label,
          action = "Conflict detected during restoration ($sourceLabel)",
          previousState = currentValue.name,
          newState = currentValue.name,
          result = HistoryResult.SKIPPED,
          details = msg,
          timestampMillis = nowMillis,
        )
        continue
      }

      if (currentValue == originalValue) {
        skipped++
        messages.add("${setting.label} already at original state (${originalValue.name})")
        continue
      }

      val outcome = settingsGateway.writeSetting(setting, originalValue)
      when (outcome.result) {
        HistoryResult.SUCCESS -> {
          restored++
          messages.add("${setting.label} restored to ${outcome.actualValue.name}")
          historyLogger.record(
            eventType = HistoryEventType.ORIGINAL_STATES_RESTORED,
            target = setting.label,
            action = "Restored original state ($sourceLabel)",
            previousState = outcome.previousValue.name,
            newState = outcome.actualValue.name,
            result = HistoryResult.SUCCESS,
            details = outcome.detail,
            timestampMillis = nowMillis,
          )
        }
        HistoryResult.SKIPPED -> {
          skipped++
          messages.add(outcome.detail)
        }
        HistoryResult.FAILED, HistoryResult.UNKNOWN -> {
          failed++
          messages.add("${setting.label} restore failed: ${outcome.detail}")
          historyLogger.record(
            eventType = HistoryEventType.OPERATION_FAILED,
            target = setting.label,
            action = "Failed to restore original state ($sourceLabel)",
            previousState = outcome.previousValue.name,
            newState = outcome.actualValue.name,
            result = HistoryResult.FAILED,
            details = outcome.detail,
            timestampMillis = nowMillis,
          )
        }
      }
    }

    return RestorationSummary(restored, skipped, failed, messages)
  }

  /** Helper returning which settings should be attempted given a snapshot & target set. */
  fun planDisableTargets(
    requested: Set<DebuggingSetting>,
    snapshotValues: Map<DebuggingSetting, SettingValue>,
  ): List<DebuggingSetting> {
    return AndroidDebuggingSettingsController.DISABLE_ORDER.filter { setting ->
      setting in requested && snapshotValues[setting] == SettingValue.ENABLED
    }
  }
}
