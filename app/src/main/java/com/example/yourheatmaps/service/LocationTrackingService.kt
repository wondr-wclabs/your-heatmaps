package com.example.yourheatmaps.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.example.yourheatmaps.MainActivity
import com.example.yourheatmaps.R
import com.example.yourheatmaps.YourHeatmapsApplication
import com.example.yourheatmaps.data.LiveLocation
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.withLock

class LocationTrackingService : LifecycleService() {

  private lateinit var fusedClient: FusedLocationProviderClient
  private var requestingUpdates = false
  private var trackingStartedAtMs: Long = 0L
  private var trackingStartedNs = 0L
  private var sessionGeneration = 0L
  private var assistanceSignature: String? = null
  private var notificationJob: Job? = null

  private val locationCallback =
    object : LocationCallback() {
      override fun onLocationResult(result: LocationResult) {
        val locations = result.locations.sortedBy { it.time }
        if (locations.isEmpty()) return

        val callbackGeneration = sessionGeneration
        lifecycleScope.launch {
          locations.forEach { location ->
            if (!requestingUpdates || !appContainer.trackingActive.value) return@launch
            if (!hasLocationPermission()) {
              failTracking(getString(R.string.tracking_permission_error))
              return@launch
            }

            // Cached pre-session fixes cannot establish a new stay; never relabel them as "now".
            val timestampMs = location.time
            if (location.elapsedRealtimeNanos < trackingStartedNs ||
              location.elapsedRealtimeNanos > SystemClock.elapsedRealtimeNanos() ||
              timestampMs < trackingStartedAtMs || timestampMs > System.currentTimeMillis() ||
              !com.example.yourheatmaps.data.validCoordinates(location.latitude, location.longitude)) return@forEach
            val accuracy = location.accuracy.takeIf { location.hasAccuracy() && it.isFinite() && it >= 0 }
            val liveLocation =
              LiveLocation(
                latitude = location.latitude,
                longitude = location.longitude,
                accuracyMeters = accuracy ?: Float.NaN,
                timestampMs = timestampMs,
              )

            try {
              appContainer.locationWriteMutex.withLock {
                if (!requestingUpdates || !appContainer.trackingActive.value ||
                  callbackGeneration != appContainer.trackingGeneration.get()) return@withLock
                repository.recordLocation(location.latitude, location.longitude, timestampMs, trackingStartedAtMs, accuracy)
                val presence = appContainer.placeHistory.record(liveLocation, trackingStartedAtMs)
                appContainer.placeNotifications.presence(presence, timestampMs)
                val previous = appContainer.currentLocation.value
                if (previous == null || timestampMs > previous.timestampMs) {
                  val distance = FloatArray(1)
                  previous?.let { android.location.Location.distanceBetween(it.latitude, it.longitude,
                    location.latitude, location.longitude, distance) }
                  val displaced = previous != null && previous.accuracyMeters.isFinite() && accuracy != null &&
                    distance[0] > previous.accuracyMeters + accuracy + 3
                  val speed = if (location.hasSpeed() && location.speed.isFinite() && location.speed >= 0 &&
                    (Build.VERSION.SDK_INT < 26 || !location.hasSpeedAccuracy() ||
                      location.speedAccuracyMetersPerSecond <= 0.5f)) location.speed.toDouble() else null
                  appContainer.sensorCoordinator.gps(location.elapsedRealtimeNanos, speed, displaced)
                  appContainer.currentLocation.value = liveLocation
                }
              }
            } catch (cancelled: CancellationException) {
              throw cancelled
            } catch (_: Exception) {
              failTracking(getString(R.string.tracking_storage_error))
              return@launch
            }
          }
        }
      }
    }

  private val repository
    get() = appContainer.locationRepository

  private val appContainer
    get() = (application as YourHeatmapsApplication).container

  override fun onCreate() {
    super.onCreate()
    try {
      fusedClient = LocationServices.getFusedLocationProviderClient(this)
    } catch (_: Exception) {
      failTracking(getString(R.string.tracking_start_error))
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    super.onStartCommand(intent, flags, startId)
    if (appContainer.deletingTrackingData.value || !appContainer.trackingPreferences.trackingRequested || !::fusedClient.isInitialized) {
      stopSelf()
      return START_NOT_STICKY
    }
    if (!hasLocationPermission()) {
      failTracking(getString(R.string.tracking_permission_error))
      return START_NOT_STICKY
    }
    startTracking()
    if (appContainer.trackingActive.value && intent?.action == ACTION_REFRESH_SENSORS) refreshAssistance()
    return START_STICKY
  }

  private fun startTracking() {
    if (requestingUpdates) return
    if (!hasLocationPermission()) {
      failTracking(getString(R.string.tracking_permission_error))
      return
    }

    appContainer.trackingError.value = null
    appContainer.currentLocation.value = null
    trackingStartedAtMs = System.currentTimeMillis()
    trackingStartedNs = SystemClock.elapsedRealtimeNanos()
    sessionGeneration = appContainer.trackingGeneration.incrementAndGet()

    try {
      becomeForeground()
      notificationJob?.cancel()
      notificationJob = lifecycleScope.launch {
        while (isActive) {
          delay(15_000)
          if (requestingUpdates) {
            // Notification permission may be revoked without revoking location permission.
            runCatching { NotificationManagerCompat.from(this@LocationTrackingService)
              .notify(NOTIFICATION_ID, placeNotification()) }
          }
        }
      }
      val request =
        LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, UPDATE_INTERVAL_MS)
          .setMinUpdateIntervalMillis(MIN_UPDATE_INTERVAL_MS)
          .setWaitForAccurateLocation(true)
          .setMaxUpdateDelayMillis(0)
          .build()
      requestingUpdates = true
      val requestGeneration = sessionGeneration
      fusedClient
        .requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
        .addOnSuccessListener {
          if (requestingUpdates && appContainer.trackingPreferences.trackingRequested &&
            appContainer.trackingGeneration.get() == requestGeneration) {
            appContainer.trackingActive.value = true
            refreshAssistance(force = true)
          }
        }
        .addOnFailureListener {
          if (requestingUpdates && appContainer.trackingGeneration.get() == requestGeneration) {
            failTracking(getString(R.string.tracking_start_error))
          }
        }
    } catch (_: SecurityException) {
      failTracking(getString(R.string.tracking_start_error))
    } catch (_: RuntimeException) {
      failTracking(getString(R.string.tracking_start_error))
    }
  }

  private fun failTracking(message: String) {
    appContainer.finishTracking()
    if (::fusedClient.isInitialized) {
      runCatching { fusedClient.removeLocationUpdates(locationCallback) }
    }
    requestingUpdates = false
    appContainer.trackingGeneration.incrementAndGet()
    appContainer.sensorCoordinator.stop()
    appContainer.radioCollector.stop()
    assistanceSignature = null
    trackingStartedAtMs = 0L
    appContainer.trackingActive.value = false
    appContainer.currentLocation.value = null
    appContainer.trackingError.value = message
    stopForeground()
    stopSelf()
  }

  private fun stopTracking() {
    assistanceSignature = null
    persistFinalDwell()
    if (::fusedClient.isInitialized) {
      runCatching { fusedClient.removeLocationUpdates(locationCallback) }
    }
    requestingUpdates = false
    trackingStartedAtMs = 0L
    appContainer.trackingActive.value = false
    stopForeground()
  }

  private fun refreshAssistance(force: Boolean = false) {
    val sensors = appContainer.sensorPreferences
    val radios = appContainer.radioPreferences
    val activityGranted = Build.VERSION.SDK_INT < 29 || ContextCompat.checkSelfPermission(this,
      Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
    val scanGranted = Build.VERSION.SDK_INT < 31 || ContextCompat.checkSelfPermission(this,
      Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
    val fineGranted = ContextCompat.checkSelfPermission(this,
      Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val signature = listOf(sensors.enabled, sensors.activityEnabled, sensors.profile, activityGranted,
      radios.wifiEnabled, radios.bleEnabled, radios.beaconService, scanGranted, fineGranted).joinToString("|")
    if (!force && signature == assistanceSignature &&
      (!sensors.enabled || appContainer.sensorCoordinator.state.value.error == null)) return
    assistanceSignature = signature
    appContainer.sensorCoordinator.start()
    appContainer.radioCollector.start()
  }

  private fun persistFinalDwell() {
    appContainer.finishTracking()
  }

  private fun becomeForeground() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          getString(R.string.tracking_notification_channel_name),
          NotificationManager.IMPORTANCE_LOW,
        )
      channel.description = getString(R.string.tracking_notification_channel_description)
      NotificationManagerCompat.from(this).createNotificationChannel(channel)
    }

    val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
    } else { 0 }
    ServiceCompat.startForeground(this, NOTIFICATION_ID, placeNotification(), type)
  }

  private fun placeNotification(): Notification {
    val place = appContainer.placeHistory.currentContext.value
    val now = System.currentTimeMillis()
    val content = currentPlaceNotification(place,now,appContainer.trackingActive.value)
    val public = NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_tracking).setContentTitle("Heatmark")
      .setContentText("Location service is active").setOngoing(true).build()
    val contentIntent =
      PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    return NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_tracking)
        .setContentTitle(content.title)
        .setContentText(content.text)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setPublicVersion(public)
        .setOngoing(true)
        .setContentIntent(contentIntent)
        .setOnlyAlertOnce(true)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .build()

  }

  private fun stopForeground() {
    notificationJob?.cancel()
    notificationJob = null
    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
  }

  override fun onDestroy() {
    stopTracking()
    super.onDestroy()
  }

  private fun hasLocationPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
      PackageManager.PERMISSION_GRANTED ||
      ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

  companion object {
    private const val UPDATE_INTERVAL_MS = 5_000L
    private const val MIN_UPDATE_INTERVAL_MS = 2_000L
    private const val CHANNEL_ID = "location_tracking"
    private const val NOTIFICATION_ID = 1
    private const val ACTION_START = "com.example.yourheatmaps.action.START_TRACKING"
    private const val ACTION_REFRESH_SENSORS = "com.example.yourheatmaps.action.REFRESH_SENSORS"

    fun refreshSensors(context: Context) {
      val container = (context.applicationContext as YourHeatmapsApplication).container
      if (container.trackingActive.value) context.startService(Intent(context, LocationTrackingService::class.java)
        .setAction(ACTION_REFRESH_SENSORS))
      else container.sensorCoordinator.refreshInventory()
    }

    fun start(context: Context, userInitiated: Boolean = true) {
      val appContext = context.applicationContext
      if ((appContext as? YourHeatmapsApplication)?.container?.deletingTrackingData?.value == true) return
      try {
        if (userInitiated) TrackingPreferences(appContext).trackingRequested = true
        if (!TrackingPreferences(appContext).trackingRequested) return
        ContextCompat.startForegroundService(
          appContext,
          Intent(appContext, LocationTrackingService::class.java).setAction(ACTION_START),
        )
      } catch (_: Exception) {
        val application = appContext as? YourHeatmapsApplication
        application?.container?.let { container ->
          container.trackingActive.value = false
          container.currentLocation.value = null
          container.trackingError.value = appContext.getString(R.string.tracking_start_error)
        }
      }
    }

    fun stop(context: Context): Boolean {
      val appContext = context.applicationContext
      val application = appContext as? YourHeatmapsApplication
      try {
        TrackingPreferences(appContext).trackingRequested = false
      } catch (_: Exception) {
        application?.container?.trackingError?.value = "Couldn't save the pause. Please try again."
        return false
      }
      application?.container?.let { container ->
        container.finishTracking()
        container.trackingError.value = null
      }
      appContext.stopService(Intent(appContext, LocationTrackingService::class.java))
      return true
    }
  }
}
