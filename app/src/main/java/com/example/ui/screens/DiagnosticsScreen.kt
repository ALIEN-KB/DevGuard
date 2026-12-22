package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.BankingCompatibilityReport
import com.example.data.model.DebuggingSetting
import com.example.data.model.DiagnosticCheck
import com.example.data.model.DiagnosticStatus
import com.example.ui.components.BadgeTone
import com.example.ui.components.SectionCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.statusColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(
  checks: List<DiagnosticCheck>,
  liveTestResults: List<DiagnosticCheck>,
  compatibilityReport: BankingCompatibilityReport?,
  isRunning: Boolean,
  onRunNonDestructive: () -> Unit,
  onRunLiveTest: (DebuggingSetting) -> Unit,
  onOpenDeveloperOptions: () -> Unit,
  onOpenMiuiAutostart: () -> Unit,
  onOpenBatterySaver: () -> Unit,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  var showLiveTestConfirm by remember { mutableStateOf(false) }

  val passCount = checks.count { it.status == DiagnosticStatus.PASS }
  val failCount = checks.count { it.status == DiagnosticStatus.FAIL }
  val permCount = checks.count { it.status == DiagnosticStatus.PERMISSION_REQUIRED }
  val notTestedCount = checks.count { it.status == DiagnosticStatus.NOT_TESTED }
  val unsupportedCount = checks.count { it.status == DiagnosticStatus.NOT_SUPPORTED }

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = "Device Compatibility Test",
            style = MaterialTheme.typography.titleMedium,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("diagnostics_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
        actions = {
          IconButton(
            onClick = onRunNonDestructive,
            enabled = !isRunning,
            modifier = Modifier.testTag("rerun_diagnostics_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Refresh,
              contentDescription = stringResource(R.string.cd_refresh),
            )
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background,
        ),
      )
    },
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
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item(key = "summary") {
          SectionCard {
            SectionHeader(
              label = "Compatibility Summary",
              icon = Icons.Outlined.HealthAndSafety,
              trailing = {
                if (isRunning) {
                  CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                }
              },
            )
            Text(
              text = "Non-destructive checks verify device capability without changing system settings. Granted permissions alone never produce PASS for untested writes.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              StatusPill(text = "$passCount PASS", tone = BadgeTone.SUCCESS)
              if (permCount > 0) StatusPill(text = "$permCount PERM", tone = BadgeTone.WARNING)
              if (failCount > 0) StatusPill(text = "$failCount FAIL", tone = BadgeTone.ERROR)
            }
            Spacer(Modifier.height(6.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              if (notTestedCount > 0) StatusPill(text = "$notTestedCount UNTESTED", tone = BadgeTone.NEUTRAL)
              if (unsupportedCount > 0) StatusPill(text = "$unsupportedCount UNSUP", tone = BadgeTone.NEUTRAL)
            }
            Spacer(Modifier.height(12.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              OutlinedButton(
                onClick = onRunNonDestructive,
                enabled = !isRunning,
                modifier = Modifier
                  .weight(1f)
                  .testTag("run_capability_check_button"),
                shape = MaterialTheme.shapes.medium,
              ) {
                Text("Run Check")
              }
              Button(
                onClick = { showLiveTestConfirm = true },
                enabled = !isRunning,
                modifier = Modifier
                  .weight(1f)
                  .testTag("run_live_test_button"),
                shape = MaterialTheme.shapes.medium,
              ) {
                Icon(
                  imageVector = Icons.Outlined.PlayArrow,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text("Live Test")
              }
            }
          }
        }

        if (liveTestResults.isNotEmpty()) {
          item(key = "live_header") {
            Text(
              text = "Live Functionality Test Results",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
          items(liveTestResults, key = { "live_${it.id}" }) { check ->
            DiagnosticCheckCard(check)
          }
        }

        if (compatibilityReport != null) {
          item(key = "banking_audit") {
            SectionCard {
              SectionHeader(
                label = "Banking App Compatibility Audit",
                icon = Icons.Outlined.VerifiedUser,
              )
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                compatibilityReport.notes.forEach { note ->
                  Text(
                    text = "• $note",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              if (compatibilityReport.isXiaomiFamily) {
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

        val attentionChecks = checks.filter {
          it.status == DiagnosticStatus.FAIL || it.status == DiagnosticStatus.PERMISSION_REQUIRED
        }
        val otherChecks = checks.filterNot {
          it.status == DiagnosticStatus.FAIL || it.status == DiagnosticStatus.PERMISSION_REQUIRED
        }

        if (attentionChecks.isNotEmpty()) {
          item(key = "attention_header") {
            Text(
              text = "Needs Attention (${attentionChecks.size})",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.error,
            )
          }
          items(attentionChecks, key = { it.id }) { check ->
            DiagnosticCheckCard(check)
          }
        }

        item(key = "checks_header") {
          Text(
            text = if (attentionChecks.isEmpty()) "All Checks (${checks.size})" else "Passing & Untested (${otherChecks.size})",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }

        items(otherChecks, key = { it.id }) { check ->
          DiagnosticCheckCard(check)
        }
      }
    }
  }

  if (showLiveTestConfirm) {
    AlertDialog(
      onDismissRequest = { showLiveTestConfirm = false },
      title = { Text("Run Live Functionality Test?") },
      text = {
        Text(
          "This will capture USB Debugging's current state, toggle it briefly to verify write access and readback, then immediately restore and verify the original state. Every step is logged in Activity History.",
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            showLiveTestConfirm = false
            onRunLiveTest(DebuggingSetting.USB_DEBUGGING)
          },
          modifier = Modifier.testTag("confirm_live_test_button"),
        ) {
          Text("Run Live Test")
        }
      },
      dismissButton = {
        TextButton(onClick = { showLiveTestConfirm = false }) {
          Text("Cancel")
        }
      },
    )
  }
}

@Composable
private fun DiagnosticCheckCard(check: DiagnosticCheck) {
  val (label, tone) = when (check.status) {
    DiagnosticStatus.PASS -> "PASS" to BadgeTone.SUCCESS
    DiagnosticStatus.FAIL -> "FAIL" to BadgeTone.ERROR
    DiagnosticStatus.NOT_SUPPORTED -> "NOT SUPPORTED" to BadgeTone.NEUTRAL
    DiagnosticStatus.PERMISSION_REQUIRED -> "PERMISSION" to BadgeTone.WARNING
    DiagnosticStatus.NOT_TESTED -> "NOT TESTED" to BadgeTone.NEUTRAL
  }

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceContainer,
    border = BorderStroke(1.dp, MaterialTheme.statusColors.cardBorder.copy(alpha = 0.45f)),
  ) {
    Column(modifier = Modifier.padding(12.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = check.title,
          style = MaterialTheme.typography.titleSmall,
          modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        StatusPill(text = label, tone = tone)
      }
      Spacer(Modifier.height(4.dp))
      Text(
        text = "${check.scope.label} · ${check.detail}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (!check.recommendation.isNullOrBlank()) {
        Spacer(Modifier.height(4.dp))
        Text(
          text = check.recommendation,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }
    }
  }
}
