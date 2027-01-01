package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val MeridianLightColorScheme = lightColorScheme(
  primary = Cobalt600,
  onPrimary = PureWhite,
  primaryContainer = Cobalt100,
  onPrimaryContainer = Navy900,
  secondary = Teal600,
  onSecondary = PureWhite,
  secondaryContainer = Teal100,
  onSecondaryContainer = Teal700,
  tertiary = Navy900,
  onTertiary = PureWhite,
  tertiaryContainer = Slate100,
  onTertiaryContainer = Navy900,
  background = Porcelain,
  onBackground = Slate900,
  surface = PureWhite,
  onSurface = Slate900,
  surfaceVariant = Slate100,
  onSurfaceVariant = Slate500,
  surfaceContainerLowest = PureWhite,
  surfaceContainerLow = ColorTokens.LightCardLow,
  surfaceContainer = Slate100,
  surfaceContainerHigh = ColorTokens.LightCardHigh,
  outline = Slate200,
  outlineVariant = ColorTokens.LightDivider,
  error = StatusRed,
  onError = PureWhite,
  errorContainer = StatusRedContainer,
  onErrorContainer = ColorTokens.ErrorTextDark,
)

private val MeridianDarkColorScheme = darkColorScheme(
  primary = Cobalt400,
  onPrimary = Navy950,
  primaryContainer = ColorTokens.DarkPrimaryContainer,
  onPrimaryContainer = Cobalt100,
  secondary = Teal400,
  onSecondary = Navy950,
  secondaryContainer = ColorTokens.DarkSecondaryContainer,
  onSecondaryContainer = Teal100,
  tertiary = MistText,
  onTertiary = Navy950,
  background = ObsidianBg,
  onBackground = IceText,
  surface = ObsidianSurface,
  onSurface = IceText,
  surfaceVariant = ObsidianElevated,
  onSurfaceVariant = MistText,
  surfaceContainerLowest = ObsidianBg,
  surfaceContainerLow = ObsidianSurface,
  surfaceContainer = ObsidianElevated,
  surfaceContainerHigh = ColorTokens.DarkCardHigh,
  outline = ObsidianBorder,
  outlineVariant = ColorTokens.DarkDivider,
  error = ColorTokens.DarkError,
  onError = ColorTokens.ErrorTextDark,
  errorContainer = ColorTokens.DarkErrorContainer,
  onErrorContainer = StatusRedContainer,
)

private object ColorTokens {
  val LightCardLow = androidx.compose.ui.graphics.Color(0xFFF9FBFD)
  val LightCardHigh = androidx.compose.ui.graphics.Color(0xFFE6ECF3)
  val LightDivider = androidx.compose.ui.graphics.Color(0xFFE3E9F0)
  val ErrorTextDark = androidx.compose.ui.graphics.Color(0xFF7F1D1D)
  val DarkPrimaryContainer = androidx.compose.ui.graphics.Color(0xFF16325C)
  val DarkSecondaryContainer = androidx.compose.ui.graphics.Color(0xFF123C3B)
  val DarkCardHigh = androidx.compose.ui.graphics.Color(0xFF1E2D48)
  val DarkDivider = androidx.compose.ui.graphics.Color(0xFF1F2D46)
  val DarkError = androidx.compose.ui.graphics.Color(0xFFF87171)
  val DarkErrorContainer = androidx.compose.ui.graphics.Color(0xFF4C1515)
}

val MeridianShapes = Shapes(
  extraSmall = RoundedCornerShape(6.dp),
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(14.dp),
  large = RoundedCornerShape(20.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun MeridianTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) MeridianDarkColorScheme else MeridianLightColorScheme
  MaterialTheme(
    colorScheme = colorScheme,
    typography = MeridianTypography,
    shapes = MeridianShapes,
    content = content,
  )
}
