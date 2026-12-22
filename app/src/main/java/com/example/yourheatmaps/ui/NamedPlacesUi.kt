package com.example.yourheatmaps.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.yourheatmaps.data.db.NamedPlaceEntity
import com.example.yourheatmaps.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun NamedPlaceEditor(place: NamedPlaceEntity, onDismiss: () -> Unit,
  onSave: suspend (NamedPlaceEntity) -> Unit) {
  var name by remember(place) { mutableStateOf(place.name) }
  var radius by remember(place) { mutableStateOf(place.radiusMeters.toInt().toString()) }
  var area by remember(place) { mutableStateOf(place.placeType == "area") }
  var mappedBuilding by remember(place) { mutableStateOf(place.useMappedBuilding) }
  var error by remember { mutableStateOf<String?>(null) }
  var saving by remember { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  AlertDialog(onDismissRequest = { if (!saving) onDismiss() },
    title = { Text(if (place.id == 0L) "Name this place" else "Edit place") },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("House, School, Work or Gym — choose your own name. This labels an area, not a GPS-detected room.",
          style = MaterialTheme.typography.bodySmall, color = AppSecondaryText)
        OutlinedTextField(value = name, onValueChange = { name = it.take(60) },
          label = { Text("Place name") }, singleLine = true, enabled = !saving,
          modifier = Modifier.fillMaxWidth())
        AtlasToggleRow("Larger area / campus", "Keeps area context when you enter a smaller place inside it.", area,
          { if (!saving) area = it })
        if (!area) AtlasToggleRow("Use mapped building", "Uses a downloaded real building containing this center. Otherwise uses your radius.",
          mappedBuilding, { if (!saving) mappedBuilding = it })
        OutlinedTextField(value = radius, onValueChange = { radius = it }, label = { Text("Radius in meters (25–1000)") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true, enabled = !saving, modifier = Modifier.fillMaxWidth())
        Text(String.format(Locale.US, "Center: %.6f, %.6f", place.latitude, place.longitude),
          color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
        Text("Nearby or overlapping boundaries may be ambiguous. The reported GPS accuracy must fit inside one place before its name is estimated.",
          color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
        error?.let { Text(it, color = AccentRed, style = MaterialTheme.typography.bodySmall) }
      }
    }, confirmButton = {
      TextButton(enabled = !saving && name.isNotBlank(), onClick = {
        scope.launch {
          saving = true
          error = null
          try {
            val parsed = radius.toDoubleOrNull() ?: throw IllegalArgumentException("Enter a radius in meters.")
            onSave(place.copy(name = name, radiusMeters = parsed, placeType = if (area) "area" else "place",
              useMappedBuilding = mappedBuilding))
            onDismiss()
          } catch (cancelled: CancellationException) {
            throw cancelled
          } catch (failure: Exception) {
            error = if (failure is IllegalArgumentException) failure.message else "Couldn't save this place. Please try again."
          } finally { saving = false }
        }
      }) { Text(if (saving) "Saving…" else "Save place") }
    }, dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("Cancel") } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NamedPlacesSheet(places: List<NamedPlaceEntity>, onDismiss: () -> Unit,
  onEdit: (NamedPlaceEntity) -> Unit, onDelete: (NamedPlaceEntity) -> Unit,
  onShowMap: (NamedPlaceEntity) -> Unit = {}) {
  AtlasSheet("Your named places", "Familiar places. Your own names.", onDismiss) {
      if (places.isEmpty()) Text("No places named yet. Tap a recorded dot or use ‘Name this place’ at your location.", color = AppSecondaryText)
      else Text("Tap a place to rename it or change its boundary. Removing a name does not remove visits.", color = AppSecondaryText)
      places.forEach { place ->
        AtlasCard {
          Surface(onClick = { onEdit(place) }, color = androidx.compose.ui.graphics.Color.Transparent,
            modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(place.name, color = AppText, style = MaterialTheme.typography.titleMedium)
            Text(String.format(Locale.US, "%.6f, %.6f · %.0fm radius", place.latitude, place.longitude, place.radiusMeters),
              color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
            }
          }
          TextButton(onClick = { onShowMap(place) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Show on map") }
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { onEdit(place) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Edit place") }
            TextButton(onClick = { onDelete(place) }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Remove", color = AccentRed)
            }
          }
        }
      }
  }
}
