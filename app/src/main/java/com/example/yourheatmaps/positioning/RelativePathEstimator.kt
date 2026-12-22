package com.example.yourheatmaps.positioning

import kotlin.math.*

data class PositionEstimate(val eastMeters: Double, val northMeters: Double,
  val uncertaintyMeters: Double, val elapsedNs: Long, val source: String = "step_heading_estimate")

data class WalkCalibration(val strideMeters: Double, val headingOffsetDegrees: Double) {
  init {
    require(strideMeters.isFinite() && strideMeters in 0.2..1.5)
    require(headingOffsetDegrees.isFinite() && headingOffsetDegrees in -180.0..180.0)
  }
}

/** Local coordinates only. A GPS fix is not synthesized and its accuracy is never overwritten. */
class RelativePathEstimator(private val calibration: WalkCalibration, private val referenceNs: Long) {
  private var lastStepNs = referenceNs
  private var east = 0.0
  private var north = 0.0
  private var uncertainty = 1.0
  var stopped = false
    private set
  fun validAt(nowNs: Long): Boolean = !stopped && nowNs - referenceNs in 0..MAX_REFERENCE_AGE_NS
  fun stop() { stopped = true }
  fun step(nowNs: Long, headingDegrees: Double?, headingAgeNs: Long, qualityGood: Boolean): PositionEstimate? {
    if (!validAt(nowNs) || !qualityGood || headingDegrees == null || !headingDegrees.isFinite() ||
      headingAgeNs !in 0..1_000_000_000L || nowNs <= lastStepNs) { stopped = true; return null }
    val angle = Math.toRadians(headingDegrees + calibration.headingOffsetDegrees)
    east += calibration.strideMeters * sin(angle)
    north += calibration.strideMeters * cos(angle)
    uncertainty += 0.25 + calibration.strideMeters * 0.2
    lastStepNs = nowNs
    return PositionEstimate(east, north, uncertainty, nowNs)
  }
  companion object { const val MAX_REFERENCE_AGE_NS = 30_000_000_000L }
}
