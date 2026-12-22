package com.example.yourheatmaps.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import kotlin.math.roundToInt

// Quiet Atlas dark foundations; screens read the semantic scheme below.
val DarkBg = Color(0xFF09090B)
val DarkSurface = Color(0xFF222D35)
val DarkSurface2 = Color(0xFF253139)
val DarkSheet = Color(0xFF18242D)
val DarkSelectedSurface = Color(0xFF435159)
val DarkBorder = Color(0x12FFFFFF) // rgba(255,255,255,0.07)
val DarkBorderLight = Color(0x24FFFFFF) // rgba(255,255,255,0.14)

val TextPrimary = Color(0xFFEEF0F4)
val TextMuted = Color(0xFF64748B)
val TextDim = Color(0xFFC0CAD0)
val TextSecondary = Color(0xFFDDE2EA)

val AccentBlue = Color(0xFF3B82F6)
val AccentPurple = Color(0xFF7C3AED)
val AccentGreen = Color(0xFF10B981)
val AccentOrange = Color(0xFFF59E0B)
val AccentRed = Color(0xFFCE3426)

// Semantic UI tokens. Every screen/sheet reads the active system-following scheme.
val AppBackground: Color @Composable get() = MaterialTheme.colorScheme.background
val AppSurface: Color @Composable get() = MaterialTheme.colorScheme.surface
val AppRaisedSurface: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainer
val AppBorder: Color @Composable get() = MaterialTheme.colorScheme.outline
val AppBorderStrong: Color @Composable get() = MaterialTheme.colorScheme.outlineVariant
val AppText: Color @Composable get() = MaterialTheme.colorScheme.onSurface
val AppSecondaryText: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
val AppMutedText: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

// Heat scale color stops: 0.0 = low/green -> 1.0 = high/red
private val COLOR_STOPS =
  listOf(
    0.00f to Triple(74, 186, 72),
    0.28f to Triple(158, 198, 68),
    0.52f to Triple(228, 194, 50),
    0.74f to Triple(218, 112, 46),
    1.00f to Triple(206, 52, 38),
  )

fun heatColor(intensity: Float, alpha: Float = 1f): Color {
  val clamped = intensity.coerceIn(0f, 1f)
  for (i in 1 until COLOR_STOPS.size) {
    val (prevStop, prevRgb) = COLOR_STOPS[i - 1]
    val (curStop, curRgb) = COLOR_STOPS[i]
    if (clamped <= curStop) {
      val t = (clamped - prevStop) / (curStop - prevStop)
      val r = (prevRgb.first + (curRgb.first - prevRgb.first) * t).roundToInt()
      val g = (prevRgb.second + (curRgb.second - prevRgb.second) * t).roundToInt()
      val b = (prevRgb.third + (curRgb.third - prevRgb.third) * t).roundToInt()
      return Color(red = r, green = g, blue = b, alpha = (alpha * 255).roundToInt())
    }
  }
  return Color(red = 206, green = 52, blue = 38, alpha = (alpha * 255).roundToInt())
}
