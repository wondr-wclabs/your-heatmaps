package com.example.yourheatmaps.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.yourheatmaps.data.LiveLocation
import com.example.yourheatmaps.data.LocationRepository
import com.example.yourheatmaps.data.NamedPlaceRepository
import com.example.yourheatmaps.data.matchNamedPlace
import com.example.yourheatmaps.data.lastMeasurement
import com.example.yourheatmaps.data.db.NamedPlaceEntity
import com.example.yourheatmaps.data.calculateTodayDwellDurationMs
import com.example.yourheatmaps.data.formatCurrentDate
import com.example.yourheatmaps.data.HeatCell
import com.example.yourheatmaps.data.HeatRange
import com.example.yourheatmaps.data.aggregateHeatCells
import com.example.yourheatmaps.data.MovementTrail
import com.example.yourheatmaps.data.buildMovementTrail
import com.example.yourheatmaps.data.heatRangeStart
import com.example.yourheatmaps.data.localDayBounds
import com.example.yourheatmaps.data.TRAIL_SAMPLE_LIMIT
import com.example.yourheatmaps.data.DefaultLocationRepository
import com.example.yourheatmaps.data.db.LocationVisitEntity
import com.example.yourheatmaps.data.CurrentPlaceContext
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class DwellUiState(
  val dateText: String = "",
  val currentLocation: LiveLocation? = null,
  val dwellDurationMs: Long = 0L,
  val isTracking: Boolean = false,
  val trackingError: String? = null,
  val heatCells: List<HeatCell> = emptyList(),
  val range: HeatRange = HeatRange.TODAY,
  val locationIsFresh: Boolean = false,
  val namedPlaces: List<NamedPlaceEntity> = emptyList(),
  val currentPlaceName: String? = null,
  val movementTrail: MovementTrail = MovementTrail(),
  val placeLabel: String = "Place not identified",
  val checkingBoundary: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class DwellViewModel(
  private val locationRepository: LocationRepository,
  trackingActive: StateFlow<Boolean>,
  currentLocation: StateFlow<LiveLocation?>,
  trackingError: StateFlow<String?>,
  private val namedPlaceRepository: NamedPlaceRepository? = null,
  private val nowProvider: () -> Long = System::currentTimeMillis,
  private val placeContext: StateFlow<CurrentPlaceContext>? = null,
) : ViewModel() {

  private val clock = MutableStateFlow(nowProvider())
  private val range = MutableStateFlow(HeatRange.TODAY)
  private data class Inputs(val visits: List<LocationVisitEntity>, val location: LiveLocation?,
    val active: Boolean, val error: String?, val now: Long)
  private val inputs = combine(
    locationRepository.observeAllVisits(), currentLocation, trackingActive, trackingError, clock,
  ) { visits, location, active, error, now -> Inputs(visits, location, active, error, now) }

  // Query/derive only when the calendar range or database changes, not every timer tick.
  private val trail = combine(clock, range) { now, selected ->
    maxOf(heatRangeStart(now, selected), localDayBounds(now, java.util.TimeZone.getDefault()).first - DefaultLocationRepository.RAW_SAMPLE_RETENTION_MS)
  }.distinctUntilChanged().flatMapLatest { since ->
    locationRepository.observeRecentSamples(since, TRAIL_SAMPLE_LIMIT)
  }.map { samples ->
    withContext(Dispatchers.Default) { buildMovementTrail(samples.filter {
      it.timestampMs >= clock.value - DefaultLocationRepository.RAW_SAMPLE_RETENTION_MS
    }, clock.value) }
  }

  fun selectRange(value: HeatRange) { range.value = value }
  suspend fun savePlace(place: NamedPlaceEntity) = checkNotNull(namedPlaceRepository).save(place)
  suspend fun deletePlace(id: Long) = checkNotNull(namedPlaceRepository).delete(id)

  val uiState: StateFlow<DwellUiState> =
    combine(inputs, range, namedPlaceRepository?.observePlaces() ?: flowOf(emptyList()), trail,
      placeContext ?: flowOf(CurrentPlaceContext())) { input, selected, places, movement, context ->
      val (visits, live, isTracking, error, now) = input
      val location = live ?: visits.maxByOrNull { it.endedAt }?.let {
        it.lastMeasurement() ?: LiveLocation(it.cellLat, it.cellLng, Float.NaN, it.endedAt)
      }
      DwellUiState(
        dateText = formatCurrentDate(now),
        currentLocation = location,
        dwellDurationMs = if(placeContext!=null) {
          if(localDayBounds(now,java.util.TimeZone.getDefault()).first==localDayBounds(context.observedAt,java.util.TimeZone.getDefault()).first)
            context.durationMs else 0
        } else calculateTodayDwellDurationMs(visits, location, now, isTracking),
        isTracking = isTracking,
        trackingError = error,
        heatCells = aggregateHeatCells(visits, live, isTracking, now, selected),
        range = selected,
        locationIsFresh = live != null && now - live.timestampMs <= 60_000L,
        namedPlaces = places,
        currentPlaceName = if(placeContext!=null) context.place?.name else matchNamedPlace(location, places)?.name,
        movementTrail = movement,
        placeLabel=context.label(now,isTracking), checkingBoundary=context.checkingBoundary,
      )
    }.catch { emit(DwellUiState(dateText = formatCurrentDate(clock.value),
      trackingError = "Couldn't read your saved history. Close and reopen Heatmark to retry.")) }.stateIn(
      viewModelScope,
      SharingStarted.WhileSubscribed(5_000),
      DwellUiState(dateText = formatCurrentDate(clock.value)),
    )

  init {
    viewModelScope.launch {
      while (isActive) {
        delay(1000L)
        clock.value = nowProvider()
      }
    }
  }
}
