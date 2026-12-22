package com.example.yourheatmaps.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.yourheatmaps.data.db.NamedPlaceEntity
import com.example.yourheatmaps.maps.*
import com.example.yourheatmaps.theme.*
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineMapsSheet(repository: OfflineMapRepository, state: OfflineMapsState,
  latitude: Double, longitude: Double, places: List<NamedPlaceEntity>, onDismiss: () -> Unit) {
  var radius by rememberSaveable { mutableIntStateOf(5) }
  var name by rememberSaveable { mutableStateOf("Map area") }
  var removing by remember { mutableStateOf<OfflineMapPack?>(null) }
  AtlasSheet("Offline maps", "Your places, even without a connection.", onDismiss) {
      Text("Tracking, history, sensors and named places work without internet. The included world overview is coarse; download an area first for street detail.", color = AppSecondaryText)
      AtlasGroup {
        AtlasToggleRow("Use downloaded maps only", "No map network requests while enabled.",
          state.offlineOnly, repository::setOfflineOnly)
      }
      Text(if (state.mapIsOffline) "Offline map mode · no map network requests" else "Online · map downloads available",
        color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
      Text("Downloads include detail through zoom 16 within their saved bounds; further zoom magnifies saved data. Keep Heatmark open until ready. Interrupted downloads keep progress and can be resumed. GPS fixes may take longer without internet and remain subject to reception.", color = AppSecondaryText,
        style = MaterialTheme.typography.bodySmall)
      if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
      state.error?.let { Text(it, color = AccentRed) }
      AtlasSectionLabel("Saved areas")
      if (!state.loading && state.packs.isEmpty()) AtlasCard(raised = true) {
        Text("No areas downloaded yet", style = MaterialTheme.typography.titleMedium)
        Text("Choose an area below for offline street detail. Your recorded history is already stored locally.",
          style = MaterialTheme.typography.bodyMedium, color = AppSecondaryText)
      }
      state.packs.forEach { pack ->
        AtlasCard {
        Text(pack.name, style = MaterialTheme.typography.titleMedium)
        Text("${when { pack.complete -> "Ready offline"; pack.downloading -> "Downloading"; else -> "Paused / incomplete" }} · ${mapBytes(pack.bytes)}",
          color = AppSecondaryText)
        if (!pack.complete) {
          pack.progress?.let { progress ->
            LinearProgressIndicator(progress = { progress.toFloat() }, modifier = Modifier.fillMaxWidth())
            Text("${(progress * 100).toInt()}% · ${pack.completedResources}/${pack.requiredResources} resources",
              style = MaterialTheme.typography.bodySmall, color = AppSecondaryText)
          } ?: Text("${pack.completedResources} resources saved · calculating total…", color = AppSecondaryText,
            style = MaterialTheme.typography.bodySmall)
        }
        pack.problem?.let { Text(it, color = AccentRed, style = MaterialTheme.typography.bodySmall) }
        Row {
          if (!pack.complete) TextButton(onClick = {
            if (pack.downloading) repository.pause(pack.id) else repository.resume(pack.id)
          }, enabled = pack.downloading || !state.mapIsOffline) {
            Text(if (pack.downloading) "Pause" else "Resume")
          }
          TextButton(onClick = { removing = pack }) { Text("Remove", color = AccentRed) }
        }
        }
      }
      AtlasSectionLabel("Download a local area")
      AtlasCard {
      Text("Downloads use internet and may use mobile data. Coverage is approximate square bounds around the selected radius.",
        style = MaterialTheme.typography.bodySmall, color = AppSecondaryText)
      OutlinedTextField(name, { name = it.take(80) }, label = { Text("Area name") }, singleLine = true,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
      AtlasSegments(listOf(1, 5, 10), radius, { "$it km" }, { radius = it }, Modifier.fillMaxWidth())
      Text(String.format(Locale.US, "Map center: %.4f, %.4f", latitude, longitude), color = AppSecondaryText,
        style = MaterialTheme.typography.bodySmall)
      val canDownload = !state.mapIsOffline && !state.loading && !state.creating && state.packs.size < MAX_MAP_PACKS
      Button(onClick = { repository.download(name, latitude, longitude, radius) }, enabled = canDownload && name.isNotBlank(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(if (state.creating) "Preparing download…" else "Download map center")
      }
      places.forEach { place ->
        OutlinedButton(onClick = { repository.download(place.name, place.latitude, place.longitude, radius) },
          enabled = canDownload, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Download around ${place.name}") }
      }
      }
      Text("${mapBytes(state.packs.sumOf { it.bytes })} saved · 250 MB per area, 1 GB total, up to 10 areas. Removing maps never removes your location history.",
        color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
      TextButton(onClick = repository::refresh) { Text("Refresh downloads") }
  }
  removing?.let { pack -> AlertDialog(onDismissRequest = { removing = null }, title = { Text("Remove ${pack.name} map?") },
    text = { Text("This removes only downloaded map coverage. Visits, paths and named places remain on your device.") },
    confirmButton = { TextButton(onClick = { repository.remove(pack.id); removing = null }) { Text("Remove", color = AccentRed) } },
    dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } }) }
}

private fun mapBytes(bytes: Long) = String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024))
