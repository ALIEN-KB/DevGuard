package com.example.ui.screens

import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AppConfig
import com.example.data.model.InstalledAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPickerScreen(
  config: AppConfig,
  installedApps: List<InstalledAppInfo>,
  isLoading: Boolean,
  onToggleApp: (InstalledAppInfo) -> Unit,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  var query by remember { mutableStateOf("") }
  var showSystemApps by remember { mutableStateOf(false) }

  val filteredApps = remember(installedApps, query, showSystemApps, config.protectedApps) {
    val q = query.trim().lowercase()
    installedApps
      .filter { app ->
        (showSystemApps || !app.isSystemApp || config.protectedApps.containsKey(app.packageName)) &&
          (q.isEmpty() || app.label.lowercase().contains(q) || app.packageName.lowercase().contains(q))
      }
      .sortedWith(
        compareByDescending<InstalledAppInfo> { config.protectedApps.containsKey(it.packageName) }
          .thenBy { it.label.lowercase() },
      )
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = "Protected Apps (${config.protectedApps.size})",
            style = MaterialTheme.typography.titleMedium,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("app_picker_back_button"),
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
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("app_search_input"),
          placeholder = { Text("Search apps or package name") },
          leadingIcon = {
            Icon(
              imageVector = Icons.Outlined.Search,
              contentDescription = stringResource(R.string.cd_search),
            )
          },
          trailingIcon = {
            if (query.isNotEmpty()) {
              IconButton(onClick = { query = "" }) {
                Icon(
                  imageVector = Icons.Outlined.Close,
                  contentDescription = stringResource(R.string.cd_close),
                )
              }
            }
          },
          singleLine = true,
          shape = MaterialTheme.shapes.medium,
        )

        Spacer(Modifier.height(8.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
              selected = !showSystemApps,
              onClick = { showSystemApps = false },
              label = { Text("User Apps") },
            )
            FilterChip(
              selected = showSystemApps,
              onClick = { showSystemApps = true },
              label = { Text("Include System") },
            )
          }
        }
        Text(
          text = "Customize individual rules from each app's Edit menu on the main screen.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
        )

        if (isLoading) {
          Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
          ) {
            CircularProgressIndicator()
          }
        } else if (filteredApps.isEmpty()) {
          Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = "No matching apps found",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
          ) {
            itemsIndexed(filteredApps, key = { _, app -> app.packageName }) { index, appInfo ->
              val isSelected = config.protectedApps.containsKey(appInfo.packageName)
              if (index > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
              }
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable { onToggleApp(appInfo) }
                  .padding(vertical = 10.dp, horizontal = 4.dp)
                  .testTag("picker_app_${appInfo.packageName}"),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                AppIconBadge(packageName = appInfo.packageName)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = appInfo.label,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = appInfo.packageName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                Checkbox(
                  checked = isSelected,
                  onCheckedChange = { onToggleApp(appInfo) },
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AppIconBadge(packageName: String) {
  val context = LocalContext.current
  val iconBitmap by produceState<ImageBitmap?>(initialValue = null, packageName) {
    value = withContext(Dispatchers.IO) {
      try {
        val drawable = context.packageManager.getApplicationIcon(packageName)
        drawable.toSafeBitmap(96)?.asImageBitmap()
      } catch (_: PackageManager.NameNotFoundException) {
        null
      } catch (_: Exception) {
        null
      }
    }
  }

  val bmp = iconBitmap
  if (bmp != null) {
    Image(
      bitmap = bmp,
      contentDescription = stringResource(R.string.cd_app_icon),
      modifier = Modifier
        .size(36.dp)
        .clip(MaterialTheme.shapes.small),
    )
  } else {
    Icon(
      imageVector = Icons.Outlined.Android,
      contentDescription = stringResource(R.string.cd_app_icon),
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(32.dp),
    )
  }
}

private fun Drawable.toSafeBitmap(sizePx: Int): Bitmap? {
  return try {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    bmp
  } catch (_: Exception) {
    null
  }
}
