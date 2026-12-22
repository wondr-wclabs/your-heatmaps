package com.example.yourheatmaps.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.yourheatmaps.YourHeatmapsApplication
import com.example.yourheatmaps.data.LiveLocation
import com.example.yourheatmaps.data.formatDwellDuration
import com.example.yourheatmaps.service.LocationTrackingService
import com.example.yourheatmaps.theme.AccentBlue
import com.example.yourheatmaps.theme.AccentRed
import com.example.yourheatmaps.theme.AppBackground
import com.example.yourheatmaps.theme.AppBorder
import com.example.yourheatmaps.theme.AppSurface
import com.example.yourheatmaps.theme.AppSecondaryText
import com.example.yourheatmaps.theme.AppMutedText
import com.example.yourheatmaps.theme.AppText
import java.util.Locale

@Composable
fun DwellScreen(
  modifier: Modifier = Modifier,
  viewModel: DwellViewModel = dwellViewModel(),
) {
  val context = LocalContext.current
  val application = context.applicationContext as YourHeatmapsApplication
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  var permissions by remember { mutableStateOf(context.locationPermissions()) }
  val lifecycleOwner = LocalLifecycleOwner.current

  val foregroundPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
      permissions = context.locationPermissions()
      if (permissions.hasLocation) {
        application.container.initialTrackingStartAttempted.value = true
        application.container.trackingError.value = null
        LocationTrackingService.start(context)
      }
    }
  val backgroundPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
      permissions = context.locationPermissions()
    }
  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
      permissions = context.locationPermissions()
    }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        permissions = context.locationPermissions()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(permissions.hasLocation) {
    if (permissions.hasLocation && application.container.trackingPreferences.trackingRequested &&
      !application.container.initialTrackingStartAttempted.value) {
      application.container.initialTrackingStartAttempted.value = true
      LocationTrackingService.start(context)
    }
  }

  fun requestForegroundAccess() {
    val requestedPermissions = buildList {
      add(Manifest.permission.ACCESS_FINE_LOCATION)
      add(Manifest.permission.ACCESS_COARSE_LOCATION)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        add(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
    foregroundPermissionLauncher.launch(requestedPermissions.toTypedArray())
  }

  fun startTracking() {
    application.container.initialTrackingStartAttempted.value = true
    application.container.trackingError.value = null
    LocationTrackingService.start(context)
  }

  fun requestBackgroundAccess() {
    when {
      Build.VERSION.SDK_INT == Build.VERSION_CODES.Q -> {
        backgroundPermissionLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
      }
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
        context.startActivity(
          Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        )
      }
    }
  }

  Column(
    modifier =
      modifier
        .fillMaxSize()
        .background(AppBackground)
        .statusBarsPadding()
        .navigationBarsPadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 24.dp),
    verticalArrangement = Arrangement.spacedBy(18.dp),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
      Text(
        text = "HEATMARK",
        color = AccentBlue,
        style = MaterialTheme.typography.labelMedium,
        letterSpacing = 2.sp,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text = "Dwell time",
        color = AppText,
        style = MaterialTheme.typography.displaySmall,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text = "Total elapsed time at your current location for today",
        color = AppMutedText,
        style = MaterialTheme.typography.bodyMedium,
      )
    }

    Text(
      text = state.dateText,
      color = AppSecondaryText,
      style = MaterialTheme.typography.titleMedium,
    )

    Card(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(24.dp),
      colors = CardDefaults.cardColors(containerColor = AppSurface),
      border = BorderStroke(1.dp, AppBorder),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "Time spent at this location today",
          color = AppSecondaryText,
          style = MaterialTheme.typography.bodyMedium,
        )
        Text(
          text = formatDwellDuration(state.dwellDurationMs),
          color = AppText,
          fontSize = 48.sp,
          lineHeight = 54.sp,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = if (state.isTracking) "Updating live while tracking" else "Stored locally on this device",
          color = AppMutedText,
          style = MaterialTheme.typography.bodySmall,
        )
      }
    }

    if (!permissions.hasLocation) {
      InlineActionCard(
        title = "Location access needed",
        message = "Allow foreground location so Heatmark can record the time you spend at your current location. Your history stays on this device.",
        actionLabel = "Allow location",
        onAction = ::requestForegroundAccess,
        actionColor = AccentBlue,
      )
    } else if (state.trackingError != null) {
      InlineActionCard(
        title = "Tracking error",
        message = state.trackingError.orEmpty(),
        actionLabel = "Retry",
        onAction = ::startTracking,
        actionColor = AccentRed,
      )
    } else {
      TrackingStatusCard(
        isTracking = state.isTracking,
        onAction = {
          if (state.isTracking) LocationTrackingService.stop(context) else startTracking()
        },
      )
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      permissions.hasLocation &&
      !permissions.hasNotifications
    ) {
      InlineActionCard(
        title = "Notifications are off",
        message = "Allow notifications so Android can show the ongoing foreground-service status.",
        actionLabel = "Allow notifications",
        onAction = {
          notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        },
        actionColor = AccentBlue,
        outlined = true,
      )
    }

    if (permissions.hasLocation &&
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
      !permissions.hasBackground
    ) {
      InlineActionCard(
        title = "Keep tracking in the background",
        message = "Background location access lets the foreground service continue when Heatmark is not open. Android may require approval in system settings.",
        actionLabel = "Allow background",
        onAction = ::requestBackgroundAccess,
        actionColor = AccentBlue,
        outlined = true,
      )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(
        text = "This is your current location",
        color = AppSecondaryText,
        style = MaterialTheme.typography.labelMedium,
        letterSpacing = 1.sp,
      )
      Text(
        text = formatLocation(state.currentLocation),
        color = AppText,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
      )
      state.currentLocation?.let { location ->
        if (location.accuracyMeters.isFinite()) {
          Text(
            text = String.format(Locale.US, "Accuracy: %.0f m", location.accuracyMeters),
            color = AppMutedText,
            style = MaterialTheme.typography.bodySmall,
          )
        }
      }
    }

    Spacer(Modifier.height(4.dp))
  }
}

@Composable
private fun TrackingStatusCard(isTracking: Boolean, onAction: () -> Unit) {
  InlineActionCard(
    title = if (isTracking) "Tracking live" else "Tracking paused",
    message = if (isTracking) {
      "The duration above is based on the latest location sample."
    } else {
      "Start tracking to include live elapsed time at your current location."
    },
    actionLabel = if (isTracking) "Stop" else "Start",
    onAction = onAction,
    actionColor = if (isTracking) AccentRed else AccentBlue,
  )
}

@Composable
private fun InlineActionCard(
  title: String,
  message: String,
  actionLabel: String,
  onAction: () -> Unit,
  actionColor: Color,
  outlined: Boolean = false,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = AppSurface),
    border = BorderStroke(1.dp, AppBorder),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = title,
        color = AppText,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = message,
        color = AppMutedText,
        style = MaterialTheme.typography.bodySmall,
      )
      if (outlined) {
        OutlinedButton(
          onClick = onAction,
          border = BorderStroke(1.dp, actionColor),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = actionColor),
        ) {
          Text(actionLabel)
        }
      } else {
        Button(
          onClick = onAction,
          colors = ButtonDefaults.buttonColors(containerColor = actionColor),
        ) {
          Text(actionLabel)
        }
      }
    }
  }
}

@Composable
private fun dwellViewModel(): DwellViewModel {
  val application = LocalContext.current.applicationContext as YourHeatmapsApplication
  return viewModel {
    DwellViewModel(
      locationRepository = application.container.locationRepository,
      trackingActive = application.container.trackingActive,
      currentLocation = application.container.currentLocation,
      trackingError = application.container.trackingError,
      namedPlaceRepository = application.container.namedPlaceRepository,
    )
  }
}

private data class LocationPermissions(
  val hasLocation: Boolean,
  val hasBackground: Boolean,
  val hasNotifications: Boolean,
)

private fun Context.locationPermissions(): LocationPermissions =
  LocationPermissions(
    hasLocation = hasLocationPermission(),
    hasBackground =
      Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
          PackageManager.PERMISSION_GRANTED,
    hasNotifications =
      Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED,
  )

private fun Context.hasLocationPermission(): Boolean =
  ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
    PackageManager.PERMISSION_GRANTED ||
    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
      PackageManager.PERMISSION_GRANTED

private fun formatLocation(location: LiveLocation?): String =
  if (location == null) {
    "Waiting for a location fix"
  } else {
    String.format(Locale.US, "%.5f, %.5f", location.latitude, location.longitude)
  }
