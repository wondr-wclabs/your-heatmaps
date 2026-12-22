package com.example.yourheatmaps.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.example.yourheatmaps.theme.*
import org.junit.Assert.*
import org.junit.Test

class AtlasFoundationTest {
  @Test fun bodyAndSecondaryTextMeetNormalTextContrastInBothAppearances() {
    listOf(LightColorScheme, DarkColorScheme).forEach { scheme ->
      listOf(scheme.background, scheme.surface, scheme.surfaceContainer,
        scheme.surfaceContainerLow, scheme.surfaceContainerHighest).forEach { surface ->
        assertTrue("Primary text on $surface must meet 4.5:1", contrast(scheme.onSurface, surface) >= 4.5)
        assertTrue("Secondary text on $surface must meet 4.5:1", contrast(scheme.onSurfaceVariant, surface) >= 4.5)
      }
    }
  }

  @Test fun geometryAndTabularReadoutFollowTheSharedContract() {
    assertEquals(48f, AtlasTokens.touchTarget.value)
    assertEquals(28f, AtlasTokens.cardRadius.value)
    assertEquals(32f, AtlasTokens.sheetRadius.value)
    assertEquals("tnum", Typography.displaySmall.fontFeatureSettings)
  }

  @Test fun actionTextAndFilledButtonsMeetNormalTextContrast() {
    listOf(LightColorScheme, DarkColorScheme).forEach { scheme ->
      listOf(scheme.background, scheme.surface, scheme.surfaceContainer, scheme.surfaceContainerLow).forEach { surface ->
        assertTrue("Action text on $surface must meet 4.5:1", contrast(scheme.primary, surface) >= 4.5)
      }
      assertTrue("Filled button label must meet 4.5:1", contrast(scheme.onPrimary, scheme.primary) >= 4.5)
    }
  }

  private fun contrast(a: Color, b: Color): Double {
    val first = a.luminance().toDouble()
    val second = b.luminance().toDouble()
    return (maxOf(first, second) + .05) / (minOf(first, second) + .05)
  }
}
