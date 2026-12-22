package com.example.yourheatmaps.sensors

import org.junit.Assert.*
import org.junit.Test

class SensorPolicyTest {
  private fun event(ns: Long, generation: Long = 7, type: Int = 1, value: Float = 1f) =
    SensorObservation(generation, type, ns, floatArrayOf(value), 3)
  @Test fun rejectsPreviousSessionAndFutureEvents() {
    val clock = SensorClock(7, 100)
    assertFalse(clock.accept(event(99), 200))
    assertFalse(clock.accept(event(110, generation = 6), 200))
    assertFalse(clock.accept(event(201), 200))
    assertTrue(clock.accept(event(100), 200))
  }
  @Test fun rejectsDuplicatesOutOfOrderAndNonFinitePerSensor() {
    val clock = SensorClock(7, 100)
    assertTrue(clock.accept(event(120), 200))
    assertFalse(clock.accept(event(120), 200))
    assertFalse(clock.accept(event(119), 200))
    assertFalse(clock.accept(event(130, value = Float.NaN), 200))
    assertTrue(clock.accept(event(120, type = 2), 200))
    assertTrue(clock.accept(event(130), 200))
  }
  @Test fun counterBaselineExcludesPreSessionSteps() {
    val tracker = StepTracker()
    tracker.counter(12_000.0); assertEquals(0L, tracker.total)
    tracker.counter(12_004.0); assertEquals(4L, tracker.total)
  }
  @Test fun stepStreamsAreReconciledNotAdded() {
    val tracker = StepTracker(); tracker.counter(100.0)
    repeat(4) { tracker.detector() }
    tracker.counter(104.0); assertEquals(4L, tracker.total)
    tracker.counter(108.0); assertEquals(8L, tracker.total)
  }
  @Test fun counterResetDoesNotLoseOrInventSessionSteps() {
    val tracker = StepTracker(); tracker.counter(100.0); tracker.counter(104.0)
    tracker.counter(0.0); assertEquals(4L, tracker.total)
    tracker.counter(2.0); assertEquals(6L, tracker.total)
    tracker.counter(Double.NaN); tracker.counter(-1.0); assertEquals(6L, tracker.total)
  }
  @Test fun gpsVetoesFalseStationaryAndWalkingInSmoothVehicle() {
    val model = MotionClassifier()
    for (i in 1..80) model.acceleration(i*50_000_000L, 0.0)
    model.step(4_000_000_000L); model.gps(4_000_000_000L, 12.0, true)
    assertEquals(Motion.MOVING_UNKNOWN, model.classify(4_000_000_000L, true))
  }
  @Test fun deniedActivityDoesNotInferStepsOrWalkingFromImu() {
    val model = MotionClassifier(); model.step(4_000_000_000L)
    for (i in 1..80) model.acceleration(i*50_000_000L, 3.0)
    assertEquals(Motion.UNKNOWN, model.classify(4_000_000_000L, false))
  }
  @Test fun staleGpsCannotEstablishStationary() {
    val model = MotionClassifier(); model.gps(1, 0.0, false)
    for (i in 400..460) model.acceleration(i*50_000_000L, 0.0)
    assertEquals(Motion.UNKNOWN, model.classify(23_000_000_000L, true))
  }
  @Test fun unknownGpsSpeedCannotEstablishStationary() {
    val model = MotionClassifier()
    for (i in 1..100) model.acceleration(i*50_000_000L, 0.0)
    model.gps(5_000_000_000L, null, false)
    assertEquals(Motion.UNKNOWN, model.classify(5_000_000_000L, true))
  }
  @Test fun stationaryNeedsSustainedEvidenceAndHysteresis() {
    val model = MotionClassifier(); model.gps(1, 0.0, false)
    for (i in 1..60) model.acceleration(i*50_000_000L, 0.0)
    assertEquals(Motion.UNKNOWN, model.classify(3_000_000_000L, true))
    for (i in 61..110) model.acceleration(i*50_000_000L, 0.0)
    assertEquals(Motion.STATIONARY, model.classify(5_500_000_000L, true))
    assertEquals(Motion.UNKNOWN, model.classify(30_000_000_000L, true))
  }
  @Test fun walkingNeedsTimedStepsAndExpires() {
    val model = MotionClassifier(); model.step(1_000_000_000)
    assertEquals(Motion.UNKNOWN, model.classify(1_000_000_000, true))
    model.step(3_000_000_000)
    assertEquals(Motion.WALKING, model.classify(3_000_000_000, true))
    assertEquals(Motion.UNKNOWN, model.classify(7_000_000_000, true))
  }
  @Test fun normalWalkingSpeedDoesNotEraseTimedStepEvidence() {
    val model = MotionClassifier(); model.gps(1_000_000_000, 1.4, true); model.step(1_000_000_000)
    model.classify(1_000_000_000, true); model.step(3_000_000_000)
    assertEquals(Motion.WALKING, model.classify(3_000_000_000, true))
  }
  @Test fun significantMotionCannotBeStillness() {
    val model = MotionClassifier(); model.significant(1_000_000_000)
    assertEquals(Motion.MOVING_UNKNOWN, model.classify(1_000_000_000, true))
  }
  @Test fun pressureIsRelativeAndUncalibratedUntilRealReference() {
    val model = FloorEstimator(); assertNull(model.relativeHeight(1000.0))
    assertFalse(model.calibrate(Double.NaN)); assertFalse(model.calibrate(0.0))
    assertTrue(model.calibrate(1000.0)); assertEquals(0.0, model.relativeHeight(1000.0)!!, 0.001)
    assertTrue(model.relativeHeight(999.0)!! > 0)
    assertNull(model.relativeHeight(50.0))
  }
  @Test fun carryHintsAndMagneticQualityAreConservative() {
    assertEquals("Unknown", carryHint(null, true))
    assertEquals("Possibly covered", carryHint(1.0, true))
    assertEquals("Possibly exposed", carryHint(30.0, false))
    assertFalse(usableMagneticField(900.0, 3))
    assertFalse(usableMagneticField(40.0, 0))
    assertTrue(usableMagneticField(40.0, 3))
  }
  @Test fun diagnosticIsOptInBoundedAndExpires() {
    val clip = DiagnosticCapture(maxDurationNs = 10, maxBytes = 1000, expiresNs = 100)
    clip.record(event(1)); assertEquals(0, clip.count(1))
    clip.start(1); clip.record(event(2)); assertEquals(1, clip.count(2))
    clip.record(event(12)); assertFalse(clip.active(12)); assertEquals(1, clip.count(12))
    assertEquals(0, clip.count(102))
  }
  @Test fun diagnosticStopsAtMemoryCapAndPause() {
    val clip = DiagnosticCapture(maxBytes = 300)
    clip.start(1); clip.record(event(2)); clip.record(event(3))
    assertFalse(clip.active(3)); assertEquals(1, clip.count(3))
    clip.start(4); clip.stop(); clip.record(event(5)); assertEquals(0, clip.count(5))
  }
}
