package com.example.yourheatmaps

import android.app.Application
import android.content.Context
import com.example.yourheatmaps.data.DefaultLocationRepository
import com.example.yourheatmaps.data.LiveLocation
import com.example.yourheatmaps.data.LocationRepository
import com.example.yourheatmaps.data.NamedPlaceRepository
import com.example.yourheatmaps.service.TrackingPreferences
import com.example.yourheatmaps.data.db.HeatmapDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.room.withTransaction
import com.example.yourheatmaps.sensors.SensorPreferences
import com.example.yourheatmaps.sensors.TrackingCoordinator
import java.util.concurrent.atomic.AtomicLong
import com.example.yourheatmaps.positioning.RadioPreferences
import com.example.yourheatmaps.positioning.RadioContextCollector

class AppContainer(context: Context) {
  val offlineMaps by lazy { com.example.yourheatmaps.maps.OfflineMapRepository(context.applicationContext) }
  val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  val locationWriteMutex = Mutex()
  val deletingTrackingData = MutableStateFlow(false)
  val deletionGeneration = AtomicLong()
  val database: HeatmapDatabase = HeatmapDatabase.build(context)
  val locationRepository: LocationRepository = DefaultLocationRepository(database.locationVisitDao())
  val placeCatalog = com.example.yourheatmaps.maps.PlaceCatalogRepository(database.contextDao(),applicationScope)
  val placeHistory = com.example.yourheatmaps.data.PlaceHistoryRepository(database.placeStayDao(),
    database.locationVisitDao(), database.namedPlaceDao(),database.contextDao(),placeCatalog)
  val placeNotifications = com.example.yourheatmaps.service.PlaceNotifications(context.applicationContext)
  val namedPlaceRepository = NamedPlaceRepository(database.namedPlaceDao(), locationWriteMutex,
    canWrite = { !deletingTrackingData.value }, writeGeneration = { deletionGeneration.get() })
  val trackingPreferences = TrackingPreferences(context)
  val sensorPreferences = SensorPreferences(context)
  val sensorCoordinator = TrackingCoordinator(context.applicationContext, database.sensorDao(), applicationScope, sensorPreferences)
  val radioPreferences = RadioPreferences(context)
  val radioCollector = RadioContextCollector(context.applicationContext, database.radioDao(), applicationScope, radioPreferences)
  val trackingGeneration = AtomicLong()
  val trackingActive = MutableStateFlow(false)
  val currentLocation = MutableStateFlow<LiveLocation?>(null)
  val trackingError = MutableStateFlow<String?>(null)
  val initialTrackingStartAttempted = MutableStateFlow(false)
  var finalTrackingWrite: Job? = null
    private set

  fun finishTracking() {
    trackingGeneration.incrementAndGet()
    sensorCoordinator.stop()
    radioCollector.stop()
    if (!trackingActive.value) return
    trackingActive.value = false
    val location = currentLocation.value
    val end = location?.let { minOf(System.currentTimeMillis(), it.timestampMs + DefaultLocationRepository.MAX_GAP_MS) }
    val previous = finalTrackingWrite
    finalTrackingWrite = applicationScope.launch {
      previous?.join()
      runCatching { locationWriteMutex.withLock {
        if (end != null) locationRepository.finishVisit(end)
        placeHistory.finish()
      } }
        .onFailure { trackingError.value = "Couldn't save the final visit. Please reopen Heatmark." }
    }
  }

  /** Quiesce every producer before one transaction; never take a repository mutex inside Room. */
  suspend fun deleteTrackingData() {
    check(deletingTrackingData.compareAndSet(false, true)) { "Deletion already in progress." }
    deletionGeneration.incrementAndGet()
    try {
      sensorCoordinator.stopAndDrain()
      sensorCoordinator.clearDiagnostic()
      radioCollector.stopAndDrain()
      finalTrackingWrite?.join()
      locationWriteMutex.withLock {
        database.withTransaction {
          database.locationVisitDao().clearAll()
          database.namedPlaceDao().clearAll()
          database.sensorDao().clearSessions()
          database.sensorDao().clearCalibrations()
          database.radioDao().clear()
          database.placeStayDao().clearAll()
          database.contextDao().clearLegs()
        }
        currentLocation.value = null
        radioPreferences.clear()
        placeHistory.reset()
        placeNotifications.clearHistoryState()
      }
    } finally { deletingTrackingData.value = false }
  }
}

class YourHeatmapsApplication : Application() {
  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
    container.placeNotifications.schedule()
    // Recover the latest scheduled report without starting location capture.
    container.applicationScope.launch {
      runCatching { container.locationWriteMutex.withLock {
        if (!container.deletingTrackingData.value) container.placeNotifications.reportDueDay(container.placeHistory)
      } }
    }
  }
}
