package com.example.core

import android.content.ContentResolver
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.example.data.model.DebuggingSetting
import com.example.data.model.DebuggingSnapshot
import com.example.data.model.HistoryResult
import com.example.data.model.SettingValue
import com.example.data.model.SettingWriteOutcome

interface DebuggingSettingsGateway {
  fun isSupported(setting: DebuggingSetting): Boolean
  fun readSetting(setting: DebuggingSetting): SettingValue
  fun readSnapshot(nowMillis: Long = System.currentTimeMillis()): DebuggingSnapshot
  fun writeSetting(setting: DebuggingSetting, target: SettingValue): SettingWriteOutcome
}

class AndroidDebuggingSettingsController(
  private val context: Context,
  private val permissionChecker: PermissionChecker,
) : DebuggingSettingsGateway {

  private val resolver: ContentResolver
    get() = context.contentResolver

  override fun isSupported(setting: DebuggingSetting): Boolean {
    return when (setting) {
      DebuggingSetting.DEVELOPER_OPTIONS -> true
      DebuggingSetting.USB_DEBUGGING -> true
      DebuggingSetting.WIRELESS_DEBUGGING -> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
          false
        } else {
          // Verify the key actually exists on this device/ROM or can be read cleanly
          try {
            Settings.Global.getString(resolver, setting.key) != null
          } catch (_: Exception) {
            false
          }
        }
      }
    }
  }

  override fun readSetting(setting: DebuggingSetting): SettingValue {
    if (setting == DebuggingSetting.WIRELESS_DEBUGGING && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
      return SettingValue.UNSUPPORTED
    }
    return try {
      val raw = Settings.Global.getString(resolver, setting.key)
      when {
        raw == null && setting == DebuggingSetting.WIRELESS_DEBUGGING -> SettingValue.UNSUPPORTED
        raw == null -> SettingValue.UNKNOWN
        raw.toIntOrNull() == 1 -> SettingValue.ENABLED
        raw.toIntOrNull() == 0 -> SettingValue.DISABLED
        else -> SettingValue.UNKNOWN
      }
    } catch (_: SecurityException) {
      SettingValue.UNKNOWN
    } catch (_: Exception) {
      SettingValue.UNKNOWN
    }
  }

  override fun readSnapshot(nowMillis: Long): DebuggingSnapshot {
    return DebuggingSnapshot(
      developerOptions = readSetting(DebuggingSetting.DEVELOPER_OPTIONS),
      usbDebugging = readSetting(DebuggingSetting.USB_DEBUGGING),
      wirelessDebugging = readSetting(DebuggingSetting.WIRELESS_DEBUGGING),
      capturedAtMillis = nowMillis,
    )
  }

  override fun writeSetting(setting: DebuggingSetting, target: SettingValue): SettingWriteOutcome {
    val previous = readSetting(setting)
    if (target != SettingValue.ENABLED && target != SettingValue.DISABLED) {
      return SettingWriteOutcome(
        setting = setting,
        previousValue = previous,
        requestedValue = target,
        actualValue = previous,
        result = HistoryResult.SKIPPED,
        detail = "Target value $target is not writable",
      )
    }
    if (!isSupported(setting)) {
      return SettingWriteOutcome(
        setting = setting,
        previousValue = previous,
        requestedValue = target,
        actualValue = SettingValue.UNSUPPORTED,
        result = HistoryResult.SKIPPED,
        detail = if (setting == DebuggingSetting.WIRELESS_DEBUGGING && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
          "Wireless Debugging requires Android 11 (API 30) or higher"
        } else {
          "${setting.label} (${setting.key}) is not exposed on this device"
        },
      )
    }
    if (!permissionChecker.hasWriteSecureSettings()) {
      return SettingWriteOutcome(
        setting = setting,
        previousValue = previous,
        requestedValue = target,
        actualValue = previous,
        result = HistoryResult.FAILED,
        detail = "Missing WRITE_SECURE_SETTINGS authorization",
      )
    }
    if (previous == target) {
      return SettingWriteOutcome(
        setting = setting,
        previousValue = previous,
        requestedValue = target,
        actualValue = previous,
        result = HistoryResult.SKIPPED,
        detail = "${setting.label} is already ${target.name}",
      )
    }

    val intValue = if (target == SettingValue.ENABLED) 1 else 0
    return try {
      val wrote = Settings.Global.putInt(resolver, setting.key, intValue)
      val readBack = readSetting(setting)
      when {
        !wrote -> SettingWriteOutcome(
          setting = setting,
          previousValue = previous,
          requestedValue = target,
          actualValue = readBack,
          result = HistoryResult.FAILED,
          detail = "Settings.Global.putInt returned false for ${setting.key}",
        )
        readBack == target -> SettingWriteOutcome(
          setting = setting,
          previousValue = previous,
          requestedValue = target,
          actualValue = readBack,
          result = HistoryResult.SUCCESS,
          detail = "Verified ${setting.key} = $intValue",
        )
        else -> SettingWriteOutcome(
          setting = setting,
          previousValue = previous,
          requestedValue = target,
          actualValue = readBack,
          result = HistoryResult.FAILED,
          detail = "Readback mismatch for ${setting.key}: expected $target, got $readBack",
        )
      }
    } catch (e: SecurityException) {
      SettingWriteOutcome(
        setting = setting,
        previousValue = previous,
        requestedValue = target,
        actualValue = readSetting(setting),
        result = HistoryResult.FAILED,
        detail = "SecurityException writing ${setting.key}: ${e.message ?: "restricted by OS/OEM"}",
      )
    } catch (e: Exception) {
      SettingWriteOutcome(
        setting = setting,
        previousValue = previous,
        requestedValue = target,
        actualValue = readSetting(setting),
        result = HistoryResult.FAILED,
        detail = "Error writing ${setting.key}: ${e.message ?: e.javaClass.simpleName}",
      )
    }
  }

  companion object {
    /** Disable leaf debugging toggles before master Developer Options toggle. */
    val DISABLE_ORDER = listOf(
      DebuggingSetting.WIRELESS_DEBUGGING,
      DebuggingSetting.USB_DEBUGGING,
      DebuggingSetting.DEVELOPER_OPTIONS,
    )

    /** Restore master Developer Options toggle before leaf debugging toggles. */
    val RESTORE_ORDER = listOf(
      DebuggingSetting.DEVELOPER_OPTIONS,
      DebuggingSetting.USB_DEBUGGING,
      DebuggingSetting.WIRELESS_DEBUGGING,
    )
  }
}
