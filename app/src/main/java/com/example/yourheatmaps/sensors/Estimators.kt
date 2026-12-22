package com.example.yourheatmaps.sensors

import kotlin.math.*

/** Conservative experimental context, not a validated activity-recognition model. */
class MotionClassifier {
  private var stepsAt = Long.MIN_VALUE
  private var gpsAt = Long.MIN_VALUE
  private var gpsMoving = false
  private var gpsFast = false
  private var gpsQuiet = false
  private var significantAt = Long.MIN_VALUE
  private val samples = ArrayDeque<Pair<Long, Double>>()
  private var candidate = Motion.UNKNOWN
  private var candidateAt = 0L
  private var state = Motion.UNKNOWN
  fun step(nowNs: Long) { stepsAt = nowNs }
  fun gps(nowNs: Long, speedMps: Double?, definitelyDisplaced: Boolean) {
    gpsAt = nowNs
    gpsMoving = definitelyDisplaced || (speedMps != null && speedMps.isFinite() && speedMps > 0.8)
    gpsFast = speedMps != null && speedMps.isFinite() && speedMps >= 4.0
    gpsQuiet = !definitelyDisplaced && speedMps != null && speedMps.isFinite() && speedMps in 0.0..0.5
  }
  fun significant(nowNs: Long) { significantAt = nowNs }
  fun acceleration(nowNs: Long, magnitudeMinusGravity: Double) {
    samples.addLast(nowNs to magnitudeMinusGravity)
    while (samples.size > 250 || (samples.isNotEmpty() && nowNs - samples.first().first > 3_000_000_000L)) samples.removeFirst()
  }
  fun classify(nowNs: Long, activityAllowed: Boolean): Motion {
    while (samples.isNotEmpty() && nowNs - samples.first().first > 3_000_000_000L) samples.removeFirst()
    val gpsFresh = gpsAt != Long.MIN_VALUE && nowNs - gpsAt in 0..15_000_000_000L
    val enough = samples.size >= 10 && samples.last().first - samples.first().first >= 2_000_000_000L
    val rms = if (samples.isEmpty()) Double.NaN else sqrt(samples.sumOf { it.second * it.second } / samples.size)
    val next = when {
      gpsFresh && gpsFast -> Motion.MOVING_UNKNOWN // Smooth vehicles veto false stillness/walking.
      activityAllowed && stepsAt != Long.MIN_VALUE && nowNs - stepsAt in 0..3_000_000_000L -> Motion.WALKING
      gpsFresh && gpsMoving -> Motion.MOVING_UNKNOWN
      !activityAllowed -> Motion.UNKNOWN
      significantAt != Long.MIN_VALUE && nowNs-significantAt in 0..3_000_000_000L -> Motion.MOVING_UNKNOWN
      enough && gpsFresh && gpsQuiet && rms < 0.20 -> Motion.STATIONARY
      enough && rms > 0.65 -> Motion.MOVING_UNKNOWN
      else -> Motion.UNKNOWN
    }
    if (next != candidate) { candidate = next; candidateAt = nowNs }
    if (next == Motion.UNKNOWN || next == Motion.MOVING_UNKNOWN || nowNs - candidateAt >= 2_000_000_000L) state = next
    return state
  }
}

class FloorEstimator {
  private var baseline: Double? = null
  fun calibrate(pressure: Double): Boolean {
    if (!pressure.isFinite() || pressure !in 300.0..1100.0) return false
    baseline = pressure
    return true
  }
  fun relativeHeight(pressure: Double): Double? {
    val reference = baseline ?: return null
    if (!pressure.isFinite() || pressure !in 300.0..1100.0) return null
    return 44330.0 * (1 - (pressure / reference).pow(0.190294957))
  }
}

/** Weak carry hints only; neither darkness nor proximity establishes a room or activity. */
fun carryHint(lightLux: Double?, near: Boolean?): String = when {
  near == true && lightLux != null && lightLux < 5 -> "Possibly covered"
  near == false && lightLux != null && lightLux > 20 -> "Possibly exposed"
  else -> "Unknown"
}

fun usableMagneticField(magnitudeUt: Double, accuracy: Int): Boolean =
  magnitudeUt.isFinite() && magnitudeUt in 25.0..65.0 && accuracy >= 2
