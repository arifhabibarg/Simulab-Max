package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val SimulubLightColorScheme = lightColorScheme(
  primary = SimulubEmerald,
  onPrimary = Color.White,
  primaryContainer = SimulubEmeraldLight,
  onPrimaryContainer = SimulubEmeraldDark,
  secondary = Color(0xFF37474F),
  onSecondary = Color.White,
  background = SimulubCanvasBg,
  onBackground = SimulubTextPrimary,
  surface = Color.White,
  onSurface = SimulubTextPrimary,
  surfaceVariant = SimulubTopBarBg,
  onSurfaceVariant = SimulubTextSecondary,
  error = SimulubAlertRed,
  onError = Color.White,
)

@Composable
fun SimulubTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = SimulubLightColorScheme,
    typography = Typography,
    content = content,
  )
}
