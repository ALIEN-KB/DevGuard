package com.example.service

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.DevGuardApp
import com.example.R
import kotlinx.coroutines.launch

/**
 * Native Android Quick Settings Tile ("Banking Mode") sharing the exact same
 * AutomationEngine instance as automatic app protection.
 */
class BankingModeTileService : TileService() {

  private val app: DevGuardApp
    get() = application as DevGuardApp

  override fun onStartListening() {
    super.onStartListening()
    app.appScope.launch {
      app.automationEngine.initialize()
      app.automationEngine.refreshStatus()
      updateTileAppearance()
    }
  }

  override fun onClick() {
    super.onClick()
    val runner = Runnable {
      app.appScope.launch {
        app.automationEngine.initialize()
        app.automationEngine.toggleManualBankingMode()
        app.syncMonitorServiceState()
        updateTileAppearance()
      }
    }
    if (isLocked) {
      unlockAndRun(runner)
    } else {
      runner.run()
    }
  }

  private fun updateTileAppearance() {
    val tile = qsTile ?: return
    val state = app.automationEngine.engineState.value
    val hasPermission = app.permissionManager.hasWriteSecureSettings()

    tile.label = getString(R.string.tile_banking_mode_label)

    when {
      !hasPermission -> {
        tile.state = Tile.STATE_UNAVAILABLE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          tile.subtitle = getString(R.string.tile_banking_mode_unavailable)
        }
      }
      state.manualBankingMode -> {
        tile.state = Tile.STATE_ACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          tile.subtitle = getString(R.string.tile_banking_mode_on)
        }
      }
      else -> {
        tile.state = Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          tile.subtitle = getString(R.string.tile_banking_mode_off)
        }
      }
    }

    tile.updateTile()
  }
}
