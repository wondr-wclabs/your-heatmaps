package com.example.yourheatmaps.sensors

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import com.example.yourheatmaps.data.db.*
import com.example.yourheatmaps.positioning.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.*

/** Service-owned sessions; sensor worker is the only owner of estimators and sensor-table writes. */
class TrackingCoordinator(private val context: Context, private val dao: SensorDao,
  private val scope: CoroutineScope, val preferences: SensorPreferences) {
  private val registry = SensorRegistry(context)
  private val generation = AtomicLong()
  private val dropped = AtomicLong()
  private val collector = AtomicReference<SensorCollector?>()
  private var worker: Job? = null
  @Volatile private var inbox: Channel<Input>? = null
  private val mutableState = MutableStateFlow(SensorSnapshot())
  val state = mutableState.asStateFlow()
  val diagnostics = DiagnosticCapture()
  private sealed interface Input {
    data class Observation(val event: SensorObservation) : Input
    data class Gps(val ns: Long, val speed: Double?, val displaced: Boolean) : Input
    data class Calibrate(val value: WalkCalibration, val result: CompletableDeferred<Boolean>) : Input
    data object ZeroHeight : Input
    data object BeginWalk : Input
    data object BeginDiagnostic : Input
  }
  init { refreshInventory() }
  fun refreshInventory() {
    if (worker?.isActive == true) return
    mutableState.value = SensorSnapshot(enabled = preferences.enabled,
      sensors = registry.inventory().map { SensorStatus(it, SensorHealth.DISABLED) })
  }
  @Synchronized fun start() {
    stop()
    if (!preferences.enabled) { refreshInventory(); return }
    val epoch = generation.incrementAndGet()
    val startedNs = SystemClock.elapsedRealtimeNanos()
    val startedMs = System.currentTimeMillis()
    val session = UUID.randomUUID().toString()
    val channel = Channel<Input>(256)
    inbox = channel
    val prior = worker
    worker = scope.launch {
      prior?.join() // old session closes before a new one is opened
      if (generation.get() != epoch) return@launch
      var localCollector: SensorCollector? = null
      var opened = false
      try {
        dao.closeInterruptedSessions()
        dao.prune(startedMs - RETENTION_MS)
        dao.start(SensorSessionEntity(session, Settings.Global.getInt(context.contentResolver,
          Settings.Global.BOOT_COUNT, -1).toString(), startedMs, startedNs))
        opened = true
        if (generation.get() != epoch) return@launch
        var activityAllowed = preferences.activityEnabled && registry.activityGranted()
        var saver = limited() || preferences.profile == BatteryProfile.SAVER
        fun newCollector() = SensorCollector(registry, epoch, activityAllowed, saver) { event ->
          if (generation.get() == epoch && !channel.trySend(Input.Observation(event)).isSuccess) dropped.incrementAndGet()
        }
        localCollector = newCollector()
        collector.set(localCollector)
        if (generation.get() != epoch) return@launch
        val clock = SensorClock(epoch, startedNs)
        var motion = MotionClassifier()
        val steps = StepTracker()
        val height = FloorEstimator()
        var calibration = dao.calibration()?.takeIf { startedMs - it.calibratedAtMs in 0..CALIBRATION_AGE_MS }
          ?.let { WalkCalibration(it.strideMeters, it.headingOffsetDegrees) }
        var path: RelativePathEstimator? = null
        var estimate: PositionEstimate? = null
        var estimatePending = false
        var pathStatus = "Not started"
        var pressure: Double? = null
        var heading: Double? = null
        var pitch: Double? = null
        var roll: Double? = null
        var headingAt = 0L
        var magnetic: FloatArray? = null
        var acceleration: FloatArray? = null
        var gravity: FloatArray? = null
        var angularSpeed = 0.0
        var magGood = false
        var light: Double? = null
        var near: Boolean? = null
        val last = mutableMapOf<Int, Long>()
        val counts = mutableMapOf<Int, Int>()
        var seenDrops = dropped.get()
        var nextPublish = startedNs
        var lastSummaryNs = 0L
        var lastState = Motion.UNKNOWN
        var lastPruneNs = startedNs
        val inventory = registry.inventory()
        while (generation.get() == epoch) {
          val input = withTimeoutOrNull(1000) { channel.receiveCatching().getOrNull() }
          val now = SystemClock.elapsedRealtimeNanos()
          if (generation.get() != epoch) break
          if (seenDrops != dropped.get()) {
            seenDrops = dropped.get(); motion = MotionClassifier(); path?.stop()
            estimate = null; estimatePending = false; pathStatus = "Stopped: input queue overflow"
          }
          when (input) {
            is Input.Gps -> if (input.ns in startedNs..now) motion.gps(input.ns, input.speed, input.displaced)
            is Input.Calibrate -> {
              dao.calibrate(SensorCalibrationEntity(strideMeters = input.value.strideMeters,
                headingOffsetDegrees = input.value.headingOffsetDegrees, calibratedAtMs = System.currentTimeMillis()))
              calibration = input.value; input.result.complete(true)
            }
            Input.ZeroHeight -> if (pressure != null && now - (last[Sensor.TYPE_PRESSURE] ?: 0) <= 5_000_000_000L &&
              motion.classify(now, activityAllowed) == Motion.STATIONARY) height.calibrate(pressure)
            Input.BeginWalk -> {
              path = calibration?.takeIf { activityAllowed && heading != null &&
                Sensor.TYPE_STEP_DETECTOR in localCollector!!.registered && now-headingAt <= 1_000_000_000L }
                ?.let { RelativePathEstimator(it, now) }
              estimate = null; estimatePending = false
              pathStatus = if (path == null) "Needs fresh compass, step detector, activity access and calibration"
                else "Experimental · hold phone in calibrated orientation · 30s limit"
            }
            Input.BeginDiagnostic -> diagnostics.start(now)
            is Input.Observation -> {
              val e = input.event
              if (!clock.accept(e, now) || now-e.elapsedNs > 10_000_000_000L) continue
              if (e.type in SensorRegistry.activityTypes && (!activityAllowed || !registry.activityGranted())) continue
              diagnostics.record(e)
              last[e.type] = e.elapsedNs; counts[e.type] = (counts[e.type] ?: 0) + 1
              val v = e.values
              when (e.type) {
                Sensor.TYPE_ACCELEROMETER -> if (v.size >= 3) {
                  acceleration = v
                  val g = gravity?.takeIf { e.elapsedNs-(last[Sensor.TYPE_GRAVITY] ?: 0) in 0..1_000_000_000L }
                  val magnitude = if (g != null) sqrt((0..2).sumOf { (v[it]-g[it]).toDouble().pow(2) })
                    else sqrt(v.take(3).sumOf { it.toDouble()*it })-9.80665
                  // Choose one movement stream, not duplicate evidence from physical/fused sensors.
                  if (!registry.hasLinearAcceleration || e.elapsedNs-(last[Sensor.TYPE_LINEAR_ACCELERATION] ?: 0) > 1_000_000_000L)
                    motion.acceleration(e.elapsedNs, magnitude)
                }
                Sensor.TYPE_LINEAR_ACCELERATION -> if (v.size >= 3)
                  motion.acceleration(e.elapsedNs, sqrt(v.take(3).sumOf { it.toDouble()*it }))
                Sensor.TYPE_GRAVITY -> if (v.size >= 3) gravity = v
                Sensor.TYPE_GYROSCOPE -> if (v.size >= 3) {
                  angularSpeed = sqrt(v.take(3).sumOf { it.toDouble()*it })
                  if (angularSpeed > 2.5) { path?.stop(); estimate = null; estimatePending = false }
                }
                Sensor.TYPE_STEP_COUNTER -> if (v.isNotEmpty()) steps.counter(v[0].toDouble())
                Sensor.TYPE_STEP_DETECTOR -> if (v.firstOrNull() == 1f) {
                  steps.detector(); motion.step(e.elapsedNs)
                  path?.let { p ->
                    val fix = p.step(e.elapsedNs, heading, e.elapsedNs-headingAt, magGood && angularSpeed <= 2.5)
                    estimate = fix; estimatePending = fix != null
                    if (fix == null) pathStatus = "Stopped: heading quality or reference expired"
                  }
                }
                Sensor.TYPE_SIGNIFICANT_MOTION -> motion.significant(e.elapsedNs)
                Sensor.TYPE_MAGNETIC_FIELD -> if (v.size >= 3) {
                  magnetic = v
                  magGood = usableMagneticField(sqrt(v.take(3).sumOf { it.toDouble()*it }), e.accuracy)
                  if (!magGood) { heading = null; path?.stop(); estimate = null; estimatePending = false }
                }
                Sensor.TYPE_PRESSURE -> pressure = v.firstOrNull()?.toDouble()?.takeIf { it in 300.0..1100.0 }
                Sensor.TYPE_LIGHT -> light = v.firstOrNull()?.toDouble()
                Sensor.TYPE_PROXIMITY -> near = v.firstOrNull()?.let { it < (registry.manager?.getDefaultSensor(e.type)?.maximumRange ?: 0f) }
              }
              val matrix = FloatArray(9)
              val poseEvent = e.type == registry.poseType && v.size >= 3
              val fallback = registry.poseType == null && e.type in setOf(Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_MAGNETIC_FIELD) &&
                acceleration != null && magnetic != null &&
                e.elapsedNs-(last[Sensor.TYPE_ACCELEROMETER] ?: 0) in 0..1_000_000_000L
              val matrixValid = if (poseEvent) {
                SensorManager.getRotationMatrixFromVector(matrix, v); true
              } else if (fallback) SensorManager.getRotationMatrix(matrix, null, acceleration, magnetic) else false
              if (matrixValid) {
                val angles = SensorManager.getOrientation(matrix, FloatArray(3))
                pitch = Math.toDegrees(angles[1].toDouble()); roll = Math.toDegrees(angles[2].toDouble())
                val magneticFresh = e.elapsedNs - (last[Sensor.TYPE_MAGNETIC_FIELD] ?: 0) in 0..1_000_000_000L
                heading = if (e.type != Sensor.TYPE_GAME_ROTATION_VECTOR && magGood && magneticFresh &&
                  (!poseEvent || e.accuracy >= SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM))
                  (Math.toDegrees(angles[0].toDouble())+360)%360 else null
                headingAt = e.elapsedNs
              }
            }
            null -> Unit
          }
          if (now >= nextPublish) {
            if (now-lastPruneNs >= 86_400_000_000_000L) {
              dao.prune(startedMs+(now-startedNs)/1_000_000-RETENTION_MS); lastPruneNs = now
            }
            val permissionChanged = activityAllowed && !registry.activityGranted()
            if (permissionChanged) { activityAllowed = false; motion = MotionClassifier(); path?.stop(); estimate = null }
            val newSaver = limited() || preferences.profile == BatteryProfile.SAVER
            if (saver != newSaver || permissionChanged) {
              localCollector!!.close(); saver = newSaver; localCollector = newCollector(); collector.set(localCollector)
              path?.stop(); estimate = null; estimatePending = false
            }
            if (now-headingAt > 1_000_000_000L) { heading = null; pitch = null; roll = null }
            if (path != null && heading == null) { path.stop(); estimate = null; estimatePending = false }
            if (path != null && !path.validAt(now)) { estimate = null; estimatePending = false; pathStatus = "Stopped: 30s limit or reference lost" }
            val classified = motion.classify(now, activityAllowed && registry.activityGranted())
            val pressureFresh = now-(last[Sensor.TYPE_PRESSURE] ?: 0) <= 5_000_000_000L
            val relativeHeight = pressure?.takeIf { pressureFresh }?.let(height::relativeHeight)
            val statuses = inventory.map { cap ->
              val ageNs = last[cap.type]?.let { now-it }
              val health = when {
                !cap.selected -> SensorHealth.DISABLED
                cap.type in SensorRegistry.activityTypes && !preferences.activityEnabled -> SensorHealth.DISABLED
                cap.type in SensorRegistry.activityTypes && !registry.activityGranted() -> SensorHealth.PERMISSION_REQUIRED
                cap.type in localCollector!!.failed -> SensorHealth.ERROR
                cap.type !in localCollector.registered -> SensorHealth.UNSUPPORTED
                ageNs == null && cap.reportingMode == Sensor.REPORTING_MODE_CONTINUOUS &&
                  now-startedNs > 5_000_000_000L -> SensorHealth.STALE
                ageNs == null -> SensorHealth.STARTING
                cap.reportingMode == Sensor.REPORTING_MODE_CONTINUOUS && ageNs > 5_000_000_000L -> SensorHealth.STALE
                else -> SensorHealth.ACTIVE
              }
              SensorStatus(cap, health, ageNs?.div(1_000_000_000), SensorRegistry.rate(cap.type, saver), counts[cap.type] ?: 0)
            }
            if (generation.get() != epoch) break
            publishIfCurrent(epoch, SensorSnapshot(true, true, statuses, classified, steps.total, heading,
              pitch, roll, relativeHeight, pressure?.takeIf { pressureFresh },
              carryHint(light?.takeIf { now-(last[Sensor.TYPE_LIGHT] ?: 0) < 30_000_000_000L },
                near?.takeIf { now-(last[Sensor.TYPE_PROXIMITY] ?: 0) < 30_000_000_000L }),
              estimate?.eastMeters, estimate?.northMeters, estimate?.uncertaintyMeters, pathStatus, seenDrops, saver,
              timedSteps = steps.timed, sessionId = session, diagnosticActive = diagnostics.active(now),
              diagnosticSamples = diagnostics.count(now)))
            if (last.isNotEmpty() && (now-lastSummaryNs >= 10_000_000_000L || classified != lastState)) {
              dao.summarize(MotionSummaryEntity(sessionId = session, timestampMs = startedMs+(now-startedNs)/1_000_000,
                elapsedNs = now, motion = classified.name, sessionSteps = steps.total,
                headingDegrees = heading, relativeHeightMeters = relativeHeight))
              lastSummaryNs = now; lastState = classified
            }
            val pendingEstimate = estimate
            if (estimatePending && pendingEstimate != null) {
              dao.estimate(PositionEstimateEntity(sessionId = session, timestampMs = startedMs+(pendingEstimate.elapsedNs-startedNs)/1_000_000,
                elapsedNs = pendingEstimate.elapsedNs, eastMeters = pendingEstimate.eastMeters, northMeters = pendingEstimate.northMeters,
                uncertaintyMeters = pendingEstimate.uncertaintyMeters, source = pendingEstimate.source))
              estimatePending = false
            }
            counts.clear(); nextPublish = now + 1_000_000_000L
          }
        }
      } catch (cancelled: CancellationException) { throw cancelled
      } catch (_: Exception) {
        publishIfCurrent(epoch, SensorSnapshot(enabled = preferences.enabled,
          error = "Sensor assistance stopped. GPS tracking is unaffected; reopen Sensors & tracking to retry."))
      } finally {
        diagnostics.stop()
        localCollector?.close(); collector.compareAndSet(localCollector, null)
        // Commands awaiting a save must not hang when the service shuts down or storage fails.
        channel.close()
        while (true) {
          val pending = channel.tryReceive().getOrNull() ?: break
          if (pending is Input.Calibrate) pending.result.complete(false)
        }
        if (opened) withContext(NonCancellable) { runCatching { dao.finish(session, System.currentTimeMillis()) } }
      }
    }
  }
  @Synchronized fun stop() {
    diagnostics.stop()
    generation.incrementAndGet()
    collector.getAndSet(null)?.close()
    inbox?.close(); inbox = null
    mutableState.value = mutableState.value.copy(running = false, motion = Motion.UNKNOWN,
      sessionSteps = 0, headingDegrees = null, relativeEastMeters = null, relativeNorthMeters = null,
      relativeUncertaintyMeters = null, pressureHpa = null, relativeHeightMeters = null,
      pitchDegrees = null, rollDegrees = null, carryHint = "Unknown", timedSteps = 0, sessionId = null,
      diagnosticActive = false, diagnosticSamples = diagnostics.count(SystemClock.elapsedRealtimeNanos()),
      relativePathStatus = "Not started", sensors = mutableState.value.sensors.map { it.copy(health = SensorHealth.DISABLED) })
  }
  suspend fun stopAndDrain() { stop(); worker?.join() }
  @Synchronized private fun publishIfCurrent(epoch: Long, snapshot: SensorSnapshot) {
    if (generation.get() == epoch) mutableState.value = snapshot
  }
  fun gps(ns: Long, speed: Double?, displaced: Boolean) { inbox?.trySend(Input.Gps(ns, speed, displaced)) }
  fun zeroHeight() { inbox?.trySend(Input.ZeroHeight) }
  fun beginRelativeWalk() { inbox?.trySend(Input.BeginWalk) }
  fun beginDiagnostic() { inbox?.trySend(Input.BeginDiagnostic) }
  @Synchronized fun stopDiagnostic() {
    diagnostics.stop()
    mutableState.value = mutableState.value.copy(diagnosticActive = false)
  }
  @Synchronized fun clearDiagnostic() {
    diagnostics.clear()
    mutableState.value = mutableState.value.copy(diagnosticActive = false, diagnosticSamples = 0)
  }
  suspend fun calibrateWalk(calibration: WalkCalibration): Boolean {
    val answer = CompletableDeferred<Boolean>()
    if (inbox?.trySend(Input.Calibrate(calibration, answer))?.isSuccess != true) return false
    return withTimeoutOrNull(5000) { answer.await() } ?: false
  }
  private fun limited(): Boolean {
    val power = context.getSystemService(PowerManager::class.java)
    val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    return power?.isPowerSaveMode == true || (level >= 0 && scale > 0 && level.toDouble()/scale < 0.15) ||
      (Build.VERSION.SDK_INT >= 29 && (power?.currentThermalStatus ?: 0) >= PowerManager.THERMAL_STATUS_MODERATE)
  }
  companion object {
    private const val RETENTION_MS = 30L * 24 * 60 * 60 * 1000
    private const val CALIBRATION_AGE_MS = 24L * 60 * 60 * 1000
  }
}
