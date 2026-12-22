package com.example.yourheatmaps.sensors

enum class SensorHealth { UNSUPPORTED, PERMISSION_REQUIRED, DISABLED, STARTING, ACTIVE, STALE, ERROR }
enum class Motion { UNKNOWN, STATIONARY, WALKING, MOVING_UNKNOWN }
enum class BatteryProfile { STANDARD, SAVER }

data class SensorCapability(
  val id: String, val type: Int, val name: String, val vendor: String, val version: Int,
  val resolution: Float, val powerMa: Float, val minDelayUs: Int, val fifoCount: Int,
  val reportingMode: Int, val wakeUp: Boolean, val selected: Boolean,
)
data class SensorStatus(val capability: SensorCapability, val health: SensorHealth,
  val ageSeconds: Long? = null, val requestedHz: Int? = null, val deliveredHz: Int = 0)
data class SensorObservation(val generation: Long, val type: Int, val elapsedNs: Long,
  val values: FloatArray, val accuracy: Int)
data class SensorSnapshot(
  val enabled: Boolean = false, val running: Boolean = false, val sensors: List<SensorStatus> = emptyList(),
  val motion: Motion = Motion.UNKNOWN, val sessionSteps: Long = 0, val headingDegrees: Double? = null,
  val pitchDegrees: Double? = null, val rollDegrees: Double? = null,
  val relativeHeightMeters: Double? = null, val pressureHpa: Double? = null,
  val carryHint: String = "Unknown", val relativeEastMeters: Double? = null,
  val relativeNorthMeters: Double? = null, val relativeUncertaintyMeters: Double? = null,
  val relativePathStatus: String = "Not started", val droppedEvents: Long = 0,
  val batteryLimited: Boolean = false, val error: String? = null,
  val timedSteps: Long = 0, val sessionId: String? = null,
  val diagnosticActive: Boolean = false, val diagnosticSamples: Int = 0,
)

/** One gate per session, using the same monotonic clock as SensorEvent and Location. */
class SensorClock(private val generation: Long, private val startNs: Long) {
  private val last = mutableMapOf<Int, Long>()
  fun accept(event: SensorObservation, nowNs: Long): Boolean {
    if (event.generation != generation || event.elapsedNs < startNs || event.elapsedNs > nowNs ||
      event.elapsedNs <= (last[event.type] ?: Long.MIN_VALUE) || event.values.any { !it.isFinite() }) return false
    last[event.type] = event.elapsedNs
    return true
  }
}

/** Counter totals are aggregate evidence, never invented timestamped steps. */
class StepTracker {
  private var baseline: Long? = null
  private var previousCounter: Long? = null
  private var counterSteps = 0L
  private var detectorSteps = 0L
  val total: Long get() = maxOf(counterSteps, detectorSteps)
  val timed: Long get() = detectorSteps
  fun detector() { detectorSteps++ }
  fun counter(value: Double) {
    if (!value.isFinite() || value < 0 || value > Long.MAX_VALUE.toDouble()) return
    val count = value.toLong()
    if (baseline == null || count < (previousCounter ?: count)) {
      // Reinitialization/reset cannot bring pre-session steps into the current session.
      baseline = count - counterSteps
    }
    counterSteps = maxOf(counterSteps, count - baseline!!)
    previousCounter = count
  }
}
