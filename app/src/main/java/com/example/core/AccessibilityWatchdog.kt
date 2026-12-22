package com.example.core

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import com.example.data.model.AccessibilityServiceItem
import com.example.data.model.HistoryResult

data class AccessibilityRestoreOutcome(
  val componentId: String,
  val wasEnabled: Boolean,
  val isNowEnabled: Boolean?,
  val result: HistoryResult,
  val detail: String,
)

interface AccessibilityGateway {
  fun discoverServices(monitoredIds: Set<String>): List<AccessibilityServiceItem>
  fun getEnabledComponentIds(): Set<String>
  fun isServiceEnabled(componentId: String): Boolean?
  fun disableService(componentId: String): AccessibilityRestoreOutcome
  fun restoreService(componentId: String): AccessibilityRestoreOutcome
  fun startObserving(onChanged: () -> Unit)
  fun stopObserving()
}

class AndroidAccessibilityWatchdog(
  private val context: Context,
  private val permissionChecker: PermissionChecker,
) : AccessibilityGateway {

  private var observer: ContentObserver? = null

  private val accessibilityManager: AccessibilityManager?
    get() = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager

  override fun discoverServices(monitoredIds: Set<String>): List<AccessibilityServiceItem> {
    val am = accessibilityManager ?: return emptyList()
    val pm = context.packageManager
    val enabledNormalized = getNormalizedEnabledSet()
    val monitoredNormalized = monitoredIds.mapNotNull { normalizeComponent(it) }.toSet()

    return try {
      am.installedAccessibilityServiceList.mapNotNull { info ->
        val serviceInfo = info.resolveInfo?.serviceInfo ?: return@mapNotNull null
        val cn = ComponentName(serviceInfo.packageName, serviceInfo.name)
        val flattened = cn.flattenToString()
        val appLabel = try {
          serviceInfo.applicationInfo.loadLabel(pm).toString()
        } catch (_: Exception) {
          serviceInfo.packageName
        }
        val serviceLabel = try {
          info.resolveInfo.loadLabel(pm).toString().ifBlank { serviceInfo.name.substringAfterLast('.') }
        } catch (_: Exception) {
          serviceInfo.name.substringAfterLast('.')
        }
        val isEnabled = enabledNormalized?.contains(cn)
        AccessibilityServiceItem(
          componentId = flattened,
          appLabel = appLabel,
          serviceLabel = serviceLabel,
          packageName = serviceInfo.packageName,
          serviceClassName = serviceInfo.name,
          isEnabled = isEnabled,
          isMonitored = monitoredNormalized.contains(cn),
        )
      }.sortedWith(compareBy({ it.appLabel.lowercase() }, { it.serviceLabel.lowercase() }))
    } catch (_: Exception) {
      emptyList()
    }
  }

  override fun getEnabledComponentIds(): Set<String> {
    return getNormalizedEnabledSet()?.map { it.flattenToString() }?.toSet() ?: emptySet()
  }

  override fun isServiceEnabled(componentId: String): Boolean? {
    val target = normalizeComponent(componentId) ?: return null
    val secureEnabled = getNormalizedEnabledSet() ?: return null
    if (secureEnabled.contains(target)) return true

    // Cross-check with AccessibilityManager active service list
    return try {
      val am = accessibilityManager ?: return false
      val active = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
      active.any { info ->
        val si = info.resolveInfo?.serviceInfo ?: return@any false
        ComponentName(si.packageName, si.name) == target
      }
    } catch (_: Exception) {
      false
    }
  }

  override fun disableService(componentId: String): AccessibilityRestoreOutcome {
    val target = normalizeComponent(componentId)
      ?: return AccessibilityRestoreOutcome(
        componentId = componentId,
        wasEnabled = false,
        isNowEnabled = null,
        result = HistoryResult.FAILED,
        detail = "Invalid accessibility component name: $componentId",
      )

    val beforeEnabled = isServiceEnabled(componentId) == true
    if (!beforeEnabled) {
      return AccessibilityRestoreOutcome(
        componentId = target.flattenToString(),
        wasEnabled = false,
        isNowEnabled = false,
        result = HistoryResult.SKIPPED,
        detail = "Service is already disabled",
      )
    }

    if (!permissionChecker.hasWriteSecureSettings()) {
      return AccessibilityRestoreOutcome(
        componentId = target.flattenToString(),
        wasEnabled = true,
        isNowEnabled = true,
        result = HistoryResult.FAILED,
        detail = "Missing WRITE_SECURE_SETTINGS authorization",
      )
    }

    return try {
      val resolver = context.contentResolver
      val rawCurrent = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
      val remaining = removeComponentPreservingOrder(rawCurrent, target)
      val mergedValue = remaining.joinToString(":")

      // Never wipe unrelated enabled services — write back the remaining list
      val wroteList = Settings.Secure.putString(
        resolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        mergedValue,
      )
      // Update ACCESSIBILITY_ENABLED to 0 only if no enabled services remain
      val wroteGlobal = if (remaining.isEmpty()) {
        Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
      } else {
        true
      }

      val verifyRaw = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
      val stillPresent = parseComponentListPreservingOrder(verifyRaw)
        .mapNotNull { normalizeComponent(it) }
        .contains(target)

      if (wroteList && wroteGlobal && !stillPresent) {
        AccessibilityRestoreOutcome(
          componentId = target.flattenToString(),
          wasEnabled = true,
          isNowEnabled = false,
          result = HistoryResult.SUCCESS,
          detail = "Paused while preserving ${remaining.size} other enabled service(s)",
        )
      } else {
        AccessibilityRestoreOutcome(
          componentId = target.flattenToString(),
          wasEnabled = true,
          isNowEnabled = stillPresent,
          result = HistoryResult.FAILED,
          detail = "OS/OEM kept ${target.flattenToShortString()} enabled (readback=$stillPresent)",
        )
      }
    } catch (e: SecurityException) {
      AccessibilityRestoreOutcome(
        componentId = target.flattenToString(),
        wasEnabled = true,
        isNowEnabled = isServiceEnabled(componentId),
        result = HistoryResult.FAILED,
        detail = "SecurityException: ${e.message ?: "restricted by OS/OEM"}",
      )
    } catch (e: Exception) {
      AccessibilityRestoreOutcome(
        componentId = target.flattenToString(),
        wasEnabled = true,
        isNowEnabled = isServiceEnabled(componentId),
        result = HistoryResult.FAILED,
        detail = "Error pausing service: ${e.message ?: e.javaClass.simpleName}",
      )
    }
  }

  override fun restoreService(componentId: String): AccessibilityRestoreOutcome {
    val target = normalizeComponent(componentId)
      ?: return AccessibilityRestoreOutcome(
        componentId = componentId,
        wasEnabled = false,
        isNowEnabled = null,
        result = HistoryResult.FAILED,
        detail = "Invalid accessibility component name: $componentId",
      )

    val beforeEnabled = isServiceEnabled(componentId) == true
    if (beforeEnabled) {
      return AccessibilityRestoreOutcome(
        componentId = target.flattenToString(),
        wasEnabled = true,
        isNowEnabled = true,
        result = HistoryResult.SKIPPED,
        detail = "Service is already enabled",
      )
    }

    if (!permissionChecker.hasWriteSecureSettings()) {
      return AccessibilityRestoreOutcome(
        componentId = target.flattenToString(),
        wasEnabled = false,
        isNowEnabled = false,
        result = HistoryResult.FAILED,
        detail = "Missing WRITE_SECURE_SETTINGS authorization",
      )
    }

    return try {
      val resolver = context.contentResolver
      val rawCurrent = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
      val preserved = parseComponentListPreservingOrder(rawCurrent)

      // Never overwrite existing unrelated enabled services — append only the requested one
      val alreadyPresent = preserved.any { normalizeComponent(it) == target }
      if (!alreadyPresent) {
        preserved.add(target.flattenToString())
      }

      val mergedValue = preserved.joinToString(":")
      val wroteList = Settings.Secure.putString(
        resolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        mergedValue,
      )
      val globalEnabled = try {
        Settings.Secure.getInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
      } catch (_: Exception) {
        0
      }
      val wroteGlobal = if (globalEnabled != 1) {
        Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
      } else {
        true
      }

      val verifyRaw = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
      val verifiedSet = parseComponentListPreservingOrder(verifyRaw)
        .mapNotNull { normalizeComponent(it) }
        .toSet()
      val isNowEnabled = verifiedSet.contains(target)

      if (wroteList && wroteGlobal && isNowEnabled) {
        AccessibilityRestoreOutcome(
          componentId = target.flattenToString(),
          wasEnabled = false,
          isNowEnabled = true,
          result = HistoryResult.SUCCESS,
          detail = "Restored while preserving ${preserved.size - 1} other enabled service(s)",
        )
      } else {
        AccessibilityRestoreOutcome(
          componentId = target.flattenToString(),
          wasEnabled = false,
          isNowEnabled = isNowEnabled,
          result = HistoryResult.FAILED,
          detail = "OS/OEM rejected or reverted enabling ${target.flattenToShortString()} (readback=$isNowEnabled)",
        )
      }
    } catch (e: SecurityException) {
      AccessibilityRestoreOutcome(
        componentId = target.flattenToString(),
        wasEnabled = false,
        isNowEnabled = isServiceEnabled(componentId),
        result = HistoryResult.FAILED,
        detail = "SecurityException: ${e.message ?: "restricted by OS/OEM"}",
      )
    } catch (e: Exception) {
      AccessibilityRestoreOutcome(
        componentId = target.flattenToString(),
        wasEnabled = false,
        isNowEnabled = isServiceEnabled(componentId),
        result = HistoryResult.FAILED,
        detail = "Error restoring service: ${e.message ?: e.javaClass.simpleName}",
      )
    }
  }

  override fun startObserving(onChanged: () -> Unit) {
    stopObserving()
    val handler = Handler(Looper.getMainLooper())
    val contentObserver = object : ContentObserver(handler) {
      override fun onChange(selfChange: Boolean, uri: Uri?) {
        onChanged()
      }
    }
    try {
      val cr = context.contentResolver
      cr.registerContentObserver(
        Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
        false,
        contentObserver,
      )
      cr.registerContentObserver(
        Settings.Secure.getUriFor(Settings.Secure.ACCESSIBILITY_ENABLED),
        false,
        contentObserver,
      )
      observer = contentObserver
    } catch (_: Exception) {
      observer = null
    }
  }

  override fun stopObserving() {
    observer?.let {
      try {
        context.contentResolver.unregisterContentObserver(it)
      } catch (_: Exception) {
        // Ignore if already unregistered
      }
    }
    observer = null
  }

  private fun getNormalizedEnabledSet(): Set<ComponentName>? {
    return try {
      val raw = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
      )
      if (raw.isNullOrBlank()) return emptySet()
      parseComponentListPreservingOrder(raw)
        .mapNotNull { normalizeComponent(it) }
        .toSet()
    } catch (_: Exception) {
      null
    }
  }

  companion object {
    fun parseComponentListPreservingOrder(raw: String?): MutableList<String> {
      if (raw.isNullOrBlank()) return mutableListOf()
      val seenNormalized = mutableSetOf<ComponentName>()
      val result = mutableListOf<String>()
      raw.split(':').forEach { token ->
        val trimmed = token.trim()
        if (trimmed.isNotEmpty()) {
          val cn = normalizeComponent(trimmed)
          if (cn != null) {
            if (seenNormalized.add(cn)) {
              result.add(trimmed)
            }
          } else {
            result.add(trimmed)
          }
        }
      }
      return result
    }

    fun removeComponentPreservingOrder(raw: String?, target: ComponentName): MutableList<String> {
      return parseComponentListPreservingOrder(raw)
        .filter { normalizeComponent(it) != target }
        .toMutableList()
    }

    fun normalizeComponent(raw: String): ComponentName? {
      return ComponentName.unflattenFromString(raw.trim())
    }
  }
}
