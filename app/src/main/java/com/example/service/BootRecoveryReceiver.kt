package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.DevGuardApp
import kotlinx.coroutines.launch

/**
 * Recovers persisted session state and restarts monitoring after device reboot
 * or application update when automation or watchdog is enabled.
 */
class BootRecoveryReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    val action = intent?.action ?: return
    if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
      return
    }
    val app = context.applicationContext as? DevGuardApp ?: return
    val pendingResult = goAsync()
    app.appScope.launch {
      try {
        app.automationEngine.initialize()
        app.syncMonitorServiceState()
        app.requestTileSync()
      } finally {
        pendingResult.finish()
      }
    }
  }
}
