package com.example.yourheatmaps.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.yourheatmaps.data.HeatRange
import com.example.yourheatmaps.data.LiveLocation
import com.example.yourheatmaps.theme.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AtlasComponentsTest {
  @get:Rule val compose = createComposeRule()

  @Test fun rangeHasSingleSelectedTabAndUpdatesOnTap() {
    compose.setContent {
      YourHeatmapsTheme {
        var selected by remember { mutableStateOf(HeatRange.TODAY) }
        AtlasSegments(HeatRange.entries, selected, { it.label }, { selected = it }, Modifier.width(280.dp))
      }
    }
    compose.onNodeWithText("Today").assertIsSelected().assertHeightIsAtLeast(48.dp)
    compose.onNodeWithText("7 days").assertIsNotSelected().performClick().assertIsSelected()
    compose.onNodeWithText("Today").assertIsNotSelected()
    compose.onNodeWithText("All time").performClick().assertIsSelected()
    compose.onAllNodes(isSelected()).assertCountEquals(1)
  }

  @Test fun wholeToggleRowIsOneAccessibleSwitch() {
    compose.setContent {
      YourHeatmapsTheme {
        var checked by remember { mutableStateOf(false) }
        AtlasToggleRow("Recorded visit areas", "Real recorded history.", checked, { checked = it })
      }
    }
    compose.onAllNodes(isToggleable()).assertCountEquals(1)
    compose.onNodeWithText("Recorded visit areas").assertIsOff().assertHeightIsAtLeast(48.dp)
      .performClick().assertIsOn()
  }

  @Test fun roundControlsKeepTargetsLabelsAndDisabledState() {
    var taps = 0
    compose.setContent {
      YourHeatmapsTheme {
        Row {
          AtlasControl("Locate me", "locate", enabled = false, onClick = { taps++ })
          AtlasControl("Map layers", "layers", onClick = { taps++ })
        }
      }
    }
    compose.onNodeWithContentDescription("Locate me").assertIsNotEnabled()
      .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    compose.onNodeWithContentDescription("Map layers").assertIsEnabled().performClick()
    compose.runOnIdle { assertEquals(1, taps) }
  }

  @Test fun dwellDetailsExpandWithoutChangingTrackingAndEmptyStateCannotNamePlace() {
    var toggleCount = 0
    compose.setContent {
      YourHeatmapsTheme {
        AtlasDwellCard(DwellUiState(), "Movement paused", { toggleCount++ }, {})
      }
    }
    compose.onNodeWithText("No location yet").assertIsDisplayed()
    compose.onNodeWithText("Paused").assertIsDisplayed()
    compose.onNodeWithText("Name this place").assertIsNotEnabled()
    compose.onNodeWithText("Movement paused").assertDoesNotExist()
    compose.onNodeWithText("Location details").performClick()
    compose.onNodeWithText("Movement paused").assertIsDisplayed()
    compose.onNodeWithText("Hide details").performClick()
    compose.onNodeWithText("Movement paused").assertDoesNotExist()
    compose.runOnIdle { assertEquals(0, toggleCount) }
    compose.onNodeWithContentDescription("Start tracking").performClick()
    compose.runOnIdle { assertEquals(1, toggleCount) }
  }

  @Test fun largeTextDwellCardRetainsMeasuredCoordinatesAndStaleStatus() {
    compose.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.5f)) {
        YourHeatmapsTheme(darkTheme = true) {
          // Explicit fixture is test-only; runtime only receives repository state.
          AtlasDwellCard(DwellUiState(currentLocation = LiveLocation(1.234567, 2.345678, 20f, 1L),
            isTracking = true, locationIsFresh = false, dwellDurationMs = 7_200_000L),
            "Movement unknown · waiting for fresh GPS", {}, {})
        }
      }
    }
    compose.onNodeWithText("1.234567, 2.345678").assertIsDisplayed()
    compose.onNodeWithText("GPS stale").assertIsDisplayed()
    compose.onNodeWithContentDescription("Pause tracking").assertIsDisplayed()
    compose.onNodeWithText("Name this place").assertIsEnabled()
  }

  @Test fun sheetOffersExplicitDismissAndScrollsToLastAction() {
    val visible = mutableStateOf(true)
    compose.setContent {
      YourHeatmapsTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          if (visible.value) AtlasSheet("Map layers", "A clear picture.", { visible.value = false }) {
            repeat(20) { Text("Layer explanation $it") }
            AtlasActionRow("Last action", "Still reachable.", onClick = {})
          } else Text("Map returned")
        }
      }
    }
    compose.onNodeWithText("Last action").performScrollTo().assertIsDisplayed()
    compose.onNodeWithContentDescription("Close Map layers").assertIsDisplayed().performClick()
    compose.onNodeWithText("Map returned").assertIsDisplayed()
  }

  @Test fun bottomPanelTapsAndVerticalDragsKeepPauseAccessible() {
    var trackingTaps = 0
    compose.setContent {
      YourHeatmapsTheme {
        var expanded by remember { mutableStateOf(false) }
        AtlasDwellCard(DwellUiState(isTracking = true, dwellDurationMs = 60_000), "Movement unknown",
          { trackingTaps++ }, {}, expanded = expanded, onExpandedChange = { expanded = it })
      }
    }
    compose.onNodeWithText("No location yet").assertDoesNotExist()
    compose.onNodeWithContentDescription("Pause tracking").assertIsDisplayed()
    compose.onNodeWithContentDescription("Expand place details").performClick()
    compose.onNodeWithText("No location yet").assertIsDisplayed()
    compose.onNodeWithContentDescription("Collapse place details").performTouchInput { swipeDown() }
    compose.onNodeWithContentDescription("Expand place details").assertIsDisplayed()
    compose.onNodeWithText("No location yet").assertDoesNotExist()
    compose.onNodeWithContentDescription("Expand place details").performTouchInput { swipeUp() }
    compose.onNodeWithText("No location yet").assertIsDisplayed()
    compose.onNodeWithContentDescription("Pause tracking").performClick()
    compose.runOnIdle { assertEquals(1, trackingTaps) }
  }
}
