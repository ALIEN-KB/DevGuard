package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.EngineState
import com.example.ui.components.BadgeTone
import com.example.ui.components.CollapsibleHeaderRow
import com.example.ui.components.SectionCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.statusColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdbSetupScreen(
  adbCommand: String,
  engineState: EngineState,
  isXiaomiDevice: Boolean,
  onVerifyPermission: () -> Boolean,
  onOpenUsageAccess: () -> Unit,
  onOpenDeveloperOptions: () -> Unit,
  onOpenMiuiAutostart: () -> Unit,
  onOpenBatterySaver: () -> Unit,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  var instructionsExpanded by remember { mutableStateOf(!engineState.hasWriteSecureSettings) }

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = "One-Time ADB Setup",
            style = MaterialTheme.typography.titleMedium,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("adb_setup_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background,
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
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        item {
          SectionCard {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Authorization Status",
                  style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                  text = "android.permission.WRITE_SECURE_SETTINGS",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              StatusPill(
                text = if (engineState.hasWriteSecureSettings) "GRANTED" else "MISSING",
                tone = if (engineState.hasWriteSecureSettings) BadgeTone.SUCCESS else BadgeTone.WARNING,
              )
            }
          }
        }

        item {
          SectionCard {
            SectionHeader(
              label = "Required ADB Command",
              icon = Icons.Outlined.Terminal,
            )
            Surface(
              modifier = Modifier.fillMaxWidth(),
              shape = MaterialTheme.shapes.small,
              color = MaterialTheme.colorScheme.background,
              border = BorderStroke(1.dp, MaterialTheme.statusColors.cardBorder),
            ) {
              Text(
                text = adbCommand,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                  .horizontalScroll(rememberScrollState())
                  .padding(14.dp),
              )
            }
            Spacer(Modifier.height(12.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              OutlinedButton(
                onClick = {
                  val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                  cb.setPrimaryClip(ClipData.newPlainText("DevGuard ADB Command", adbCommand))
                  scope.launch {
                    snackbarHostState.showSnackbar("ADB command copied to clipboard")
                  }
                },
                modifier = Modifier
                  .weight(1f)
                  .testTag("copy_adb_command_button"),
                shape = MaterialTheme.shapes.medium,
              ) {
                Icon(
                  imageVector = Icons.Outlined.ContentCopy,
                  contentDescription = stringResource(R.string.cd_copy_command),
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Copy Command")
              }
              Button(
                onClick = {
                  val ok = onVerifyPermission()
                  scope.launch {
                    snackbarHostState.showSnackbar(
                      if (ok) "Verified! WRITE_SECURE_SETTINGS is granted."
                      else "Not granted yet. Run the command via ADB and verify again.",
                    )
                  }
                },
                modifier = Modifier
                  .weight(1f)
                  .testTag("verify_adb_permission_button"),
                shape = MaterialTheme.shapes.medium,
              ) {
                Icon(
                  imageVector = Icons.Outlined.CheckCircle,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Verify")
              }
            }
          }
        }

        item {
          SectionCard {
            CollapsibleHeaderRow(
              title = "Setup Instructions",
              summary = if (engineState.hasWriteSecureSettings) "Tap to view one-time steps again" else "5-step one-time ADB guide",
              expanded = instructionsExpanded,
              onToggle = { instructionsExpanded = !instructionsExpanded },
              testTag = "toggle_adb_instructions",
            )
            AnimatedVisibility(visible = instructionsExpanded) {
              val steps = listOf(
                "1. No root is required. Android does not allow granting WRITE_SECURE_SETTINGS via a normal app dialog.",
                "2. Enable USB Debugging temporarily and connect your phone to a computer with Android Platform Tools (ADB).",
                "3. Open a terminal and run the command shown above.",
                "4. Return to DevGuard and tap Verify. After confirmation, you can disconnect — no repeat computer connection is needed for supported operations.",
                "5. Note: Some device manufacturers restrict specific keys (such as Wireless Debugging or Accessibility restoration) even after ADB authorization. Use Test Device to verify real device behavior.",
              )
              Column(
                modifier = Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                steps.forEach { step ->
                  Text(
                    text = step,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }

        item {
          SectionCard {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Usage Access (Special App Access)",
                  style = MaterialTheme.typography.titleSmall,
                )
                Text(
                  text = "Required for foreground app detection without AccessibilityService.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              StatusPill(
                text = if (engineState.hasUsageAccess) "GRANTED" else "MISSING",
                tone = if (engineState.hasUsageAccess) BadgeTone.SUCCESS else BadgeTone.WARNING,
              )
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
              onClick = onOpenUsageAccess,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("adb_open_usage_access_button"),
              shape = MaterialTheme.shapes.medium,
            ) {
              Text("Open Usage Access Settings")
            }
          }
        }

        if (isXiaomiDevice) {
          item {
            SectionCard {
              Text(
                text = "Xiaomi / HyperOS / MIUI Checklist",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
              )
              Spacer(Modifier.height(6.dp))
              Text(
                text = "On HyperOS/MIUI, standard ADB cannot grant WRITE_SECURE_SETTINGS or modify debugging toggles unless these OEM settings are enabled:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Spacer(Modifier.height(8.dp))
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                  text = "• Developer Options → Enable BOTH 'USB debugging' AND 'USB debugging (Security settings)' (requires Xiaomi account login on stock HyperOS).",
                  style = MaterialTheme.typography.bodySmall,
                )
                Text(
                  text = "• Background autostart → Allow DevGuard so it can restore settings after leaving a bank app.",
                  style = MaterialTheme.typography.bodySmall,
                )
                Text(
                  text = "• Battery saver → Set DevGuard to 'No restrictions' to prevent HyperOS from killing it.",
                  style = MaterialTheme.typography.bodySmall,
                )
              }
              Spacer(Modifier.height(10.dp))
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                OutlinedButton(
                  onClick = onOpenDeveloperOptions,
                  modifier = Modifier.weight(1f),
                  shape = MaterialTheme.shapes.medium,
                ) {
                  Text("Dev Options")
                }
                OutlinedButton(
                  onClick = onOpenMiuiAutostart,
                  modifier = Modifier.weight(1f),
                  shape = MaterialTheme.shapes.medium,
                ) {
                  Text("Autostart")
                }
              }
              Spacer(Modifier.height(8.dp))
              OutlinedButton(
                onClick = onOpenBatterySaver,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
              ) {
                Text("Battery Saver (No restrictions)")
              }
            }
          }
        }
      }
    }
  }
}
