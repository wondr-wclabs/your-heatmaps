package com.example.yourheatmaps.positioning

import org.junit.Assert.*
import org.junit.Test

class PositioningTest {
  @Test fun relativeWalkNeverCreatesGeographicCoordinates() {
    val model = RelativePathEstimator(WalkCalibration(0.7, 0.0), 100)
    val first = model.step(1_000_000_000, 90.0, 0, true)!!
    val second = model.step(2_000_000_000, 0.0, 0, true)!!
    assertEquals(0.7, second.eastMeters, 0.001); assertEquals(0.7, second.northMeters, 0.001)
    assertTrue(second.uncertaintyMeters > first.uncertaintyMeters)
  }
  @Test fun relativeWalkStopsAtReferenceCutoff() {
    val model = RelativePathEstimator(WalkCalibration(0.7, 0.0), 100)
    assertNull(model.step(31_000_000_000, 0.0, 0, true)); assertTrue(model.stopped)
  }
  @Test fun headingFailureStopsAndCannotResumeSilently() {
    val model = RelativePathEstimator(WalkCalibration(0.7, 0.0), 100)
    assertNull(model.step(1_000_000_000, null, 0, true))
    assertNull(model.step(2_000_000_000, 90.0, 0, true))
  }
  @Test fun staleHeadingAndQualityFailureStopWalk() {
    assertNull(RelativePathEstimator(WalkCalibration(0.7, 0.0), 100).step(2_000_000_000, 0.0, 2_000_000_000, true))
    assertNull(RelativePathEstimator(WalkCalibration(0.7, 0.0), 100).step(2_000_000_000, 0.0, 0, false))
  }
  @Test fun malformedCalibrationFailsClosed() {
    assertThrows(IllegalArgumentException::class.java) { WalkCalibration(Double.NaN, 0.0) }
    assertThrows(IllegalArgumentException::class.java) { WalkCalibration(3.0, 0.0) }
    assertThrows(IllegalArgumentException::class.java) { WalkCalibration(0.7, 200.0) }
  }
  private val room = RoomBoundary("Bedroom", "home", "floor", "survey1",
    listOf(LocalPoint(0.0,0.0),LocalPoint(10.0,0.0),LocalPoint(10.0,10.0),LocalPoint(0.0,10.0)))
  private fun fix(x: Double = 5.0, ns: Long = 1_000_000_000) = IndoorFix("home","floor","survey1",x,5.0,0.2,ns)
  @Test fun roomsRequireConsistentFreshSurveyedFixes() {
    val model = RoomClassifier(listOf(room))
    assertNull(model.classify(fix(), 1_000_000_000))
    assertEquals("Bedroom", model.classify(fix(ns = 3_000_000_000), 3_000_000_000))
    assertNull(model.classify(null, 3_500_000_000))
  }
  @Test fun doorwayUncertaintyIsUnknown() {
    val model = RoomClassifier(listOf(room)); model.classify(fix(), 1_000_000_000)
    assertNull(model.classify(fix(0.1, 3_000_000_000), 3_000_000_000))
  }
  @Test fun repeatedIndoorFixCannotManufactureRoomDwellEvidence() {
    val model = RoomClassifier(listOf(room)); model.classify(fix(), 1_000_000_000)
    assertNull(model.classify(fix(), 3_000_000_000))
    assertNull(model.classify(fix(ns = 500_000_000), 3_000_000_000))
  }
  @Test fun wrongCalibrationStaleAndOverlappingRoomsAreUnknown() {
    assertNull(RoomClassifier(listOf(room)).classify(fix().copy(calibrationId = "other"), 1_000_000_000))
    assertNull(RoomClassifier(listOf(room)).classify(fix(), 4_000_000_000))
    val model = RoomClassifier(listOf(room, room.copy(name = "Other")))
    model.classify(fix(), 1_000_000_000)
    assertNull(model.classify(fix(ns = 3_000_000_000), 3_000_000_000))
  }
  @Test fun roomRejectsNaNAndUnknownUncertainty() {
    assertNull(RoomClassifier(listOf(room)).classify(fix(Double.NaN), 1_000_000_000))
    assertNull(RoomClassifier(listOf(room)).classify(fix().copy(uncertaintyMeters = 0.0), 1_000_000_000))
  }
  @Test fun radioIdentifiersAreLocallySalted() {
    assertEquals(localRadioHash("a","AA:BB"), localRadioHash("a","aa:bb"))
    assertNotEquals(localRadioHash("a","aa:bb"), localRadioHash("b","aa:bb"))
    assertEquals(64, localRadioHash("a","aa:bb").length)
  }
  private val fingerprint = RadioFingerprint("House", mapOf("a" to -50, "b" to -60, "c" to -70))
  private val readings = fingerprint.signals.map { RadioReading(it.key, it.value, 1_000_000_000) }
  @Test fun radioNeedsThreeFreshSignalsAndRejectsStale() {
    assertNull(matchRadioContext(readings.take(1), listOf(fingerprint), 1_000_000_000))
    assertNull(matchRadioContext(readings, listOf(fingerprint), 40_000_000_000))
    assertEquals("House", matchRadioContext(readings, listOf(fingerprint), 1_000_000_000))
  }
  @Test fun ambiguousAndDissimilarFingerprintsRemainUnknown() {
    assertNull(matchRadioContext(readings, listOf(fingerprint, fingerprint.copy(name = "Gym")), 1_000_000_000))
    assertNull(matchRadioContext(readings.map { it.copy(rssi = -100) }, listOf(fingerprint), 1_000_000_000))
  }
}
