package com.example.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.DevGuardApp
import com.example.MainActivity
import com.example.core.ShortcutHelper
import com.example.data.model.SafeLaunchResult
import com.example.ui.theme.DevGuardTheme

/**
 * No-history trampoline activity invoked by pinned home-screen Safe Launch shortcuts.
 * Disables debugging toggles & paused Accessibility services and verifies readback
 * BEFORE opening the bank app.
 */
class SafeLaunchActivity : ComponentActivity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    val targetPkg = intent?.getStringExtra(EXTRA_TARGET_PACKAGE)
    val targetLabel = intent?.getStringExtra(EXTRA_TARGET_LABEL) ?: targetPkg ?: "App"
    if (targetPkg.isNullOrBlank()) {
      finish()
      return
    }

    val app = application as DevGuardApp

    setContent {
      DevGuardTheme {
        var blocked by remember { mutableStateOf<SafeLaunchResult.Blocked?>(null) }

        LaunchedEffect(targetPkg) {
          app.automationEngine.initialize()
          when (val result = app.automationEngine.prepareSafeLaunch(targetPkg)) {
            is SafeLaunchResult.Ready -> {
              app.syncMonitorServiceState()
              ShortcutHelper.launchTargetApp(this@SafeLaunchActivity, targetPkg)
              finish()
            }
            is SafeLaunchResult.Blocked -> {
              app.syncMonitorServiceState()
              blocked = result
            }
          }
        }

        Surface(
          modifier = Modifier.fillMaxSize(),
          color = MaterialTheme.colorScheme.background,
        ) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .padding(24.dp),
            contentAlignment = Alignment.Center,
          ) {
            val b = blocked
            if (b == null) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                CircularProgressIndicator(modifier = Modifier.size(32.dp))
                Text(
                  text = "Securing device for $targetLabel…",
                  style = MaterialTheme.typography.titleSmall,
                )
                Text(
                  text = "Disabling debugging & watched accessibility services before launch.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            } else {
              Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
              ) {
                Column(
                  modifier = Modifier.padding(20.dp),
                  verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Text(
                    text = "Safe Launch Paused",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error,
                  )
                  Text(
                    text = "Some protections are still ON, so ${b.appLabel} was not launched yet:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  b.blockers.forEach { blocker ->
                    Text(
                      text = "• ${blocker.label}: ${blocker.detail}",
                      style = MaterialTheme.typography.bodySmall,
                    )
                  }
                  Text(
                    text = b.hint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                  )
                  Spacer(Modifier.height(4.dp))
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    OutlinedButton(
                      onClick = {
                        ShortcutHelper.launchTargetApp(this@SafeLaunchActivity, b.packageName)
                        finish()
                      },
                      modifier = Modifier.weight(1f),
                    ) {
                      Text("Launch Anyway")
                    }
                    Button(
                      onClick = {
                        startActivity(
                          Intent(this@SafeLaunchActivity, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                          },
                        )
                        finish()
                      },
                      modifier = Modifier.weight(1f),
                    ) {
                      Text("Open DevGuard")
                    }
                  }
                  TextButton(
                    onClick = { finish() },
                    modifier = Modifier.align(Alignment.End),
                  ) {
                    Text("Cancel")
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  companion object {
    const val ACTION_SAFE_LAUNCH = "com.example.action.SAFE_LAUNCH"
    const val EXTRA_TARGET_PACKAGE = "extra_target_package"
    const val EXTRA_TARGET_LABEL = "extra_target_label"
  }
}
