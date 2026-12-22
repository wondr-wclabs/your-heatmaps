package com.example.yourheatmaps.data

import com.example.yourheatmaps.data.db.*

class TravelRecorder(private val dao: ContextDao) {
  private val window=ArrayDeque<LocationSampleEntity>()
  fun reset()=window.clear()
  suspend fun record(fix: LiveLocation, session: Long, resolver: PlaceResolver) {
    if(window.lastOrNull()?.timestampMs?.let { fix.timestampMs<=it }==true) return
    if(window.lastOrNull()?.sessionStartedAtMs!=session) window.clear()
    window.addLast(LocationSampleEntity(id=fix.timestampMs,visitId=0,latitude=fix.latitude,longitude=fix.longitude,
      accuracyMeters=fix.accuracyMeters,timestampMs=fix.timestampMs,sessionStartedAtMs=session))
    while(window.isNotEmpty() && fix.timestampMs-window.first().timestampMs>30_000) window.removeFirst()
    val legs=buildMovementTrail(window.toList(),fix.timestampMs).movingPairs.map { (a,b) ->
      JourneyLegEntity("$session:${a.timestampMs}:${b.timestampMs}",a.timestampMs,b.timestampMs,session,
        resolver.roadAt(LiveLocation(a.latitude,a.longitude,a.accuracyMeters!!,a.timestampMs),
          LiveLocation(b.latitude,b.longitude,b.accuracyMeters!!,b.timestampMs)))
    }
    if(legs.isNotEmpty()) dao.saveLegs(legs)
  }
}

/** De-duplicate moving pairs, clip to the report, and remove actual venue-stay time, not campus context. */
fun travelIntervals(legs: List<JourneyLegEntity>, stays: List<PlaceStayEntity>, start: Long, end: Long): List<Pair<Long,Long>> {
  val venues=HistoryIntervals()
  stays.filter { it.isVenue }.forEach { venues.add(it.startedAt,it.endedAt) }
  val travel=HistoryIntervals()
  legs.forEach { leg ->
    val a=maxOf(start,leg.startedAt); val b=minOf(end,leg.endedAt)
    if(a>0 && b>a && leg.endedAt-leg.startedAt in 1..PLACE_FIX_GAP_MS && leg.sessionStartedAtMs in 1..a)
      venues.uncovered(a,b).forEach { (x,y) -> travel.add(x,y) }
  }
  return travel.intervals()
}

/** Presentation-only grouping: never joins across gaps, sessions or changing road names. */
fun journeyDisplay(legs: List<JourneyLegEntity>, stays: List<PlaceStayEntity>, start: Long, end: Long): List<JourneyLegEntity> {
  val result=mutableListOf<JourneyLegEntity>()
  val venueIntervals=HistoryIntervals()
  stays.filter { it.isVenue }.forEach { venueIntervals.add(it.startedAt,it.endedAt) }
  legs.distinctBy { it.key }.sortedBy { it.startedAt }.forEach { leg ->
    val clippedStart=maxOf(start,leg.startedAt); val clippedEnd=minOf(end,leg.endedAt)
    if(clippedStart<=0 || clippedEnd<=clippedStart || leg.endedAt-leg.startedAt !in 1..PLACE_FIX_GAP_MS ||
      leg.sessionStartedAtMs !in 1..clippedStart) return@forEach
    venueIntervals.uncovered(clippedStart,clippedEnd).forEach { (a,b) ->
      val previous=result.lastOrNull()
      if(previous!=null && previous.sessionStartedAtMs==leg.sessionStartedAtMs && previous.roadName==leg.roadName && a<=previous.endedAt)
        result[result.lastIndex]=previous.copy(endedAt=maxOf(b,previous.endedAt))
      else result.add(leg.copy(startedAt=a,endedAt=b))
    }
  }
  return result.sortedByDescending { it.startedAt }
}
