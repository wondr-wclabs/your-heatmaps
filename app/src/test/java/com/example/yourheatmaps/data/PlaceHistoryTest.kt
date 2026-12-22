package com.example.yourheatmaps.data

import com.example.yourheatmaps.data.db.*
import org.junit.Assert.*
import org.junit.Test

class PlaceHistoryTest {
  private val t = 1_700_000_000_000L
  private val home = NamedPlaceEntity(id = 1, name = "House", latitude = 6.5, longitude = 3.4, radiusMeters = 50.0)
  private fun sample(offset: Long, session: Long? = t, accuracy: Float? = 3f) = LocationSampleEntity(
    id = offset + 1, visitId = 1, latitude = 6.5, longitude = 3.4, accuracyMeters = accuracy,
    timestampMs = t + offset, sessionStartedAtMs = session)
  private fun stay(a: Long, b: Long, id: Long = 1) = PlaceStayEntity(placeId = id, placeName = "Original name",
    latitude = 6.5, longitude = 3.4, radiusMeters = 50.0, startedAt = t+a, endedAt = t+b,
    sessionStartedAtMs = t, isOpen = false)
  private fun summary(stays: List<PlaceStayEntity> = emptyList(), samples: List<LocationSampleEntity> = emptyList(),
    visits: List<LocationVisitEntity> = emptyList(), places: List<NamedPlaceEntity> = listOf(home),
    start: Long = t, end: Long = t + 100_000) = buildPlaceHistory(stays, visits, samples, places, start, end)

  @Test fun reconstructsOnlyActualConfirmedSpanNotUntilNow() {
    val result = summary(samples = listOf(0L,5_000,10_000,15_000).map { sample(it) })
    assertEquals(15_000L, result.namedMs); assertEquals(15_000L, result.recordedMs)
    assertTrue(result.reconstructed); assertTrue(result.entries.single().reconstructed)
  }
  @Test fun sparseGapsUncertaintyAndSessionChangesDoNotBridge() {
    val rows = listOf(0L,5_000,10_000).map { sample(it) } + sample(15_000, accuracy = null) +
      listOf(20_000L,25_000,30_000).map { sample(it) } +
      listOf(70_000L,75_000,80_000).map { sample(it, t + 70_000) }
    val result = summary(samples = rows)
    assertEquals(30_000L, result.namedMs); assertEquals(3, result.entries.size)
  }
  @Test fun legacyRawFixesHaveNoNamedTime() {
    assertEquals(0L, summary(samples = listOf(0L,5_000,10_000).map { sample(it,null) }).namedMs)
  }
  @Test fun snapshotsWinOverReconstructedCurrentNamesAndBounds() {
    val result = summary(stays = listOf(stay(0,20_000)),
      samples = listOf(0L,5_000,10_000,15_000,20_000,25_000,30_000).map { sample(it) },
      places = listOf(home.copy(name = "Renamed home", radiusMeters = 100.0)))
    assertEquals(30_000L, result.namedMs)
    assertEquals("Renamed home", result.places.single().name)
    assertEquals("Original name", result.entries.single { !it.reconstructed }.stay.placeName)
    assertEquals(10_000L, result.entries.single { it.reconstructed }.let { it.stay.endedAt-it.stay.startedAt })
  }
  @Test fun clipsAtDayEdgesAndDoesNotExtendPastLastObservation() {
    val result = summary(stays = listOf(stay(-20_000,40_000)), start = t, end = t+20_000)
    assertEquals(t, result.entries.single().stay.startedAt)
    assertEquals(t+20_000, result.entries.single().stay.endedAt)
    assertEquals(20_000L, result.namedMs)
  }
  @Test fun overlapsNeverDoubleCountNamedOrRecordedTime() {
    val result = summary(stays = listOf(stay(0,20_000), stay(10_000,30_000,2)),
      visits = listOf(LocationVisitEntity(cellLat=6.5,cellLng=3.4,startedAt=t,endedAt=t+40_000)))
    assertEquals(30_000L,result.namedMs); assertEquals(40_000L,result.recordedMs)
    assertEquals(2,result.places.size)
    assertEquals(10_000L,result.places.single { it.placeId == 2L }.durationMs)
  }
  @Test fun removedPlaceStillHasDurableSnapshotHistory() {
    val result = summary(stays = listOf(stay(0,10_000)), places=emptyList())
    assertEquals("Original name",result.places.single().name); assertFalse(result.reconstructed)
  }
  @Test fun gridOnlyTimeRemainsUnassigned() {
    val result = summary(visits = listOf(LocationVisitEntity(cellLat=6.5,cellLng=3.4,startedAt=t,endedAt=t+60_000,
      lastLatitude=6.5,lastLongitude=3.4,lastAccuracyMeters=3f,lastFixAt=t+60_000)))
    assertEquals(60_000L,result.recordedMs); assertEquals(0L,result.namedMs); assertTrue(result.entries.isEmpty())
  }
  @Test fun duplicateAndUnsortedFixesDoNotInventTime() {
    val result = summary(samples = listOf(sample(10_000),sample(0),sample(5_000),sample(5_000)))
    assertEquals(10_000L,result.namedMs); assertEquals(1,result.entries.size)
  }
  @Test fun zeroInvalidAndOutOfRangeSpansAreExcluded() {
    val result = summary(stays = listOf(stay(0,0),stay(20_000,10_000),stay(200_000,210_000)))
    assertEquals(0L,result.recordedMs); assertTrue(result.places.isEmpty())
    assertTrue(summary(stays = listOf(stay(0,10_000)), end=t).entries.isEmpty())
  }
  @Test fun crossingMidnightReconstructionUsesPreDayObservationsButClipsTime() {
    val result = summary(samples = listOf(-10_000L,-5_000,0,5_000).map { sample(it,t-10_000) })
    assertEquals(5_000L,result.namedMs); assertEquals(t,result.entries.single().stay.startedAt)
  }
  @Test fun intervalUnionMergesTouchingAndNestedRanges() {
    assertEquals(50L,unionDuration(listOf(0L to 20L,10L to 15L,20L to 30L,40L to 60L,80L to 70L)))
  }
  @Test fun largeHistoryIsBoundedWithoutTruncatingDurableStays() {
    val samples = (0..HISTORY_SAMPLE_LIMIT).map { sample(it*5_000L,null) }
    val result = summary(stays=listOf(stay(0,10_000)),samples=samples,end=t+300_000_000)
    assertTrue(result.sampleLimitReached); assertEquals(10_000L,result.namedMs)
  }
  @Test fun manyDisjointOverlappingIntervalsKeepCorrectTotals() {
    val rows = (0 until 2_000).flatMap { listOf(stay(it*30L,it*30L+20),stay(it*30L+10,it*30L+25,2)) }
    val result = summary(stays=rows)
    assertEquals(50_000L,result.namedMs); assertEquals(result.namedMs,result.recordedMs)
  }
}
