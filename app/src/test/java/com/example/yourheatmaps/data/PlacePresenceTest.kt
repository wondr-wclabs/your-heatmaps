package com.example.yourheatmaps.data

import com.example.yourheatmaps.data.db.NamedPlaceEntity
import org.junit.Assert.*
import org.junit.Test

class PlacePresenceTest {
  private val home = NamedPlaceEntity(id = 1, name = "House", latitude = 6.5, longitude = 3.4, radiusMeters = 50.0)
  private val t = 1_700_000_000_000L
  private fun fix(offset: Long, accuracy: Float = 3f, latitude: Double = 6.5) = LiveLocation(latitude, 3.4, accuracy, t + offset)

  @Test fun confirmsThreeDistinctFixesAcrossTenSecondsAndAlertsOnlyOnce() {
    val tracker = PlacePresenceTracker()
    assertNull(tracker.accept(fix(0), t, listOf(home)).place)
    assertNull(tracker.accept(fix(5_000), t, listOf(home)).place)
    val entry = tracker.accept(fix(10_000), t, listOf(home))
    assertEquals(home, entry.place); assertEquals(t, entry.sinceMs); assertTrue(entry.newlyConfirmed)
    assertFalse(tracker.accept(fix(15_000), t, listOf(home)).newlyConfirmed)
  }
  @Test fun duplicateAndOutOfOrderFixesDoNotEstablishArrival() {
    val tracker = PlacePresenceTracker()
    tracker.accept(fix(0), t, listOf(home))
    assertTrue(tracker.accept(fix(0), t, listOf(home)).ignored)
    assertTrue(tracker.accept(fix(-1), t, listOf(home)).ignored)
    assertNull(tracker.accept(fix(10_000), t, listOf(home)).place)
  }
  @Test fun rapidFixesStillNeedTenSeconds() {
    val tracker = PlacePresenceTracker()
    listOf(0L, 1_000, 2_000, 9_999).forEach { assertNull(tracker.accept(fix(it), t, listOf(home)).place) }
    assertTrue(tracker.accept(fix(10_000), t, listOf(home)).newlyConfirmed)
  }
  @Test fun unknownAccuracyAndOverlapDoNotChooseAPlaceOrConfirmExit() {
    val tracker = PlacePresenceTracker()
    val overlap = home.copy(id = 2, name = "Gym")
    listOf(0L, 5_000, 10_000).forEach {
      val result = tracker.accept(fix(it), t, listOf(home, overlap))
      assertNull(result.place); assertFalse(result.confirmedExit)
    }
    listOf(Float.NaN, -1f, Float.POSITIVE_INFINITY, 51f).forEachIndexed { index, accuracy ->
      val result = tracker.accept(fix(20_000L + index * 5_000, accuracy), t, listOf(home))
      assertNull(result.place); assertFalse(result.confirmedExit)
    }
  }
  @Test fun clearExitNeedsThreeFixesOverTenSeconds() {
    val tracker = PlacePresenceTracker()
    listOf(0L, 5_000, 10_000).forEach { tracker.accept(fix(it), t, listOf(home)) }
    assertFalse(tracker.accept(fix(15_000, latitude = 6.51), t, listOf(home)).confirmedExit)
    assertFalse(tracker.accept(fix(20_000, latitude = 6.51), t, listOf(home)).confirmedExit)
    assertTrue(tracker.accept(fix(25_000, latitude = 6.51), t, listOf(home)).confirmedExit)
  }
  @Test fun pausesAndLongGapsRequireFreshConfirmation() {
    val tracker = PlacePresenceTracker()
    listOf(0L, 5_000, 10_000).forEach { tracker.accept(fix(it), t, listOf(home)) }
    assertNull(tracker.accept(fix(41_000), t, listOf(home)).place)
    assertNull(tracker.accept(fix(46_000), t, listOf(home)).place)
    assertTrue(tracker.accept(fix(51_000), t, listOf(home)).newlyConfirmed)
    assertNull(tracker.accept(fix(56_000), t + 56_000, listOf(home)).place)
  }
  @Test fun legacySamplesWithoutSessionsNeverFabricateStays() {
    val tracker = PlacePresenceTracker()
    listOf(0L, 5_000, 10_000, 15_000).forEach { assertNull(tracker.accept(fix(it), null, listOf(home)).place) }
    assertNull(tracker.accept(fix(20_000), t + 25_000, listOf(home)).place)
  }
  @Test fun changedNameOrBoundaryRequiresConfirmationAgain() {
    val tracker = PlacePresenceTracker()
    listOf(0L, 5_000, 10_000).forEach { tracker.accept(fix(it), t, listOf(home)) }
    val edited = home.copy(name = "Work", radiusMeters = 60.0)
    assertNull(tracker.accept(fix(15_000), t, listOf(edited)).place)
    assertNull(tracker.accept(fix(20_000), t, listOf(edited)).place)
    assertEquals(edited, tracker.accept(fix(25_000), t, listOf(edited)).place)
  }
  @Test fun invalidCoordinatesAreIgnoredWithoutExtendingAStay() {
    val tracker = PlacePresenceTracker()
    assertTrue(tracker.accept(fix(0, latitude = Double.NaN), t, listOf(home)).ignored)
    assertTrue(tracker.accept(fix(5_000, latitude = 91.0), t, listOf(home)).ignored)
  }
}
