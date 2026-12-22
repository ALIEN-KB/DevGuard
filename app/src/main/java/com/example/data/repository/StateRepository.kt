package com.example.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppConfig
import com.example.data.model.DebuggingSetting
import com.example.data.model.DebuggingSnapshot
import com.example.data.model.PersistedSession
import com.example.data.model.ProtectedAppConfig
import com.example.data.model.SettingValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.devGuardDataStore: DataStore<Preferences> by preferencesDataStore(
  name = "devguard_prefs",
)

interface StateStore {
  val configFlow: Flow<AppConfig>
  val sessionFlow: Flow<PersistedSession>
  suspend fun getConfig(): AppConfig
  suspend fun updateConfig(transform: (AppConfig) -> AppConfig): AppConfig
  suspend fun getSession(): PersistedSession
  suspend fun saveSession(session: PersistedSession)
  suspend fun clearSession()
  suspend fun verifyPersistenceRoundTrip(): Boolean
}

class StateRepository(context: Context) : StateStore {
  private val dataStore = context.applicationContext.devGuardDataStore

  override val configFlow: Flow<AppConfig> = dataStore.data.map { prefs -> decodeConfig(prefs) }

  override val sessionFlow: Flow<PersistedSession> = dataStore.data.map { prefs ->
    decodeSession(prefs[KEY_SESSION_JSON])
  }

  override suspend fun getConfig(): AppConfig = configFlow.first()

  override suspend fun updateConfig(transform: (AppConfig) -> AppConfig): AppConfig {
    var updated = AppConfig()
    dataStore.edit { prefs ->
      val current = decodeConfig(prefs)
      updated = transform(current)
      prefs[KEY_MASTER_AUTOMATION] = updated.masterAutomationEnabled
      prefs[KEY_ACTIVATION_DELAY] = updated.activationDelaySeconds
      prefs[KEY_RESTORATION_DELAY] = updated.restorationDelaySeconds
      prefs[KEY_WATCHDOG_ENABLED] = updated.watchdogEnabled
      prefs[KEY_PAUSE_A11Y_DURING_PROTECTION] = updated.pauseWatchedAccessibilityDuringProtection
      prefs[KEY_ADB_SETUP_SEEN] = updated.adbSetupSeen
      prefs[KEY_PROTECTED_APPS_JSON] = encodeProtectedApps(updated.protectedApps)
      prefs[KEY_WATCHED_SERVICES_JSON] = JSONArray(updated.watchedAccessibilityServices.toList()).toString()
      prefs[KEY_MANUAL_TILE_SETTINGS_JSON] =
        JSONArray(updated.manualTileSettings.map { it.name }).toString()
      val themeOverride = updated.darkThemeOverride
      if (themeOverride == null) {
        prefs.remove(KEY_DARK_THEME_OVERRIDE)
      } else {
        prefs[KEY_DARK_THEME_OVERRIDE] = themeOverride
      }
    }
    return updated
  }

  override suspend fun getSession(): PersistedSession = sessionFlow.first()

  override suspend fun saveSession(session: PersistedSession) {
    dataStore.edit { prefs ->
      prefs[KEY_SESSION_JSON] = encodeSession(session)
    }
  }

  override suspend fun clearSession() {
    dataStore.edit { prefs ->
      prefs.remove(KEY_SESSION_JSON)
    }
  }

  override suspend fun verifyPersistenceRoundTrip(): Boolean {
    return try {
      val token = "dg_${System.currentTimeMillis()}"
      dataStore.edit { it[KEY_DIAGNOSTIC_TOKEN] = token }
      val readBack = dataStore.data.first()[KEY_DIAGNOSTIC_TOKEN]
      dataStore.edit { it.remove(KEY_DIAGNOSTIC_TOKEN) }
      readBack == token
    } catch (_: Exception) {
      false
    }
  }

  private fun decodeConfig(prefs: Preferences): AppConfig {
    val protectedApps = decodeProtectedApps(prefs[KEY_PROTECTED_APPS_JSON])
    val watchedServices = decodeStringSet(prefs[KEY_WATCHED_SERVICES_JSON])
    val tileSettingsRaw = prefs[KEY_MANUAL_TILE_SETTINGS_JSON]
    val tileSettings = if (tileSettingsRaw.isNullOrBlank()) {
      DebuggingSetting.entries.toSet()
    } else {
      decodeStringSet(tileSettingsRaw).mapNotNull { name ->
        DebuggingSetting.entries.firstOrNull { it.name == name }
      }.toSet()
    }
    return AppConfig(
      masterAutomationEnabled = prefs[KEY_MASTER_AUTOMATION] ?: false,
      protectedApps = protectedApps,
      activationDelaySeconds = prefs[KEY_ACTIVATION_DELAY] ?: 5,
      restorationDelaySeconds = prefs[KEY_RESTORATION_DELAY] ?: 10,
      watchdogEnabled = prefs[KEY_WATCHDOG_ENABLED] ?: false,
      pauseWatchedAccessibilityDuringProtection = prefs[KEY_PAUSE_A11Y_DURING_PROTECTION] ?: true,
      watchedAccessibilityServices = watchedServices,
      adbSetupSeen = prefs[KEY_ADB_SETUP_SEEN] ?: false,
      manualTileSettings = tileSettings,
      darkThemeOverride = prefs[KEY_DARK_THEME_OVERRIDE],
    )
  }

  private fun encodeProtectedApps(apps: Map<String, ProtectedAppConfig>): String {
    val arr = JSONArray()
    apps.values.sortedBy { it.appLabel.lowercase() }.forEach { app ->
      arr.put(
        JSONObject().apply {
          put("pkg", app.packageName)
          put("label", app.appLabel)
          put("dev", app.disableDeveloperOptions)
          put("usb", app.disableUsbDebugging)
          put("wifi", app.disableWirelessDebugging)
          put("pauseA11y", app.pauseWatchedAccessibility)
        }
      )
    }
    return arr.toString()
  }

  private fun decodeProtectedApps(json: String?): Map<String, ProtectedAppConfig> {
    if (json.isNullOrBlank()) return emptyMap()
    return try {
      val arr = JSONArray(json)
      buildMap {
        for (i in 0 until arr.length()) {
          val obj = arr.getJSONObject(i)
          val pkg = obj.optString("pkg")
          if (pkg.isNotBlank()) {
            put(
              pkg,
              ProtectedAppConfig(
                packageName = pkg,
                appLabel = obj.optString("label", pkg),
                disableDeveloperOptions = obj.optBoolean("dev", true),
                disableUsbDebugging = obj.optBoolean("usb", true),
                disableWirelessDebugging = obj.optBoolean("wifi", true),
                pauseWatchedAccessibility = obj.optBoolean("pauseA11y", true),
              ),
            )
          }
        }
      }
    } catch (_: Exception) {
      emptyMap()
    }
  }

  private fun decodeStringSet(json: String?): Set<String> {
    if (json.isNullOrBlank()) return emptySet()
    return try {
      val arr = JSONArray(json)
      buildSet {
        for (i in 0 until arr.length()) {
          val value = arr.optString(i)
          if (value.isNotBlank()) add(value)
        }
      }
    } catch (_: Exception) {
      emptySet()
    }
  }

  private fun encodeSession(session: PersistedSession): String {
    return JSONObject().apply {
      put("active", session.sessionActive)
      put("manual", session.manualTriggerActive)
      put("autoPkg", session.activeAutoPackage ?: JSONObject.NULL)
      put("startedAt", session.startedAtMillis)
      put("lastError", session.lastError ?: JSONObject.NULL)
      session.originalSnapshot?.let { snap ->
        put(
          "snapshot",
          JSONObject().apply {
            put("dev", snap.developerOptions.name)
            put("usb", snap.usbDebugging.name)
            put("wifi", snap.wirelessDebugging.name)
            put("at", snap.capturedAtMillis)
          },
        )
      }
      put(
        "modified",
        JSONObject().apply {
          session.modifiedByApp.forEach { (k, v) -> put(k.name, v.name) }
        },
      )
      put(
        "expected",
        JSONObject().apply {
          session.expectedAfterDisable.forEach { (k, v) -> put(k.name, v.name) }
        },
      )
      put("pausedA11y", JSONArray(session.pausedAccessibilityServices.toList()))
    }.toString()
  }

  private fun decodeSession(json: String?): PersistedSession {
    if (json.isNullOrBlank()) return PersistedSession()
    return try {
      val obj = JSONObject(json)
      val snapObj = obj.optJSONObject("snapshot")
      val snapshot = snapObj?.let {
        DebuggingSnapshot(
          developerOptions = parseSettingValue(it.optString("dev")),
          usbDebugging = parseSettingValue(it.optString("usb")),
          wirelessDebugging = parseSettingValue(it.optString("wifi")),
          capturedAtMillis = it.optLong("at", 0L),
        )
      }
      val modified = parseSettingMap(obj.optJSONObject("modified"))
      val expected = parseSettingMap(obj.optJSONObject("expected"))
      val pausedA11yArr = obj.optJSONArray("pausedA11y")
      val pausedA11y = buildSet {
        if (pausedA11yArr != null) {
          for (i in 0 until pausedA11yArr.length()) {
            val id = pausedA11yArr.optString(i)
            if (id.isNotBlank()) add(id)
          }
        }
      }
      val autoPkg = if (obj.isNull("autoPkg")) null else obj.optString("autoPkg").takeIf { it.isNotBlank() }
      val lastError = if (obj.isNull("lastError")) null else obj.optString("lastError").takeIf { it.isNotBlank() }
      PersistedSession(
        sessionActive = obj.optBoolean("active", false),
        manualTriggerActive = obj.optBoolean("manual", false),
        activeAutoPackage = autoPkg,
        originalSnapshot = snapshot,
        modifiedByApp = modified,
        expectedAfterDisable = expected,
        pausedAccessibilityServices = pausedA11y,
        startedAtMillis = obj.optLong("startedAt", 0L),
        lastError = lastError,
      )
    } catch (_: Exception) {
      PersistedSession()
    }
  }

  private fun parseSettingValue(name: String): SettingValue =
    SettingValue.entries.firstOrNull { it.name == name } ?: SettingValue.UNKNOWN

  private fun parseSettingMap(obj: JSONObject?): Map<DebuggingSetting, SettingValue> {
    if (obj == null) return emptyMap()
    return buildMap {
      obj.keys().forEach { key ->
        val setting = DebuggingSetting.entries.firstOrNull { it.name == key }
        if (setting != null) {
          put(setting, parseSettingValue(obj.optString(key)))
        }
      }
    }
  }

  companion object {
    private val KEY_MASTER_AUTOMATION = booleanPreferencesKey("master_automation_enabled")
    private val KEY_ACTIVATION_DELAY = intPreferencesKey("activation_delay_seconds")
    private val KEY_RESTORATION_DELAY = intPreferencesKey("restoration_delay_seconds")
    private val KEY_WATCHDOG_ENABLED = booleanPreferencesKey("watchdog_enabled")
    private val KEY_PAUSE_A11Y_DURING_PROTECTION = booleanPreferencesKey("pause_a11y_during_protection")
    private val KEY_ADB_SETUP_SEEN = booleanPreferencesKey("adb_setup_seen")
    private val KEY_PROTECTED_APPS_JSON = stringPreferencesKey("protected_apps_json")
    private val KEY_WATCHED_SERVICES_JSON = stringPreferencesKey("watched_services_json")
    private val KEY_MANUAL_TILE_SETTINGS_JSON = stringPreferencesKey("manual_tile_settings_json")
    private val KEY_DARK_THEME_OVERRIDE = booleanPreferencesKey("dark_theme_override")
    private val KEY_SESSION_JSON = stringPreferencesKey("persisted_session_json")
    private val KEY_DIAGNOSTIC_TOKEN = stringPreferencesKey("diagnostic_token")
  }
}
