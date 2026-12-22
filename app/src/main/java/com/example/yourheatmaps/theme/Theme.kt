package com.example.yourheatmaps.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal val DarkColorScheme =
  darkColorScheme(
    primary = Color(0xFF78ACFF),
    onPrimary = Color(0xFF111D25),
    secondary = AccentPurple,
    onSecondary = Color.White,
    tertiary = AccentOrange,
    onTertiary = Color.White,
    background = DarkBg,
    onBackground = TextPrimary,
    surface = DarkSurface,
    onSurface = TextPrimary,
    surfaceVariant = DarkSurface2,
    onSurfaceVariant = TextDim,
    outline = DarkBorder,
    outlineVariant = DarkBorderLight,
    surfaceContainer = DarkSurface2,
    surfaceContainerLow = DarkSheet,
    surfaceContainerHighest = DarkSelectedSurface,
    primaryContainer = Color(0xFF14233B),
  )

internal val LightColorScheme = lightColorScheme(
  primary = Color(0xFF1766CC), onPrimary = Color.White,
  secondary = Color(0xFF7040BA), tertiary = Color(0xFF945B00),
  background = Color(0xFFF1F5F4), onBackground = Color(0xFF1D2B32),
  surface = Color.White, onSurface = Color(0xFF1D2B32),
  surfaceVariant = Color(0xFFE9EFF0), onSurfaceVariant = Color(0xFF52656F),
  surfaceContainer = Color(0xFFEEF3F5),
  surfaceContainerLow = Color(0xFFF5F7F8),
  surfaceContainerHighest = Color.White,
  outline = Color(0xFFD7E0E4), outlineVariant = Color(0xFFCBD6DC),
  primaryContainer = Color(0xFFE3EFFF),
)

@Composable
fun YourHeatmapsTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  MaterialTheme(
    colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
    typography = Typography,
    content = content,
  )
}
