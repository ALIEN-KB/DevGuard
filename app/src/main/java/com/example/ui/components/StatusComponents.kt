package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.statusColors

enum class BadgeTone {
  SUCCESS,
  WARNING,
  ERROR,
  NEUTRAL,
  PRIMARY,
}

@Composable
fun StatusPill(
  text: String,
  tone: BadgeTone,
  modifier: Modifier = Modifier,
) {
  val status = MaterialTheme.statusColors
  val (fg, bg) = when (tone) {
    BadgeTone.SUCCESS -> status.success to status.successContainer
    BadgeTone.WARNING -> status.warning to status.warningContainer
    BadgeTone.ERROR -> status.error to status.errorContainer
    BadgeTone.NEUTRAL -> status.neutral to status.neutralContainer
    BadgeTone.PRIMARY -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer
  }

  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(6.dp),
    color = bg,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      if (tone != BadgeTone.NEUTRAL) {
        Box(
          modifier = Modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(fg),
        )
      }
      Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Medium,
        color = fg,
        maxLines = 1,
        softWrap = false,
      )
    }
  }
}

@Composable
fun SectionCard(
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainer,
    border = BorderStroke(1.dp, MaterialTheme.statusColors.cardBorder.copy(alpha = 0.55f)),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
      content = content,
    )
  }
}

@Composable
fun SectionHeader(
  label: String,
  icon: ImageVector,
  trailing: (@Composable () -> Unit)? = null,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.weight(1f),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    if (trailing != null) {
      trailing()
    }
  }
}

@Composable
fun CollapsibleHeaderRow(
  title: String,
  summary: String,
  expanded: Boolean,
  onToggle: () -> Unit,
  modifier: Modifier = Modifier,
  testTag: String? = null,
  summaryTone: BadgeTone? = null,
) {
  val status = MaterialTheme.statusColors
  val summaryColor = when (summaryTone) {
    BadgeTone.WARNING -> status.warning
    BadgeTone.ERROR -> status.error
    BadgeTone.SUCCESS -> status.success
    BadgeTone.PRIMARY -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.onSurfaceVariant
  }

  Row(
    modifier = modifier
      .fillMaxWidth()
      .minimumInteractiveComponentSize()
      .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
      .clip(RoundedCornerShape(8.dp))
      .clickable(onClick = onToggle)
      .padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.height(2.dp))
      Text(
        text = summary,
        style = MaterialTheme.typography.bodySmall,
        color = summaryColor,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Spacer(Modifier.width(8.dp))
    Icon(
      imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
      contentDescription = if (expanded) "Collapse $title" else "Expand $title",
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(20.dp),
    )
  }
}

@Composable
fun DelayOptionChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
) {
  val bg = if (selected) {
    MaterialTheme.colorScheme.primary
  } else {
    MaterialTheme.colorScheme.surfaceContainerHigh
  }
  val fg = if (selected) {
    MaterialTheme.colorScheme.onPrimary
  } else {
    MaterialTheme.colorScheme.onSurfaceVariant
  }

  Surface(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .testTag(testTag)
      .clip(RoundedCornerShape(8.dp))
      .clickable(onClick = onClick),
    shape = RoundedCornerShape(8.dp),
    color = bg,
  ) {
    Box(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        color = fg,
        maxLines = 1,
        softWrap = false,
      )
    }
  }
}

@Composable
fun StatusRow(
  title: String,
  statusText: String,
  tone: BadgeTone,
  subtitle: String? = null,
  usePill: Boolean = true,
  onClick: (() -> Unit)? = null,
  testTag: String? = null,
) {
  val status = MaterialTheme.statusColors
  val rowMod = Modifier
    .fillMaxWidth()
    .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
    .then(
      if (onClick != null) {
        Modifier
          .minimumInteractiveComponentSize()
          .clip(RoundedCornerShape(8.dp))
          .clickable(onClick = onClick)
          .padding(vertical = 8.dp)
      } else {
        Modifier.padding(vertical = 8.dp)
      }
    )

  Row(
    modifier = rowMod,
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (!subtitle.isNullOrBlank()) {
        Spacer(Modifier.height(2.dp))
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    Spacer(Modifier.width(12.dp))
    if (usePill) {
      StatusPill(text = statusText, tone = tone)
    } else {
      val textColor = when (tone) {
        BadgeTone.SUCCESS -> status.success
        BadgeTone.WARNING -> status.warning
        BadgeTone.ERROR -> status.error
        BadgeTone.PRIMARY -> MaterialTheme.colorScheme.primary
        BadgeTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
      }
      Text(
        text = statusText,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.Medium,
        color = textColor,
        maxLines = 1,
        softWrap = false,
      )
    }
  }
}
