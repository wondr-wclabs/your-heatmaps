package com.example.yourheatmaps.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.yourheatmaps.data.formatDwellDuration
import com.example.yourheatmaps.data.formatLocationAccuracy
import com.example.yourheatmaps.theme.*
import java.util.Locale

/** Same real state as the map; no preview values or second location/time source. */
@Composable
fun AtlasDwellCard(state: DwellUiState, movementDescription: String,
  onToggleTracking: () -> Unit, onNamePlace: () -> Unit, modifier: Modifier = Modifier,
  expanded: Boolean = true, onExpandedChange: (Boolean) -> Unit = {}) {
  var details by rememberSaveable { mutableStateOf(false) }
  val dragThreshold = with(LocalDensity.current) { 24.dp.toPx() }
  AtlasCard(modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth().pointerInput(expanded, onExpandedChange) {
      var travel = 0f
      detectVerticalDragGestures(onDragStart = { travel = 0f }, onDragEnd = {
        if (travel > dragThreshold) onExpandedChange(false)
        else if (travel < -dragThreshold) onExpandedChange(true)
      }, onVerticalDrag = { change, amount -> change.consume(); travel += amount })
    }, verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      Column(Modifier.weight(1f).heightIn(min = 48.dp).clickable { onExpandedChange(!expanded) }
        .semantics {
          contentDescription = if (expanded) "Collapse place details" else "Expand place details"
          stateDescription = if (expanded) "Expanded" else "Collapsed"
        }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(state.placeLabel, color=AppText,style=MaterialTheme.typography.titleMedium)
        Text(if (expanded) "Time here today · pull down to hide" else "Time here today · show details",
          color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
        Text(formatDwellDuration(state.dwellDurationMs), color = AppText,
          style = if (expanded) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineSmall)
      }
      AtlasControl(if (state.isTracking) "Pause tracking" else "Start tracking",
        if (state.isTracking) "pause" else "play", onClick = onToggleTracking)
    }
    AnimatedVisibility(expanded) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    if(state.checkingBoundary) Text("Checking the boundary · uncertain fixes don't add time",color=AppSecondaryText,
      style=MaterialTheme.typography.bodySmall)
    Text(state.currentLocation?.let { String.format(Locale.US, "%.6f, %.6f", it.latitude, it.longitude) }
      ?: "No location yet", color = AppSecondaryText, style = MaterialTheme.typography.bodyMedium)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically) {
      TextButton(onClick = { details = !details }, modifier = Modifier.weight(1f).heightIn(min = AtlasTokens.touchTarget)
        .semantics { stateDescription = if (details) "Expanded" else "Collapsed" }) {
        Text(if (details) "Hide details" else "Location details")
      }
      TextButton(onClick = onNamePlace, enabled = state.currentLocation != null,
        modifier = Modifier.weight(1f).heightIn(min = AtlasTokens.touchTarget)) { Text("Name this place") }
    }
    AnimatedVisibility(details) {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(formatLocationAccuracy(state.currentLocation), color = AppSecondaryText,
          style = MaterialTheme.typography.bodySmall)
        Text(movementDescription, color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
      }
    }
    }
    }
    HorizontalDivider(color = AppBorder)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically) {
      val status = when {
        !state.isTracking -> "Paused"
        state.currentLocation == null -> "Finding GPS"
        !state.locationIsFresh -> "GPS stale"
        state.checkingBoundary -> "Boundary uncertain"
        else -> "Location current"
      }
      Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(6.dp).background(if (state.isTracking && state.locationIsFresh)
          MaterialTheme.colorScheme.primary else AppSecondaryText, CircleShape))
        Text(status, color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
      }
      Text("Only on this device", Modifier.weight(1f), color = AppSecondaryText,
        style = MaterialTheme.typography.bodySmall, textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
  }
}
