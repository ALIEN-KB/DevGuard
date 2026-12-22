package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class DevGuardStatusColors(
  val success: Color,
  val successContainer: Color,
  val warning: Color,
  val warningContainer: Color,
  val error: Color,
  val errorContainer: Color,
  val neutral: Color,
  val neutralContainer: Color,
  val cardBorder: Color,
)

val LocalStatusColors = staticCompositionLocalOf {
  DevGuardStatusColors(
    success = StatusSuccessLight,
    successContainer = StatusSuccessContainerLight,
    warning = StatusWarningLight,
    warningContainer = StatusWarningContainerLight,
    error = StatusErrorLight,
    errorContainer = StatusErrorContainerLight,
    neutral = StatusNeutralLight,
    neutralContainer = StatusNeutralContainerLight,
    cardBorder = PaperBorderLight,
  )
}

private val DarkColorScheme = darkColorScheme(
  primary = TealMint,
  onPrimary = SlateVoid,
  primaryContainer = TealMintContainer,
  onPrimaryContainer = TealMintOnContainer,
  secondary = Color(0xFF94A3B8),
  onSecondary = SlateVoid,
  secondaryContainer = SlateCardElevated,
  onSecondaryContainer = TextPrimaryDark,
  background = SlateVoid,
  onBackground = TextPrimaryDark,
  surface = SlateBase,
  onSurface = TextPrimaryDark,
  surfaceVariant = SlateCard,
  onSurfaceVariant = TextSecondaryDark,
  surfaceContainer = SlateCard,
  surfaceContainerHigh = SlateCardElevated,
  outline = SlateBorderDark,
  outlineVariant = Color(0xFF1F2B3E),
  error = StatusErrorDark,
  onError = SlateVoid,
  errorContainer = StatusErrorContainerDark,
  onErrorContainer = Color(0xFFFECACA),
)

private val LightColorScheme = lightColorScheme(
  primary = TealDeep,
  onPrimary = Color.White,
  primaryContainer = TealDeepContainer,
  onPrimaryContainer = TealDeepOnContainer,
  secondary = Color(0xFF475569),
  onSecondary = Color.White,
  secondaryContainer = PaperCardElevated,
  onSecondaryContainer = TextPrimaryLight,
  background = PaperBase,
  onBackground = TextPrimaryLight,
  surface = PaperBase,
  onSurface = TextPrimaryLight,
  surfaceVariant = PaperCard,
  onSurfaceVariant = TextSecondaryLight,
  surfaceContainer = PaperCard,
  surfaceContainerHigh = PaperCardElevated,
  outline = PaperBorderLight,
  outlineVariant = Color(0xFFE5EAF0),
  error = StatusErrorLight,
  onError = Color.White,
  errorContainer = StatusErrorContainerLight,
  onErrorContainer = Color(0xFF7F1D1D),
)

private val DevGuardShapes = Shapes(
  small = RoundedCornerShape(8.dp),
  medium = RoundedCornerShape(12.dp),
  large = RoundedCornerShape(16.dp),
)

@Composable
fun DevGuardTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  val statusColors = if (darkTheme) {
    DevGuardStatusColors(
      success = StatusSuccessDark,
      successContainer = StatusSuccessContainerDark,
      warning = StatusWarningDark,
      warningContainer = StatusWarningContainerDark,
      error = StatusErrorDark,
      errorContainer = StatusErrorContainerDark,
      neutral = StatusNeutralDark,
      neutralContainer = StatusNeutralContainerDark,
      cardBorder = SlateBorderDark,
    )
  } else {
    DevGuardStatusColors(
      success = StatusSuccessLight,
      successContainer = StatusSuccessContainerLight,
      warning = StatusWarningLight,
      warningContainer = StatusWarningContainerLight,
      error = StatusErrorLight,
      errorContainer = StatusErrorContainerLight,
      neutral = StatusNeutralLight,
      neutralContainer = StatusNeutralContainerLight,
      cardBorder = PaperBorderLight,
    )
  }

  CompositionLocalProvider(LocalStatusColors provides statusColors) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = DevGuardTypography,
      shapes = DevGuardShapes,
      content = content,
    )
  }
}

val MaterialTheme.statusColors: DevGuardStatusColors
  @Composable get() = LocalStatusColors.current
