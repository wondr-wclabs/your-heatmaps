package com.example.yourheatmaps.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.yourheatmaps.AppContainer
import com.example.yourheatmaps.service.LocationTrackingService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun RadioSettings(container: AppContainer) {
  val context = LocalContext.current
  val state by container.radioCollector.state.collectAsStateWithLifecycle()
  var wifi by remember { mutableStateOf(container.radioPreferences.wifiEnabled) }
  var ble by remember { mutableStateOf(container.radioPreferences.bleEnabled) }
  var service by remember { mutableStateOf(container.radioPreferences.beaconService) }
  var label by remember { mutableStateOf("") }
  var message by remember { mutableStateOf<String?>(null) }
  var saving by remember { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
    LocationTrackingService.refreshSensors(context)
  }
  fun permissions(bluetooth: Boolean) {
    launcher.launch(buildList {
      add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
      if (bluetooth && Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_SCAN)
    }.toTypedArray())
  }
  Text("Native UWB: ${if (state.uwbSupported) "supported" else "unavailable"} · Wi-Fi RTT: ${if (state.rttSupported) "supported" else "unavailable"}",
    style = MaterialTheme.typography.bodySmall)
  Text("Optional radio context", style = MaterialTheme.typography.titleSmall)
  Text("Independent opt-in. Only configured service-advertising BLE beacons are scanned. Wi-Fi identifiers are salted and hashed locally; network names are never stored. Surveys are experimental context, not room detection.", style = MaterialTheme.typography.bodySmall)
  Row(verticalAlignment = Alignment.CenterVertically) {
    Text("Passive Wi-Fi context", Modifier.weight(1f))
    Switch(wifi, onCheckedChange = { value ->
      try {
        container.radioPreferences.wifiEnabled = value; wifi = value
        if (value) permissions(false)
        LocationTrackingService.refreshSensors(context)
      } catch (_: Exception) { message = "Couldn't save Wi-Fi opt-in." }
    }, modifier = Modifier.semantics { contentDescription = "Passive Wi-Fi context" })
  }
  Text("${state.wifiStatus} · ${state.freshWifiSignals} fresh signals", style = MaterialTheme.typography.bodySmall)
  if (wifi) {
    OutlinedButton(onClick = { message = if (container.radioCollector.requestWifiSurveyScan())
      "Scan requested; wait for fresh results." else "No scan started. Check tracking, precise-location access, Wi-Fi and system throttling." }) { Text("Request survey scan") }
    OutlinedTextField(label, onValueChange = { label = it.take(60) }, label = { Text("Survey context label") }, singleLine = true)
    OutlinedButton(enabled = !saving && state.freshWifiSignals >= 3 && label.isNotBlank(), onClick = {
      scope.launch {
        saving = true
        try { message = if (container.radioCollector.survey(label)) "Fingerprint saved on this device. Validate it on a separate walk."
          else "Couldn't survey: need three fresh signals and active tracking." }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { message = "Couldn't save the survey." }
        finally { saving = false }
      }
    }) { Text("Save local fingerprint") }
  }
  Text("Experimental matching context: ${state.experimentalContext ?: "unknown"}", style = MaterialTheme.typography.bodySmall)
  OutlinedTextField(service, onValueChange = { service = it }, label = { Text("Configured beacon service UUID") }, singleLine = true)
  OutlinedButton(onClick = {
    try { container.radioPreferences.beaconService = service.trim(); LocationTrackingService.refreshSensors(context)
      message = "Beacon filter saved. This requires a beacon that advertises that service UUID." }
    catch (_: Exception) { message = "Enter a valid service UUID; an ordinary Bluetooth tag may not advertise one." }
  }) { Text("Save beacon filter") }
  Row(verticalAlignment = Alignment.CenterVertically) {
    Text("Configured BLE beacon context", Modifier.weight(1f))
    Switch(ble, onCheckedChange = { value ->
      try {
        container.radioPreferences.bleEnabled = value; ble = value
        if (value) permissions(true)
        LocationTrackingService.refreshSensors(context)
      } catch (_: Exception) { message = "Couldn't save Bluetooth opt-in." }
    }, modifier = Modifier.semantics { contentDescription = "Configured BLE beacon context" })
  }
  Text("${state.bleStatus}${state.beaconRssi?.let { " · $it dBm" } ?: ""}", style = MaterialTheme.typography.bodySmall)
  message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}
