package com.example.yourheatmaps.ui

import android.Manifest
import android.hardware.Sensor
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.yourheatmaps.AppContainer
import com.example.yourheatmaps.sensors.*
import com.example.yourheatmaps.service.LocationTrackingService
import com.example.yourheatmaps.positioning.WalkCalibration
import com.example.yourheatmaps.theme.AppSurface
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SensorsSheet(container: AppContainer, onDismiss: () -> Unit) {
  val context = LocalContext.current
  val snapshot by container.sensorCoordinator.state.collectAsStateWithLifecycle()
  val hasTimedSteps = snapshot.sensors.any { it.capability.selected && it.capability.type == Sensor.TYPE_STEP_DETECTOR }
  val hasPressure = snapshot.sensors.any { it.capability.selected && it.capability.type == Sensor.TYPE_PRESSURE }
  val tracking by container.trackingActive.collectAsStateWithLifecycle()
  val scope = rememberCoroutineScope()
  var enabled by remember { mutableStateOf(container.sensorPreferences.enabled) }
  var activity by remember { mutableStateOf(container.sensorPreferences.activityEnabled) }
  var profile by remember { mutableStateOf(container.sensorPreferences.profile) }
  var message by remember { mutableStateOf<String?>(null) }
  var calibrationDialog by remember { mutableStateOf(false) }
  var distance by remember { mutableStateOf("") }
  var headingOffset by remember { mutableStateOf("0") }
  var walkStartSteps by remember { mutableStateOf<Long?>(null) }
  var walkEndSteps by remember { mutableStateOf<Long?>(null) }
  var calibrationSession by remember { mutableStateOf<String?>(null) }
  var diagnosticConsent by remember { mutableStateOf(false) }
  var exporting by remember { mutableStateOf(false) }
  val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
    if (uri != null) scope.launch {
      exporting = true
      try {
        withContext(Dispatchers.IO) {
          val samples = container.sensorCoordinator.diagnostics.snapshot(SystemClock.elapsedRealtimeNanos())
          check(samples.isNotEmpty())
          val stream = checkNotNull(context.contentResolver.openOutputStream(uri))
          stream.bufferedWriter().use { writer ->
            writer.write("{\"format\":\"heatmark-sensors-v1\",\"samples\":[")
            samples.forEachIndexed { index, sample ->
              if (index > 0) writer.write(",")
              writer.write("{\"type\":${sample.type},\"relativeNs\":${sample.relativeNs},\"accuracy\":${sample.accuracy},\"values\":[${sample.values.joinToString(",")}]}" )
            }
            writer.write("]}")
          }
        }
        message = "Diagnostic exported to the location you chose. It contains no GPS coordinates or radio identifiers."
      } catch (cancelled: CancellationException) { throw cancelled }
      catch (_: Exception) { message = "Export failed. The selected file may be incomplete; discard it and retry." }
      finally { exporting = false }
    }
  }
  LaunchedEffect(snapshot.sessionId) {
    if (calibrationSession != snapshot.sessionId) { walkStartSteps = null; walkEndSteps = null; calibrationDialog = false }
  }
  val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
    message = if (it) null else "Activity access is denied. GPS and separately enabled pose sensors still work."
    LocationTrackingService.refreshSensors(context)
  }
  fun refresh() { LocationTrackingService.refreshSensors(context) }
  fun change(block: () -> Unit) {
    try { block(); refresh() } catch (_: Exception) { message = "Couldn't save the sensor setting. Please try again." }
  }
  AtlasSheet("Sensors & tracking", "Device signals. Kept on your device.", onDismiss) {
      Text("Optional, experimental assistance. GPS history remains actual provider fixes. Sensors cannot guarantee room or millimeter accuracy.")
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Sensor assistance", Modifier.weight(1f))
        Switch(enabled, onCheckedChange = { value -> change {
          container.sensorPreferences.enabled = value; enabled = value
        } }, modifier = Modifier.semantics { contentDescription = "Sensor assistance" })
      }
      Text("Motion, orientation, pressure, light and proximity stay local. Raw readings are processed in bounded memory; only summaries and explicitly started relative paths are saved for 30 days.",
        style = MaterialTheme.typography.bodySmall)
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Activity & steps", Modifier.weight(1f))
        Switch(activity, onCheckedChange = { value -> change {
          container.sensorPreferences.activityEnabled = value; activity = value
          if (value && Build.VERSION.SDK_INT >= 29) launcher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
        } }, enabled = enabled, modifier = Modifier.semantics { contentDescription = "Activity and steps" })
      }
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Battery saver rates", Modifier.weight(1f))
        Switch(profile == BatteryProfile.SAVER, onCheckedChange = { value -> change {
          profile = if (value) BatteryProfile.SAVER else BatteryProfile.STANDARD
          container.sensorPreferences.profile = profile
        } }, enabled = enabled, modifier = Modifier.semantics { contentDescription = "Battery saver sensor rates" })
      }
      Text(when {
        !enabled -> "Assistance off. Inventory does not start recording."
        !tracking -> "Tracking paused. Start tracking on the map to collect."
        snapshot.batteryLimited -> "Lower sensor rates active (profile, battery or thermal limit)."
        snapshot.running -> "Recording real sensor readings. GPS stays at its existing cadence."
        else -> "Starting sensor assistance…"
      }, style = MaterialTheme.typography.bodySmall)
      Text("Motion: ${snapshot.motion.name.lowercase().replace('_',' ')} · ${snapshot.sessionSteps} session steps")
      Text("Phone compass: ${snapshot.headingDegrees?.let { format(it)+"° magnetic" } ?: "Unknown"} · carry: ${snapshot.carryHint}")
      Text("Phone pose: pitch ${snapshot.pitchDegrees?.let { format(it)+"°" } ?: "unknown"} · roll ${snapshot.rollDegrees?.let { format(it)+"°" } ?: "unknown"}",
        style = MaterialTheme.typography.bodySmall)
      Text("Relative height: ${snapshot.relativeHeightMeters?.let { format(it)+" m" } ?: "Uncalibrated / unavailable"} · floor: unknown")
      if (!hasPressure) Text("No pressure sensor is exposed by this device. Relative height is unavailable.",
        style = MaterialTheme.typography.bodySmall)
      OutlinedButton(enabled = snapshot.running && snapshot.pressureHpa != null && snapshot.motion == Motion.STATIONARY,
        onClick = { container.sensorCoordinator.zeroHeight(); message = "Pressure reference requested. Weather and ventilation can cause drift; this is not a floor number." }) {
        Text("Set current height reference")
      }
      HorizontalDivider()
      Text("Relative walking experiment", style = MaterialTheme.typography.titleMedium)
      if (!hasTimedSteps) Text("No timed-step detector is exposed by this device. Session totals can still use the step counter, but calibration and relative paths are unavailable. Counter totals are not converted into invented timed steps.",
        style = MaterialTheme.typography.bodySmall)
      Text("Use a measured straight route and hold the phone with its top pointing forward. Calibration is valid for 24 hours. Changing how you carry it invalidates the result. No estimated dots are added to the map.", style = MaterialTheme.typography.bodySmall)
      OutlinedButton(enabled = snapshot.running && activity && hasTimedSteps, onClick = {
        if (walkStartSteps == null) {
          walkStartSteps = snapshot.timedSteps; walkEndSteps = null; calibrationSession = snapshot.sessionId
          message = "Walk a known measured distance in this session, then finish calibration."
        } else {
          walkEndSteps = snapshot.timedSteps
          calibrationDialog = true
        }
      }) { Text(if (walkStartSteps == null) "Begin stride calibration" else "Finish measured walk") }
      if (walkStartSteps != null) TextButton(onClick = { walkStartSteps = null; walkEndSteps = null }) { Text("Cancel calibration") }
      OutlinedButton(enabled = snapshot.running && activity && hasTimedSteps, onClick = { container.sensorCoordinator.beginRelativeWalk() }) {
        Text("Start 30-second relative walk")
      }
      Text(snapshot.relativePathStatus, style = MaterialTheme.typography.bodySmall)
      snapshot.relativeEastMeters?.let {
        Text("Local magnetic-frame estimate: E ${format(it)} m · N ${format(snapshot.relativeNorthMeters ?: 0.0)} m\nGrowing uncertainty: ~${format(snapshot.relativeUncertaintyMeters ?: 0.0)} m (model estimate)")
      }
      HorizontalDivider()
      Text("Indoor positioning", style = MaterialTheme.typography.titleMedium)
      Text("Room unknown. No calibrated hardware provider is connected. Native UWB and Wi-Fi RTT support are checked separately from sensor inventory. BLE/Wi-Fi context never becomes an automatic room claim.", style = MaterialTheme.typography.bodySmall)
      RadioSettings(container)
      HorizontalDivider()
      Text("Device sensor inventory", style = MaterialTheme.typography.titleMedium)
      Text("Rates are requested, not guaranteed. On-change and one-shot sensors may wait quietly for a change. Other sensors are listed but not collected.", style = MaterialTheme.typography.bodySmall)
      if (snapshot.sensors.isEmpty()) Text("No sensors reported by this device.")
      snapshot.sensors.forEach { status ->
        val cap = status.capability
        Text(cap.name, style = MaterialTheme.typography.titleSmall)
        Text("${status.health.name.lowercase().replace('_',' ')} · age ${status.ageSeconds?.let { "${it}s" } ?: "—"}" +
          " · requested ${status.requestedHz?.let { "$it Hz" } ?: "on change"} · delivered ${status.deliveredHz}/last window\n" +
          "${cap.vendor} · type ${cap.type} · v${cap.version} · resolution ${cap.resolution}\n" +
          "${cap.powerMa} mA advertised · min delay ${cap.minDelayUs}µs · FIFO ${cap.fifoCount} · mode ${cap.reportingMode} · wake-up ${cap.wakeUp}",
          style = MaterialTheme.typography.bodySmall)
      }
      Text("Dropped observations: ${snapshot.droppedEvents}. A gap stops the relative-path experiment.", style = MaterialTheme.typography.bodySmall)
      Text("Optional diagnostic clip", style = MaterialTheme.typography.titleMedium)
      Text("Off by default. A clip keeps actual sensor readings in bounded memory for at most 10 minutes / 50MB, expires within 24 hours and disappears on process exit. Motion data can be sensitive. Export is only to a file you choose.", style = MaterialTheme.typography.bodySmall)
      OutlinedButton(enabled = snapshot.running, onClick = {
        if (snapshot.diagnosticActive) container.sensorCoordinator.stopDiagnostic() else diagnosticConsent = true
      }) { Text(if (snapshot.diagnosticActive) "Stop diagnostic capture" else "Capture sensor diagnostic…") }
      Text("${snapshot.diagnosticSamples} observations in memory", style = MaterialTheme.typography.bodySmall)
      OutlinedButton(enabled = snapshot.diagnosticSamples > 0 && !exporting, onClick = {
        container.sensorCoordinator.stopDiagnostic(); export.launch("heatmark-sensor-diagnostic.json")
      }) { Text("Export diagnostic") }
      TextButton(onClick = { container.sensorCoordinator.clearDiagnostic() }) { Text("Discard diagnostic") }
      OutlinedButton(onClick = {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
      }) { Text("Android permissions") }
      (message ?: snapshot.error)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
  }
  if (diagnosticConsent) AlertDialog(onDismissRequest = { diagnosticConsent = false },
    title = { Text("Capture real sensor readings?") },
    text = { Text("This is an optional local diagnostic, not normal history. No coordinates, network names or radio identifiers are included. You decide whether to export it.") },
    confirmButton = { TextButton(onClick = { container.sensorCoordinator.beginDiagnostic(); diagnosticConsent = false }) { Text("Capture") } },
    dismissButton = { TextButton(onClick = { diagnosticConsent = false }) { Text("Cancel") } })
  if (calibrationDialog) AlertDialog(onDismissRequest = { calibrationDialog = false },
    title = { Text("Measured walk calibration") },
    text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text("Recorded steps: ${(walkEndSteps ?: 0) - (walkStartSteps ?: 0)}. Enter the independently measured route distance, not a GPS estimate.")
      OutlinedTextField(distance, onValueChange = { distance = it }, label = { Text("Distance in meters") })
      OutlinedTextField(headingOffset, onValueChange = { headingOffset = it }, label = { Text("Phone-to-walk heading offset (°)") })
    } }, confirmButton = { TextButton(onClick = {
      val count = (walkEndSteps ?: 0) - (walkStartSteps ?: 0)
      val meters = distance.toDoubleOrNull()
      val offset = headingOffset.toDoubleOrNull()
      val value = if (count >= 10 && meters != null && meters.isFinite() && meters > 0 && offset != null)
        runCatching { WalkCalibration(meters/count, offset) }.getOrNull() else null
      if (value == null) message = "Use at least 10 measured steps, a stride of 0.2–1.5m and offset from −180° to 180°."
      else scope.launch {
        message = if (container.sensorCoordinator.calibrateWalk(value)) "Walk calibration saved locally." else "Calibration wasn't saved. Keep tracking active and retry."
        calibrationDialog = false; walkStartSteps = null; walkEndSteps = null
      }
    }) { Text("Save calibration") } }, dismissButton = { TextButton(onClick = { calibrationDialog = false }) { Text("Cancel") } })
}

private fun format(value: Double): String = String.format(Locale.US, "%.1f", value)
