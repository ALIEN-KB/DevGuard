package com.example.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Detects Xiaomi / HyperOS / MIUI devices and provides safe, fallback-protected
 * intents for OEM-specific permissions (Background autostart, Battery saver, App info).
 */
object OemHelper {

  fun isXiaomiFamily(
    manufacturer: String = Build.MANUFACTURER ?: "",
    brand: String = Build.BRAND ?: "",
  ): Boolean {
    val m = manufacturer.lowercase()
    val b = brand.lowercase()
    val combined = "$m $b"
    if (combined.contains("xiaomi") || combined.contains("redmi") || combined.contains("poco")) {
      return true
    }
    return !getSystemProperty("ro.miui.ui.version.name").isNullOrBlank() ||
      !getSystemProperty("ro.mi.os.version.name").isNullOrBlank()
  }

  fun osLabel(): String {
    val hyperOs = getSystemProperty("ro.mi.os.version.name")
    if (!hyperOs.isNullOrBlank()) return "HyperOS $hyperOs"
    val miui = getSystemProperty("ro.miui.ui.version.name")
    if (!miui.isNullOrBlank()) return "MIUI $miui"
    return "${Build.MANUFACTURER} ${Build.MODEL}"
  }

  fun openMiuiAutostartSettings(context: Context): Boolean {
    val candidates = listOf(
      Intent().apply {
        component = ComponentName(
          "com.miui.securitycenter",
          "com.miui.permcenter.autostart.AutoStartManagementActivity",
        )
      },
      Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT),
    )
    for (intent in candidates) {
      intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      try {
        context.startActivity(intent)
        return true
      } catch (_: Exception) {
        // Try next candidate
      }
    }
    return openAppInfoSettings(context)
  }

  fun openBatterySaverSettings(context: Context): Boolean {
    val miuiIntent = Intent().apply {
      component = ComponentName(
        "com.miui.powerkeeper",
        "com.miui.powerkeeper.ui.HiddenAppsConfigActivity",
      )
      putExtra("package_name", context.packageName)
      putExtra("package_label", "DevGuard")
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
      context.startActivity(miuiIntent)
      return true
    } catch (_: Exception) {
      // Fallback to standard App Info screen where Battery Saver lives
    }
    return openAppInfoSettings(context)
  }

  fun openAppInfoSettings(context: Context): Boolean {
    return try {
      context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
          data = Uri.fromParts("package", context.packageName, null)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        },
      )
      true
    } catch (_: Exception) {
      false
    }
  }

  fun openDeveloperOptions(context: Context): Boolean {
    return try {
      context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        },
      )
      true
    } catch (_: Exception) {
      false
    }
  }

  private fun getSystemProperty(key: String): String? {
    return try {
      val cls = Class.forName("android.os.SystemProperties")
      val method = cls.getMethod("get", String::class.java, String::class.java)
      (method.invoke(null, key, "") as? String)?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
      null
    }
  }
}
