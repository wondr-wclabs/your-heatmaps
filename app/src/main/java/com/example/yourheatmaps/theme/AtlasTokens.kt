package com.example.yourheatmaps.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Quiet Atlas geometry. Screen layouts may grow with Android font and display scaling. */
object AtlasTokens {
  val screenInset = 20.dp
  val cardRadius = 28.dp
  val groupRadius = 22.dp
  val sheetRadius = 32.dp
  val touchTarget = 48.dp
  val iconSize = 22.dp
  val cardPadding = 20.dp
  const val transitionMillis = 240
}

val AtlasSelectedSurface: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerHighest
val AtlasSheetBackground: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerLow
