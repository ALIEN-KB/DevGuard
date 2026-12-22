package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.HistoryEntity
import com.example.data.model.HistoryResult
import com.example.ui.components.BadgeTone
import com.example.ui.components.StatusPill
import com.example.ui.theme.statusColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
  entries: List<HistoryEntity>,
  onClearHistory: () -> Unit,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  var selectedFilter by remember { mutableStateOf<HistoryResult?>(null) }
  var showClearConfirm by remember { mutableStateOf(false) }
  var inspectedEntry by remember { mutableStateOf<HistoryEntity?>(null) }

  val formatter = remember {
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
  }

  val filteredEntries = remember(entries, selectedFilter) {
    if (selectedFilter == null) entries
    else entries.filter { it.result == selectedFilter?.name }
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = "Activity History (${entries.size}/500)",
            style = MaterialTheme.typography.titleMedium,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("history_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
        actions = {
          IconButton(
            onClick = { showClearConfirm = true },
            enabled = entries.isNotEmpty(),
            modifier = Modifier.testTag("clear_history_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.DeleteOutline,
              contentDescription = stringResource(R.string.cd_clear_history),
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
      Column(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 640.dp)
          .padding(horizontal = 16.dp),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterChip(
            selected = selectedFilter == null,
            onClick = { selectedFilter = null },
            label = { Text("All") },
          )
          HistoryResult.entries.forEach { result ->
            FilterChip(
              selected = selectedFilter == result,
              onClick = { selectedFilter = if (selectedFilter == result) null else result },
              label = { Text(result.name) },
            )
          }
        }
        Spacer(Modifier.height(8.dp))

        if (filteredEntries.isEmpty()) {
          Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
          ) {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = "No recorded events yet",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(filteredEntries, key = { it.id }) { entry ->
              val tone = resultToTone(entry.result)
              Surface(
                modifier = Modifier
                  .fillMaxWidth()
                  .clip(MaterialTheme.shapes.medium)
                  .clickable { inspectedEntry = entry }
                  .testTag("history_item_${entry.id}"),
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
                      text = formatter.format(Date(entry.timestampMillis)),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    StatusPill(text = entry.result, tone = tone)
                  }
                  Spacer(Modifier.height(4.dp))
                  Text(
                    text = entry.eventName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = "${entry.target} — ${entry.action}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                  if (!entry.previousState.isNullOrBlank() || !entry.newState.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                      text = "${entry.previousState ?: "—"} → ${entry.newState ?: "—"}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.primary,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  if (showClearConfirm) {
    AlertDialog(
      onDismissRequest = { showClearConfirm = false },
      title = { Text("Clear Activity History?") },
      text = { Text("All locally stored events (${entries.size}) will be permanently deleted.") },
      confirmButton = {
        TextButton(
          onClick = {
            showClearConfirm = false
            onClearHistory()
          },
          modifier = Modifier.testTag("confirm_clear_history_button"),
        ) {
          Text("Clear")
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearConfirm = false }) {
          Text("Cancel")
        }
      },
    )
  }

  inspectedEntry?.let { entry ->
    AlertDialog(
      onDismissRequest = { inspectedEntry = null },
      title = { Text(entry.eventName) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          DetailLine("Timestamp", formatter.format(Date(entry.timestampMillis)))
          DetailLine("Target", entry.target)
          DetailLine("Action", entry.action)
          DetailLine("Previous State", entry.previousState ?: "N/A")
          DetailLine("New State", entry.newState ?: "N/A")
          DetailLine("Result", entry.result)
          if (!entry.details.isNullOrBlank()) {
            DetailLine("Details", entry.details)
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { inspectedEntry = null }) {
          Text("Close")
        }
      },
    )
  }
}

@Composable
private fun DetailLine(label: String, value: String) {
  Column {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

private fun resultToTone(result: String): BadgeTone = when (result) {
  HistoryResult.SUCCESS.name -> BadgeTone.SUCCESS
  HistoryResult.FAILED.name -> BadgeTone.ERROR
  HistoryResult.SKIPPED.name -> BadgeTone.WARNING
  else -> BadgeTone.NEUTRAL
}
