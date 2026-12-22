package com.example.yourheatmaps.sensors

import android.hardware.*
import android.os.Handler
import android.os.HandlerThread
import java.util.concurrent.atomic.AtomicBoolean

/** Owns one registration set. Copies vendor-owned arrays and never writes storage on a callback. */
class SensorCollector(private val registry: SensorRegistry, private val generation: Long,
  private val activityAllowed: Boolean, saver: Boolean, private val receive: (SensorObservation) -> Unit) {
  private val closed = AtomicBoolean(false)
  private val thread = HandlerThread("Heatmark-sensors").apply { start() }
  private val handler = Handler(thread.looper)
  private val listener = object : SensorEventListener {
    override fun onSensorChanged(event: SensorEvent) {
      if (!closed.get()) receive(SensorObservation(generation, event.sensor.type, event.timestamp,
        event.values.copyOf(), event.accuracy))
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
  }
  private val trigger = object : TriggerEventListener() {
    override fun onTrigger(event: TriggerEvent) {
      if (closed.get()) return
      receive(SensorObservation(generation, event.sensor.type, event.timestamp, event.values.copyOf(), 3))
      handler.post { if (!closed.get()) runCatching { registry.manager?.requestTriggerSensor(this, event.sensor) } }
    }
  }
  val registered = mutableSetOf<Int>()
  val failed = mutableSetOf<Int>()
  init {
    registry.selectedTypes.forEach { type ->
      val sensor = registry.manager?.getDefaultSensor(type) ?: return@forEach
      if (type in SensorRegistry.activityTypes && !activityAllowed) return@forEach
      val success = runCatching {
        if (type == Sensor.TYPE_SIGNIFICANT_MOTION) registry.manager!!.requestTriggerSensor(trigger, sensor)
        else registry.manager!!.registerListener(listener, sensor,
          SensorRegistry.rate(type, saver)?.let { 1_000_000 / it } ?: SensorManager.SENSOR_DELAY_NORMAL,
          0, handler)
      }.getOrDefault(false)
      if (success) registered.add(type) else failed.add(type)
    }
  }
  fun close() {
    if (!closed.compareAndSet(false, true)) return
    registry.manager?.unregisterListener(listener)
    registry.manager?.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)?.let {
      runCatching { registry.manager?.cancelTriggerSensor(trigger, it) }
    }
    thread.quitSafely()
  }
}
