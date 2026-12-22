package com.example.yourheatmaps.data

import com.example.yourheatmaps.data.db.*
import org.junit.Assert.*
import org.junit.Test

class TravelHistoryTest {
  private val t=1_700_000_000_000L
  private fun leg(a: Long,b: Long,road: String?=null,session: Long=t)=JourneyLegEntity("$session:$a:$b",t+a,t+b,session,road)
  private fun stay(a: Long,b: Long,venue: Boolean=true)=PlaceStayEntity(placeId=1,placeName="Place",latitude=6.5,
    longitude=3.4,radiusMeters=50.0,startedAt=t+a,endedAt=t+b,sessionStartedAtMs=t,isOpen=false,isVenue=venue)
  @Test fun duplicateAndOverlappingMovementIsCountedOnce() {
    assertEquals(20_000L,unionDuration(travelIntervals(listOf(leg(0,10_000),leg(0,10_000),leg(5_000,20_000)),emptyList(),t,t+30_000)))
  }
  @Test fun venueTimeExcludedButCampusTravelStillCounts() {
    val legs=listOf(leg(0,10_000),leg(10_000,20_000),leg(20_000,30_000))
    assertEquals(20_000L,unionDuration(travelIntervals(legs,listOf(stay(5_000,15_000)),t,t+40_000)))
    assertEquals(30_000L,unionDuration(travelIntervals(legs,listOf(stay(0,30_000,false)),t,t+40_000)))
  }
  @Test fun gapsAndInvalidSessionsNeverCountEvenWhenClipped() {
    val legs=listOf(leg(0,100_000),leg(0,10_000,session=0),leg(20_000,10_000))
    assertTrue(travelIntervals(legs,emptyList(),t+95_000,t+100_000).isEmpty())
  }
  @Test fun reportSeparatesRoadMovementUnknownTimeAndVenueStays() {
    val visit=LocationVisitEntity(cellLat=6.5,cellLng=3.4,startedAt=t,endedAt=t+60_000)
    val result=buildPlaceHistory(listOf(stay(0,20_000)),listOf(visit),emptyList(),emptyList(),t,t+60_000,
      listOf(leg(10_000,30_000,"Main Road"),leg(30_000,40_000)))
    assertEquals(60_000L,result.recordedMs); assertEquals(20_000L,result.namedMs)
    assertEquals(20_000L,result.travelMs); assertEquals(10_000L,result.mappedRoadMs)
    assertEquals(20_000L,result.unassignedMs)
    assertEquals(t+20_000,result.journeys.last().startedAt)
  }
  @Test fun groupingDoesNotJoinSessionGapsOrRoadChanges() {
    val rows=journeyDisplay(listOf(leg(0,5_000,"Road"),leg(5_000,10_000,"Road"),leg(15_000,20_000,"Road"),
      leg(20_000,25_000,"Other"),leg(25_000,30_000,"Other",t+25_000)),emptyList(),t,t+40_000)
    assertEquals(4,rows.size); assertEquals(10_000L,rows.last().endedAt-rows.last().startedAt)
  }
  @Test fun stationaryCloudDoesNotProduceTravelPairs() {
    val rows=listOf(0L,5_000,10_000,15_000).mapIndexed { i,offset -> LocationSampleEntity(id=i.toLong()+1,
      visitId=1,latitude=6.5,longitude=3.4+i*.000005,accuracyMeters=5f,timestampMs=t+offset,sessionStartedAtMs=t) }
    assertTrue(buildMovementTrail(rows,t+20_000).movingPairs.isEmpty())
  }
  @Test fun actualMovementPairsHaveNoInterpolatedTimes() {
    val rows=listOf(0L,5_000,10_000,15_000).mapIndexed { i,offset -> LocationSampleEntity(id=i.toLong()+1,
      visitId=1,latitude=6.5,longitude=3.4+i*.0002,accuracyMeters=2f,timestampMs=t+offset,sessionStartedAtMs=t) }
    val pairs=buildMovementTrail(rows,t+20_000).movingPairs
    assertEquals(3,pairs.size); assertTrue(pairs.all { it.first in rows && it.second in rows })
    assertEquals(15_000L,unionDuration(pairs.map { it.first.timestampMs to it.second.timestampMs }))
  }
}
