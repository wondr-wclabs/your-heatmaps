package com.example.yourheatmaps.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.yourheatmaps.YourHeatmapsApplication
import com.example.yourheatmaps.data.HeatCell
import com.example.yourheatmaps.data.HeatRange
import com.example.yourheatmaps.data.formatDwellDuration
import com.example.yourheatmaps.service.LocationTrackingService
import com.example.yourheatmaps.data.GridCell
import com.example.yourheatmaps.data.formatLocationAccuracy
import com.example.yourheatmaps.data.matchNamedPlace
import com.example.yourheatmaps.data.db.NamedPlaceEntity
import com.example.yourheatmaps.data.GpsMovement
import com.example.yourheatmaps.data.PlaceResolver
import com.example.yourheatmaps.sensors.Motion
import kotlinx.coroutines.CancellationException
import com.example.yourheatmaps.theme.*
import kotlinx.coroutines.launch
import java.util.Locale

private val Spectrum = DwellSpectrum.map { Color(it.toColorInt()) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(sharedController: HeatmarkMapController? = null, onOpenHistory: () -> Unit = {}) {
  val context = LocalContext.current
  val app = context.applicationContext as YourHeatmapsApplication
  val model: DwellViewModel = viewModel {
    DwellViewModel(app.container.locationRepository, app.container.trackingActive,
      app.container.currentLocation, app.container.trackingError, app.container.namedPlaceRepository,
      placeContext=app.container.placeHistory.currentContext)
  }
  val state by model.uiState.collectAsStateWithLifecycle()
  val sensors by app.container.sensorCoordinator.state.collectAsStateWithLifecycle()
  val offlineRepository = app.container.offlineMaps
  val offlineMaps by offlineRepository.state.collectAsStateWithLifecycle()
  val catalog by app.container.placeCatalog.catalog.collectAsStateWithLifecycle()
  val placeContext by app.container.placeHistory.currentContext.collectAsStateWithLifecycle()
  val resolvedPlaces = remember(catalog, state.namedPlaces) { PlaceResolver(catalog.orEmpty()).candidates(state.namedPlaces) }
  val darkTheme = isSystemInDarkTheme()
  val controller = remember(sharedController) { (sharedController ?: HeatmarkMapController()).apply {
    setMapStyle(offlineMaps.styleFor(cameraLatitude, cameraLongitude, cameraZoom))
  } }
  val density = LocalDensity.current
  var mapSize by remember { mutableStateOf(IntSize.Zero) }
  var headerHeight by remember { mutableIntStateOf(0) }
  var bottomChromeHeight by remember { mutableIntStateOf(0) }
  var hasLocation by remember { mutableStateOf(context.hasMapLocation()) }
  var requested by rememberSaveable { mutableStateOf(false) }
  var settings by rememberSaveable { mutableStateOf(false) }
  var backgroundAccess by remember { mutableStateOf(context.hasBackgroundMapLocation()) }
  var resumeAfterBoot by remember { mutableStateOf(app.container.trackingPreferences.resumeAfterBoot) }
  var placesSheet by rememberSaveable { mutableStateOf(false) }
  var sensorsSheet by rememberSaveable { mutableStateOf(false) }
  var offlineSheet by rememberSaveable { mutableStateOf(false) }
  var catalogSheet by rememberSaveable { mutableStateOf(false) }
  var placeEditor by remember { mutableStateOf<NamedPlaceEntity?>(null) }
  var placeToRemove by remember { mutableStateOf<NamedPlaceEntity?>(null) }
  var actionError by remember { mutableStateOf<String?>(null) }
  var layers by rememberSaveable { mutableStateOf(false) }
  var confirmDelete by remember { mutableStateOf(false) }
  var selectedCell by remember { mutableStateOf<HeatCell?>(null) }
  var selectedPlace by remember { mutableStateOf<NamedPlaceEntity?>(null) }
  var summaryExpanded by rememberSaveable { mutableStateOf(false) }
  var arrivalAlerts by remember { mutableStateOf(app.container.placeNotifications.arrivals) }
  var dailyRecap by remember { mutableStateOf(app.container.placeNotifications.dailyRecap) }
  var reportMinutes by remember { mutableIntStateOf(app.container.placeNotifications.reportMinutes) }
  var reportToday by remember { mutableStateOf(app.container.placeNotifications.todaySoFar) }
  var notificationAllowed by remember { mutableStateOf(app.container.placeNotifications.canNotify()) }
  val scope = rememberCoroutineScope()
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
    hasLocation = context.hasMapLocation()
    if (hasLocation) {
      app.container.initialTrackingStartAttempted.value = true
      LocationTrackingService.start(context)
    }
  }
  val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
    notificationAllowed = app.container.placeNotifications.canNotify()
  }
  DisposableEffect(lifecycle) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        hasLocation = context.hasMapLocation()
        backgroundAccess = context.hasBackgroundMapLocation()
        notificationAllowed = app.container.placeNotifications.canNotify()
        LocationTrackingService.refreshSensors(context)
      }
    }
    lifecycle.addObserver(observer)
    onDispose { lifecycle.removeObserver(observer) }
  }
  LaunchedEffect(hasLocation) {
    if (hasLocation && app.container.trackingPreferences.trackingRequested &&
      !app.container.initialTrackingStartAttempted.value) {
      app.container.initialTrackingStartAttempted.value = true
      LocationTrackingService.start(context)
    }
  }
  LaunchedEffect(darkTheme) { controller.setDarkTheme(darkTheme) }
  val mapStyle = offlineMaps.styleFor(controller.cameraLatitude, controller.cameraLongitude, controller.cameraZoom)
  LaunchedEffect(mapStyle) { controller.setMapStyle(mapStyle) }
  LaunchedEffect(resolvedPlaces, placeContext.place, state.locationIsFresh) {
    controller.setPlaceContext(resolvedPlaces, placeContext.place?.takeIf { state.locationIsFresh })
  }
  LaunchedEffect(state.heatCells, state.currentLocation, state.locationIsFresh, state.namedPlaces,
    state.movementTrail, controller.loaded) {
    controller.update(state.heatCells, state.currentLocation, state.locationIsFresh, state.namedPlaces,
      state.movementTrail.dots)
  }
  SideEffect {
    controller.onCellTap = { selectedCell = it }
    controller.onPlaceTap = { selectedPlace = it; controller.selectPlace(it.id) }
  }
  fun toggleTracking() {
    when {
      !hasLocation -> {
        val activity = context as? Activity
        if (requested && activity != null &&
          !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_FINE_LOCATION)) {
          context.openHeatmarkSettings()
        } else {
          requested = true
          launcher.launch(buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
          }.toTypedArray())
        }
      }
      state.isTracking -> LocationTrackingService.stop(context)
      else -> {
        app.container.initialTrackingStartAttempted.value = true
        LocationTrackingService.start(context)
      }
    }
  }

  Box(Modifier.fillMaxSize().background(AppBackground).onSizeChanged { mapSize = it }) {
    HeatmarkMap(controller, Modifier.fillMaxSize())
    Column(Modifier.align(Alignment.TopCenter).fillMaxWidth()
      .heightIn(max = with(density) { mapSize.height.coerceAtLeast(1).toDp() * .4f })
      .onSizeChanged { headerHeight = it.height }
      .verticalScroll(rememberScrollState())
      .statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 26.dp)) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).background(AppSurface.copy(alpha = .94f), RoundedCornerShape(20.dp))
          .padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Text("Heatmark", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Normal),
            fontFamily = NType82, color = AppText)
          Text("Your time, mapped.", style = MaterialTheme.typography.bodySmall, color = AppSecondaryText)
        }
        Spacer(Modifier.width(12.dp))
        MapControl("Place history", "history", onClick = onOpenHistory)
        Spacer(Modifier.width(8.dp))
        MapControl("Settings", "settings", onClick = { settings = true })
      }
      Spacer(Modifier.height(16.dp))
      AtlasSegments(HeatRange.entries, state.range, { it.label }, model::selectRange,
        Modifier.widthIn(max = 280.dp).fillMaxWidth())
    }
    val availableMapHeight = with(density) { (mapSize.height - headerHeight - bottomChromeHeight).coerceAtLeast(0).toDp() }
    val controls: @Composable () -> Unit = {
      MapControl("Reset north and tilt", "compass", rotation = controller.bearing.toFloat(),
        onClick = controller::north)
      MapControl("Map layers", "layers", onClick = { layers = true })
      MapControl("Locate me", "locate", enabled = state.currentLocation != null,
        onClick = controller::locate)
      MapControl("Zoom in", "plus", onClick = { controller.zoom(1.0) })
      MapControl("Zoom out", "minus", onClick = { controller.zoom(-1.0) })
    }
    if (availableMapHeight >= 280.dp) {
      Column(Modifier.align(Alignment.TopEnd).padding(end = 16.dp,
        top = with(density) { headerHeight.toDp() }),
        verticalArrangement = Arrangement.spacedBy(8.dp)) { controls() }
    } else {
      Row(Modifier.align(Alignment.TopEnd).padding(end = 16.dp,
        top = with(density) { headerHeight.toDp() }),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) { controls() }
    }
    if (!controller.loaded && controller.error == null) {
      Surface(Modifier.align(Alignment.Center), color = AppSurface, shape = CircleShape) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          CircularProgressIndicator(Modifier.size(16.dp), color = AppSecondaryText, strokeWidth = 2.dp)
          Text("Loading map…", color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
        }
      }
    }
    val summaryMaxHeight = with(density) {
      minOf(mapSize.height.coerceAtLeast(1).toDp() * .56f,
        (mapSize.height - headerHeight).coerceAtLeast(1).toDp() - 64.dp).coerceAtLeast(1.dp)
    }
    Column(Modifier.align(Alignment.BottomCenter).widthIn(max = 440.dp).fillMaxWidth()
      .heightIn(max = summaryMaxHeight)
      .onSizeChanged { bottomChromeHeight = it.height }
      .navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
      val error = controller.error ?: state.trackingError
      if (offlineMaps.mapIsOffline) {
        val coverage = offlineMaps.covering(controller.cameraLatitude, controller.cameraLongitude, controller.cameraZoom)
        Surface(color = AppSurface, shape = RoundedCornerShape(12.dp)) {
          TextButton(onClick = { offlineSheet = true }) {
            Text(if (coverage == null) "Offline · overview only here. Download street detail." else
              "Offline · ${coverage.name} detail within saved bounds", style = MaterialTheme.typography.bodySmall)
          }
        }
      }
      if (error != null) {
        Surface(color = AppSurface, shape = RoundedCornerShape(12.dp)) {
          Row(Modifier.padding(start = 12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(error, Modifier.weight(1f), color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { if (controller.error != null) controller.retry() else toggleTracking() }) {
              Text("Retry")
            }
          }
        }
      }
      Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(color = AppSurface, shape = CircleShape, shadowElevation = 2.dp) {
          Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Less", color = AppSecondaryText, style = MaterialTheme.typography.labelSmall)
            Spectrum.forEachIndexed { index, color ->
              Box(Modifier.size((5 + index * 2).dp).background(color, CircleShape))
            }
            Text("More time", color = AppSecondaryText, style = MaterialTheme.typography.labelSmall)
          }
        }
      }
      AtlasDwellCard(state, movementDescription = when {
                !state.isTracking -> "Movement paused"
                !state.locationIsFresh -> "Movement unknown · waiting for fresh GPS"
                sensors.running && sensors.motion == Motion.WALKING -> "Walking · sensor estimate"
                sensors.running && sensors.motion == Motion.MOVING_UNKNOWN -> "Moving · sensor estimate"
                state.movementTrail.latestFixAtMs == state.currentLocation?.timestampMs &&
                  state.movementTrail.latestMovement == GpsMovement.MOVING -> "Moving · GPS displacement"
                state.movementTrail.latestMovement == GpsMovement.NO_CLEAR_DISPLACEMENT -> "No clear GPS movement"
                else -> "Movement unknown · GPS uncertainty"
              }, onToggleTracking = ::toggleTracking, onNamePlace = {
            state.currentLocation?.let { location ->
              placeEditor = matchNamedPlace(location, state.namedPlaces) ?: NamedPlaceEntity(
                name = "", latitude = location.latitude, longitude = location.longitude,
                radiusMeters = if (location.accuracyMeters.isFinite())
                  (location.accuracyMeters.toDouble() * 2).coerceIn(50.0, 1000.0) else 100.0)
            }
          }, expanded = summaryExpanded, onExpandedChange = { summaryExpanded = it })
      if (!hasLocation || state.heatCells.isEmpty()) {
        Text(when {
          !hasLocation -> "Allow location to leave your first mark."
          state.isTracking -> "Your map will fill as real visits are recorded."
          else -> "Start tracking to leave your first mark."
        },
          modifier = Modifier.fillMaxWidth(), color = AppSecondaryText,
          textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
      }
      }
      TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW,
        "https://www.openstreetmap.org/copyright".toUri())) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), contentPadding = PaddingValues(4.dp)) {
        Text("© OpenStreetMap · OpenFreeMap · OpenMapTiles", color = AppSecondaryText,
          textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall)
      }
    }
  }
  if (layers) {
    AtlasSheet("Map layers", "A little detail. A clear picture.", onDismiss = { layers = false }) {
        AtlasGroup {
          AtlasToggleRow("Recorded visit areas", "Your time, shown as halftone circles.", controller.showHeat,
            { controller.toggleHeat() })
          AtlasDivider()
          AtlasToggleRow("Movement path dots", "Actual GPS fixes with clear displacement.", controller.showTrails,
            { controller.toggleTrails() })
          AtlasDivider()
          AtlasToggleRow("Halftone geography", "A quiet texture over the basemap.", controller.showTexture,
            { controller.toggleTexture() })
        }
        AtlasSectionLabel("How to read your map")
        AtlasCard(raised = true) {
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("<15m", "15–60m", "1–2h", "2–4h", "4h+").forEachIndexed { index, label ->
              Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size((7 + index * 2).dp).background(Spectrum[index], CircleShape))
                Text(label, color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
              }
            }
          }
          Text("Dot size and color represent recorded time.", color = AppSecondaryText,
            style = MaterialTheme.typography.bodySmall)
        }
        Text("Each dotted circle is one approximate 110m visit area. Its halftone dots are a visual symbol, not extra GPS fixes. Blue path dots are actual measurements with clear displacement; no route is guessed between them.",
          color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
        Text("Paths use up to the latest 50,000 stored fixes in this range, retained for 30 days. Older visits keep their area history but cannot reconstruct a path. Pauses, missing/poor accuracy and gaps break movement evidence.",
          color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
        Text("To keep the map responsive, at most 1,000 visit areas and 10,000 recent path fixes are drawn in the visible viewport. Zoom in to explore a smaller area. Stored history is not reduced.",
          color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
    }
  }
  if (settings) {
    AtlasSheet("Your map, privately", "Your history belongs to you.", onDismiss = { settings = false }) {
        AtlasCard(raised = true) {
          Text("Only on this device", style = MaterialTheme.typography.titleMedium, color = AppText)
          Text("Location history is saved locally. Map tiles are downloaded from OpenFreeMap; your recorded history is never uploaded.",
            color = AppSecondaryText, style = MaterialTheme.typography.bodyMedium)
        }
        AtlasSectionLabel("Your map")
        AtlasGroup {
          AtlasActionRow("Place history", "Your daily visits and time by place.", "history",
            onClick = { settings = false; onOpenHistory() })
          AtlasDivider()
          AtlasActionRow("Named places", "Give familiar places a name.", onClick = { settings = false; placesSheet = true })
          AtlasDivider()
          AtlasActionRow("Offline maps", "Download detail for places you know.", "download",
            onClick = { settings = false; offlineSheet = true })
          AtlasDivider()
          AtlasActionRow("Offline place names & boundaries", "Identify real mapped places without uploading your history.", "download",
            onClick = { settings = false; catalogSheet = true })
          AtlasDivider()
          AtlasActionRow("Sensors & tracking", "Local motion and device diagnostics.", "compass",
            onClick = { settings = false; sensorsSheet = true })
        }
        AtlasSectionLabel("Recording")
        AtlasGroup {
          AtlasToggleRow("Resume tracking after reboot", "After restart and first unlock, if Android allows it.",
            checked = resumeAfterBoot, onCheckedChange = { enabled ->
            try {
              app.container.trackingPreferences.resumeAfterBoot = enabled
              resumeAfterBoot = enabled
            } catch (_: Exception) { actionError = "Couldn't save your restart preference." }
          })
          AtlasDivider()
          AtlasActionRow("Manage permissions", "Background location and notifications.", "settings", onClick = context::openHeatmarkSettings)
        }
        Text(when {
          !resumeAfterBoot -> "Automatic reboot recovery is off."
          !hasLocation -> "Allow location first, then choose ‘Allow all the time’ in Android settings."
          !backgroundAccess -> "Reboot setup needed: choose ‘Allow all the time’ for location in Android settings."
          !app.container.trackingPreferences.trackingRequested -> "Tracking is paused. Start recording to enable reboot recovery."
          else -> "Ready to resume after restart and first unlock. Force-stop and battery restrictions can still prevent tracking."
        }, color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
        Text("Room detection requires calibrated indoor-positioning hardware. Phone GPS does not identify rooms.",
          color = AppSecondaryText, style = MaterialTheme.typography.bodySmall)
        AtlasSectionLabel("Notifications")
        AtlasGroup {
          AtlasToggleRow("Place arrivals", "Repeated accurate fixes inside a saved or downloaded mapped boundary.", arrivalAlerts, { value ->
            try { app.container.placeNotifications.arrivals = value; arrivalAlerts = value }
            catch (_: Exception) { actionError = "Couldn't save the arrival setting." }
          })
          AtlasDivider()
          AtlasToggleRow("Daily report", "Your places and travel time. Android may delay delivery.", dailyRecap, { value ->
            try { app.container.placeNotifications.dailyRecap = value; dailyRecap = value }
            catch (_: Exception) { actionError = "Couldn't save the recap setting." }
          })
          AtlasDivider()
          AtlasActionRow("Report time", String.format(LocalConfiguration.current.locales[0], "%02d:%02d · device local time", reportMinutes/60, reportMinutes%60), "history", onClick = {
            android.app.TimePickerDialog(context, { _, hour, minute ->
              try {
                app.container.placeNotifications.reportMinutes = hour*60+minute
                reportMinutes = hour*60+minute
              } catch (_: Exception) { actionError = "Couldn't save your report time." }
            }, reportMinutes/60, reportMinutes%60, android.text.format.DateFormat.is24HourFormat(context)).show()
          })
          AtlasDivider()
          AtlasToggleRow("Today so far", if (reportToday) "Report stops at your chosen time, even if delivery is delayed." else "Report covers the previous completed day.", reportToday, { value ->
            try { app.container.placeNotifications.todaySoFar = value; reportToday = value }
            catch (_: Exception) { actionError = "Couldn't save the report period." }
          })
          AtlasDivider()
          AtlasActionRow("Notification permissions", if (notificationAllowed) "Manage alert channels in Android settings." else "Android notifications are blocked.", "settings", onClick = {
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
              notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            else context.openHeatmarkSettings()
          })
        }
        if(reportToday && reportMinutes==0) Text("At midnight, Today so far is an empty day. Choose an evening time, or turn Today so far off for yesterday's complete report.",
          color=AppSecondaryText,style=MaterialTheme.typography.bodySmall)
        AtlasSectionLabel("Your data")
        AtlasGroup {
          AtlasActionRow("Delete location history", "Removes visits, names and measurements. Pauses recording.",
            icon = "minus", destructive = true, onClick = { confirmDelete = true })
        }
    }
  }
  if (confirmDelete) {
    AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("Delete location history?") },
      text = { Text("All visits, precise measurements, named places, sensor summaries and calibrations on this device will be removed. Tracking will pause.") },
      confirmButton = { TextButton(onClick = {
        if (!LocationTrackingService.stop(context)) {
          actionError = "Couldn't pause recording safely. Your history has not been deleted."
        } else scope.launch {
          // Wait for the final service write before clearing the database.
          try {
            app.container.deleteTrackingData()
            confirmDelete = false
            settings = false
          } catch (cancelled: CancellationException) { throw cancelled }
          catch (_: Exception) { actionError = "Couldn't delete your history. It has not been fully removed." }
        }
      }) { Text("Delete", color = AccentRed) } },
      dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } })
  }
  if (sensorsSheet) SensorsSheet(app.container, onDismiss = { sensorsSheet = false })
  if (catalogSheet) PlaceCatalogSheet(app.container.placeCatalog, controller.cameraLatitude, controller.cameraLongitude,
    onDismiss = { catalogSheet = false })
  if (offlineSheet) OfflineMapsSheet(offlineRepository, offlineMaps,
    controller.cameraLatitude, controller.cameraLongitude, state.namedPlaces, onDismiss = { offlineSheet = false })
  selectedCell?.let { selected ->
    val cell = state.heatCells.find { it.cell == selected.cell } ?: selected
    AlertDialog(onDismissRequest = { selectedCell = null }, title = { Text("Time in this visit area") },
      text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(formatDwellDuration(cell.durationMs), style = MaterialTheme.typography.headlineMedium)
        Text(String.format(Locale.US, "%.3f, %.3f", cell.cell.lat, cell.cell.lng))
        Text("${state.range.label} · approximately 110m grid", color = AppSecondaryText)
        Text("The circular dot cluster represents this area's aggregate time, not a surveyed property boundary or proof you visited every dot.", color = AppSecondaryText)
        val anchor = cell.lastLocation ?: state.currentLocation?.takeIf {
          GridCell.from(it.latitude, it.longitude) == cell.cell
        }
        anchor?.let {
          Text(String.format(Locale.US, "Latest measured fix: %.6f, %.6f", it.latitude, it.longitude), color = AppSecondaryText)
          Text(formatLocationAccuracy(it), color = AppSecondaryText)
          matchNamedPlace(it, state.namedPlaces)?.let { place -> Text("Near ${place.name} · GPS estimate") }
        } ?: Text("Older history contains only this grid center, not precise original coordinates.", color = AppSecondaryText)
        TextButton(onClick = {
          placeEditor = anchor?.let { matchNamedPlace(it, state.namedPlaces) } ?: NamedPlaceEntity(
            name = "", latitude = anchor?.latitude ?: cell.cell.lat,
            longitude = anchor?.longitude ?: cell.cell.lng, radiusMeters = 100.0)
          selectedCell = null
        }) { Text("Name this place") }
      } }, confirmButton = { TextButton(onClick = { selectedCell = null }) { Text("Done") } })
  }
  if (placesSheet) NamedPlacesSheet(state.namedPlaces, onDismiss = { placesSheet = false },
    onEdit = { placeEditor = it; placesSheet = false }, onDelete = { placeToRemove = it },
    onShowMap = { controller.focusPlace(it); selectedPlace = it; placesSheet = false })
  selectedPlace?.let { original ->
    val place = state.namedPlaces.find { it.id == original.id }
    if (place == null) { LaunchedEffect(Unit) { selectedPlace = null; controller.selectPlace(null) } }
    else AtlasSheet(place.name, if (resolvedPlaces.find { it.id == place.id }?.boundaryJson != null) "Downloaded mapped building boundary" else
      "Saved ${if (place.placeType == "area") "area" else "place"} · ${place.radiusMeters.toInt()}m radius", onDismiss = {
      selectedPlace = null; controller.selectPlace(null)
    }) {
      Text("The map and place timer use the same boundary. Mapped geometry is an OSM estimate; a radius is your chosen area, not a surveyed building. GPS cannot prove room-level presence.", color = AppSecondaryText)
      Text(String.format(Locale.US, "Center: %.6f, %.6f", place.latitude, place.longitude), color = AppSecondaryText)
      AtlasGroup {
        AtlasActionRow("Edit name and boundary", "Adjust the radius from 25m to 1km.", onClick = {
          selectedPlace = null; controller.selectPlace(null); placeEditor = place
        })
        AtlasDivider()
        AtlasActionRow("Place history", "See confirmed stays and time spent.", "history", onClick = {
          selectedPlace = null; controller.selectPlace(null); onOpenHistory()
        })
      }
    }
  }
  placeEditor?.let { place ->
    NamedPlaceEditor(place, onDismiss = { placeEditor = null }, onSave = model::savePlace)
  }
  placeToRemove?.let { place ->
    AlertDialog(onDismissRequest = { placeToRemove = null }, title = { Text("Remove ${place.name}?") },
      text = { Text("Only this place name and boundary will be removed. Recorded visits will stay.") },
      confirmButton = { TextButton(onClick = { scope.launch {
        try { model.deletePlace(place.id); placeToRemove = null }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { actionError = "Couldn't remove this place. Please try again." }
      } }) { Text("Remove", color = AccentRed) } },
      dismissButton = { TextButton(onClick = { placeToRemove = null }) { Text("Cancel") } })
  }
  actionError?.let { message -> AlertDialog(onDismissRequest = { actionError = null },
    title = { Text("Couldn't complete this action") }, text = { Text(message) },
    confirmButton = { TextButton(onClick = { actionError = null }) { Text("OK") } }) }
}

@Composable
private fun MapControl(label: String, icon: String, active: Boolean = false, enabled: Boolean = true,
  rotation: Float = 0f, onClick: () -> Unit) {
  AtlasControl(label, icon, active, enabled, rotation, onClick)
}

private fun Context.hasMapLocation() = ContextCompat.checkSelfPermission(this,
  Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
  ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

private fun Context.openHeatmarkSettings() {
  startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
    Uri.fromParts("package", packageName, null)))
}

private fun Context.hasBackgroundMapLocation(): Boolean = Build.VERSION.SDK_INT < 29 ||
  ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
