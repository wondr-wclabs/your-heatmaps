package com.example.yourheatmaps.data

import com.example.yourheatmaps.data.db.*
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import com.example.yourheatmaps.maps.PlaceCatalogRepository

const val HISTORY_SAMPLE_LIMIT = 50_000
data class PlaceHistoryEntry(val stay: PlaceStayEntity, val reconstructed: Boolean = false)
data class PlaceTimeSummary(val placeId: Long, val name: String, val durationMs: Long, val stays: Int)
data class PlaceHistorySummary(val entries: List<PlaceHistoryEntry> = emptyList(),
  val places: List<PlaceTimeSummary> = emptyList(), val recordedMs: Long = 0,
  val namedMs: Long = 0, val reconstructed: Boolean = false, val sampleLimitReached: Boolean = false,
  val travelMs: Long = 0, val mappedRoadMs: Long = 0, val unassignedMs: Long = 0,
  val journeys: List<JourneyLegEntity> = emptyList())

class PlaceHistoryRepository(private val stayDao: PlaceStayDao, private val visitDao: LocationVisitDao,
  private val namedDao: NamedPlaceDao, private val contextDao: ContextDao? = null,
  private val catalog: PlaceCatalogRepository? = null) {
  private val tracker = SmartPlaceTracker()
  private val travel = contextDao?.let(::TravelRecorder)
  val currentContext = MutableStateFlow(CurrentPlaceContext())

  // Called under AppContainer.locationWriteMutex, alongside actual GPS storage.
  suspend fun record(fix: LiveLocation, sessionStartedAtMs: Long): PlacePresence {
    val resolver=catalog?.resolver() ?: PlaceResolver(emptyList())
    val result = tracker.accept(fix, sessionStartedAtMs, resolver, namedDao.readPlaces())
    if (result.ignored) return PlacePresence(ignored=true)
    travel?.record(fix,sessionStartedAtMs,resolver)
    val open = stayDao.openStay()
    val place = result.state.place
    if (place == null || !result.state.supported) {
      if (open != null) stayDao.closeOpen() // never count an uncertain/away interval
    } else if (open != null && open.placeId == place.id && open.placeName == place.name &&
      open.contextPath == place.contextPath && open.boundaryJson == place.boundaryJson &&
      open.source == place.source && open.isVenue == place.isVenue &&
      open.sessionStartedAtMs == sessionStartedAtMs && fix.timestampMs - open.endedAt in 0..PLACE_FIX_GAP_MS) {
      stayDao.update(open.copy(endedAt = fix.timestampMs))
    } else {
      stayDao.closeOpen()
      stayDao.insert(PlaceStayEntity(placeId = place.id, placeName = place.name,
        latitude = place.boundary.center.latitude, longitude = place.boundary.center.longitude,
        radiusMeters = (place.boundary as? PlaceBoundary.Circle)?.radius ?: 0.0,
        startedAt = result.supportedSince, endedAt = fix.timestampMs,
        sessionStartedAtMs = sessionStartedAtMs, isOpen = true,contextPath=place.contextPath,source=place.source,
        isVenue=place.isVenue,boundaryJson=place.boundaryJson))
    }
    val today=localDayBounds(fix.timestampMs,java.util.TimeZone.getDefault()).first
    val duration=if(place==null) 0 else stayDao.readTimeIntervals(place.id,today,fix.timestampMs+1)
      .let { rows -> unionDuration(rows.map { maxOf(today,it.startedAt) to minOf(fix.timestampMs,it.endedAt) }) }
    currentContext.value=result.state.copy(durationMs=duration)
    return PlacePresence(if(result.state.supported) place?.notificationPlace() else null,
      result.state.sinceMs,result.newlyConfirmed,result.confirmedExit)
  }

  suspend fun finish() { stayDao.closeOpen(); tracker.reset(); travel?.reset(); currentContext.value=currentContext.value.copy(supported=false) }
  fun reset() { tracker.reset(); travel?.reset(); currentContext.value=CurrentPlaceContext() }

  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
  fun observe(start: Long, end: Long) = combine(stayDao.observe(start, end), visitDao.observeAllVisits(),
    visitDao.observeHistorySamples((start - PLACE_FIX_GAP_MS).coerceAtLeast(0), end, HISTORY_SAMPLE_LIMIT + 1), namedDao.observePlaces()) { stays, visits, samples, places ->
    HistoryInputs(stays,visits,samples,places)
  }.flatMapLatest { inputs -> combine(contextDao?.observeLegs(start,end) ?: flowOf(emptyList()),
    catalog?.catalog ?: flowOf(emptyList<CatalogPlace>())) { legs, maps ->
    withContext(Dispatchers.Default) { buildPlaceHistory(inputs.stays,
      inputs.visits,inputs.samples,inputs.places,start,minOf(end,System.currentTimeMillis()),legs,maps.orEmpty()) }
  } }

  suspend fun read(start: Long, end: Long): PlaceHistorySummary = buildPlaceHistory(stayDao.read(start, end),
    visitDao.historyVisits(start, end), visitDao.historySamples((start - PLACE_FIX_GAP_MS).coerceAtLeast(0), end, HISTORY_SAMPLE_LIMIT + 1),
    namedDao.readPlaces(), start, minOf(end, System.currentTimeMillis()),contextDao?.readLegs(start,end).orEmpty(),
    catalog?.resolver()?.catalog.orEmpty())
}

private data class HistoryInputs(val stays: List<PlaceStayEntity>,val visits: List<LocationVisitEntity>,
  val samples: List<LocationSampleEntity>,val places: List<NamedPlaceEntity>)

/** Retained raw fixes can be matched to TODAY'S boundaries, visibly distinguished from saved stays. */
fun reconstructPlaceHistory(samples: List<LocationSampleEntity>, places: List<NamedPlaceEntity>): List<PlaceStayEntity> {
  val tracker = PlacePresenceTracker()
  val result = mutableListOf<PlaceStayEntity>()
  var active: PlaceStayEntity? = null
  fun close() { active?.let(result::add); active = null }
  samples.sortedWith(compareBy<LocationSampleEntity> { it.timestampMs }.thenBy { it.id }).forEach { sample ->
    val presence = tracker.accept(LiveLocation(sample.latitude, sample.longitude,
      sample.accuracyMeters ?: Float.NaN, sample.timestampMs), sample.sessionStartedAtMs, places)
    if (!presence.ignored) {
      val place = presence.place
      if (place == null) close()
      else if (active?.placeId == place.id && active?.sessionStartedAtMs == sample.sessionStartedAtMs) {
        active = active?.copy(endedAt = sample.timestampMs)
      } else {
        close()
        active = PlaceStayEntity(placeId = place.id, placeName = place.name, latitude = place.latitude,
          longitude = place.longitude, radiusMeters = place.radiusMeters, startedAt = presence.sinceMs,
          endedAt = sample.timestampMs, sessionStartedAtMs = sample.sessionStartedAtMs!!, isOpen = false,
          isVenue = place.placeType != "area")
      }
    }
  }
  close()
  return result
}

fun reconstructMappedHistory(samples: List<LocationSampleEntity>, saved: List<NamedPlaceEntity>, catalog: List<CatalogPlace>): List<PlaceStayEntity> {
  val tracker=SmartPlaceTracker(); val resolver=PlaceResolver(catalog)
  val rows=mutableListOf<PlaceStayEntity>(); var active: PlaceStayEntity?=null
  fun close() { active?.let(rows::add); active=null }
  samples.sortedWith(compareBy<LocationSampleEntity> { it.timestampMs }.thenBy { it.id }).forEach { fix ->
    val presence=tracker.accept(LiveLocation(fix.latitude,fix.longitude,fix.accuracyMeters ?: Float.NaN,fix.timestampMs),fix.sessionStartedAtMs,resolver,saved)
    if(presence.ignored) return@forEach
    val place=presence.state.place
    if(place==null || !presence.state.supported) close()
    else if(active?.placeId==place.id && active?.sessionStartedAtMs==fix.sessionStartedAtMs && active?.contextPath==place.contextPath)
      active=active?.copy(endedAt=fix.timestampMs)
    else {
      close()
      active=PlaceStayEntity(placeId=place.id,placeName=place.name,latitude=place.boundary.center.latitude,
        longitude=place.boundary.center.longitude,radiusMeters=(place.boundary as? PlaceBoundary.Circle)?.radius ?: 0.0,
        startedAt=presence.supportedSince,endedAt=fix.timestampMs,sessionStartedAtMs=fix.sessionStartedAtMs!!,
        isOpen=false,contextPath=place.contextPath,source=place.source,isVenue=place.isVenue,boundaryJson=place.boundaryJson)
    }
  }
  close(); return rows
}

fun buildPlaceHistory(stays: List<PlaceStayEntity>, visits: List<LocationVisitEntity>, samples: List<LocationSampleEntity>,
  places: List<NamedPlaceEntity>, start: Long, end: Long, legs: List<JourneyLegEntity> = emptyList(),
  catalog: List<CatalogPlace> = emptyList()): PlaceHistorySummary {
  if (end <= start) return PlaceHistorySummary()
  val occupied = HistoryIntervals()
  val entries = mutableListOf<PlaceHistoryEntry>()
  val retained=samples.sortedByDescending { it.timestampMs }.take(HISTORY_SAMPLE_LIMIT)
  val allLegs=(legs+buildMovementTrail(retained,end).movingPairs.map { (a,b) ->
    JourneyLegEntity("${a.sessionStartedAtMs}:${a.timestampMs}:${b.timestampMs}",a.timestampMs,b.timestampMs,a.sessionStartedAtMs!!)
  }).distinctBy { it.key }
  // Persisted snapshots take precedence; reconstruction never double-counts or relabels them.
  val candidates = stays.sortedBy { it.startedAt }.map { PlaceHistoryEntry(it) } +
    (if(catalog.isEmpty()) reconstructPlaceHistory(retained, places) else reconstructMappedHistory(retained,places,catalog))
      .map { PlaceHistoryEntry(it, true) }
  candidates.forEach { entry ->
    val stay = entry.stay
    val a = maxOf(start, stay.startedAt)
    val b = minOf(end, stay.endedAt)
    if (a <= 0 || b <= a) return@forEach
    val pieces = occupied.uncovered(a,b)
    pieces.forEach { (p,q) ->
      entries.add(entry.copy(stay = stay.copy(startedAt = p, endedAt = q)))
      occupied.add(p,q)
    }
  }
  val grouped = entries.groupBy { it.stay.placeId }.map { (id, rows) ->
    val name = places.find { it.id == id }?.name ?: rows.maxBy { it.stay.endedAt }.stay.placeName
    PlaceTimeSummary(id, name, rows.sumOf { it.stay.endedAt - it.stay.startedAt }, rows.size)
  }.sortedByDescending { it.durationMs }
  val travel=travelIntervals(allLegs,entries.map { it.stay },start,end)
  val mappedRoad=travelIntervals(allLegs.filter { it.roadName!=null },entries.map { it.stay },start,end)
  val recorded = unionDuration(visits.map { maxOf(start,it.startedAt) to minOf(end,it.endedAt) }
    .filter { it.first > 0 && it.second > it.first } + occupied.intervals()+travel)
  return PlaceHistorySummary(entries.sortedByDescending { it.stay.startedAt }, grouped, recorded,
    grouped.sumOf { it.durationMs }, entries.any { it.reconstructed }, samples.size > HISTORY_SAMPLE_LIMIT,
    unionDuration(travel),unionDuration(mappedRoad),(recorded-unionDuration(occupied.intervals()+travel)).coerceAtLeast(0),
    journeyDisplay(allLegs,entries.map { it.stay },start,end))
}

/** Ordered merged intervals keep reconstruction subtraction O(log n + intersecting segments). */
internal class HistoryIntervals {
  private val map = java.util.TreeMap<Long,Long>()
  fun intervals() = map.map { it.key to it.value }
  fun uncovered(a: Long, b: Long): List<Pair<Long,Long>> {
    val result = mutableListOf<Pair<Long,Long>>()
    var cursor = a
    var next = map.floorEntry(a)?.takeIf { it.value > a } ?: map.ceilingEntry(a)
    while (next != null && next.key < b && cursor < b) {
      if (next.key > cursor) result.add(cursor to minOf(next.key,b))
      cursor = maxOf(cursor,next.value)
      next = map.higherEntry(next.key)
    }
    if (cursor < b) result.add(cursor to b)
    return result
  }
  fun add(a: Long, b: Long) {
    if(b<=a) return
    var start = a
    var end = b
    map.floorEntry(start)?.takeIf { it.value >= start }?.let {
      start = it.key; end = maxOf(end,it.value); map.remove(it.key)
    }
    var next = map.ceilingEntry(start)
    while (next != null && next.key <= end) {
      end = maxOf(end,next.value); map.remove(next.key); next = map.ceilingEntry(start)
    }
    map[start] = end
  }
}

internal fun unionDuration(intervals: List<Pair<Long, Long>>): Long {
  val sorted = intervals.filter { it.second > it.first }.sortedBy { it.first }
  if (sorted.isEmpty()) return 0
  var a = sorted.first().first
  var b = sorted.first().second
  var total = 0L
  sorted.drop(1).forEach { (x,y) -> if (x <= b) b = maxOf(b,y) else { total += b-a; a=x; b=y } }
  return total + b-a
}
