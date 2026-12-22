package com.example.yourheatmaps.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.yourheatmaps.maps.PlaceCatalogRepository
import com.example.yourheatmaps.theme.AppSecondaryText
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaceCatalogSheet(repository: PlaceCatalogRepository, latitude: Double, longitude: Double, onDismiss: () -> Unit) {
  val status by repository.status.collectAsStateWithLifecycle()
  val coverage by repository.observeCoverage().collectAsStateWithLifecycle(initialValue = emptyList())
  var name by remember { mutableStateOf("Local places") }
  var radius by remember { mutableIntStateOf(1) }
  var confirmClear by remember { mutableStateOf(false) }
  val scope=rememberCoroutineScope()
  AtlasSheet("Place names & boundaries", "Real map data. Local, offline matching.", onDismiss) {
    Text("Download around the map center. This sends only the requested area to OpenStreetMap's public Overpass service, never your recorded history. Street-map downloads are separate.", color=AppSecondaryText)
    Text("Automatic visit names need a named mapped boundary, or a uniquely named POI inside a mapped building. A point alone is labelled Near, not an inferred building visit. Missing map data stays unidentified.", color=AppSecondaryText)
    OutlinedTextField(name, { name=it.take(60) }, label={ Text("Area label") }, singleLine=true,
      enabled=!status.busy, modifier=Modifier.fillMaxWidth())
    AtlasSegments(listOf(1,5),radius,{ "$it km" },{ if (!status.busy) radius=it },Modifier.fillMaxWidth())
    Button(onClick={ scope.launch { repository.download(name,latitude,longitude,radius) } },
      enabled=!status.busy && name.isNotBlank(),modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
      Text(if(status.busy) "Downloading…" else "Download this area")
    }
    status.error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
    status.result?.let { Text(it,color=AppSecondaryText) }
    Text("Manual downloads only, up to 10 areas; wait a minute between requests. Public-service availability and OSM coverage vary. Offline matching needs no connection once data is saved.", color=AppSecondaryText)
    if(coverage.isEmpty()) Text("No place-data areas downloaded yet.",color=AppSecondaryText)
    coverage.forEach { area -> AtlasCard {
      Text(area.name,style=MaterialTheme.typography.titleMedium)
      Text("Downloaded ${DateFormat.getDateInstance().format(Date(area.downloadedAt))}",color=AppSecondaryText)
    } }
    if(coverage.isNotEmpty()) TextButton(onClick={ confirmClear=true },enabled=!status.busy,
      modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text("Remove downloaded place data") }
  }
  if(confirmClear) AlertDialog(onDismissRequest={ confirmClear=false },title={ Text("Remove place downloads?") },
    text={ Text("Saved personal places, street maps and recorded history remain. Future identification falls back to saved radii until place data is downloaded again.") },
    confirmButton={ TextButton(onClick={ scope.launch { repository.clear(); confirmClear=false } }) { Text("Remove") } },
    dismissButton={ TextButton(onClick={ confirmClear=false }) { Text("Cancel") } })
}
