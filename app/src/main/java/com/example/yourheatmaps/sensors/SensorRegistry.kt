package com.example.yourheatmaps.sensors

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import androidx.core.content.ContextCompat

class SensorRegistry(private val context: Context) {
  val manager = context.getSystemService(SensorManager::class.java)
  val poseType: Int? = listOf(Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR,
    Sensor.TYPE_GAME_ROTATION_VECTOR).firstOrNull { manager?.getDefaultSensor(it) != null }
  val hasLinearAcceleration = manager?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION) != null
  val selectedTypes: Set<Int> = buildSet {
    addAll(listOf(Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE, Sensor.TYPE_GRAVITY,
      Sensor.TYPE_MAGNETIC_FIELD, Sensor.TYPE_PRESSURE, Sensor.TYPE_LIGHT, Sensor.TYPE_PROXIMITY,
      Sensor.TYPE_STEP_COUNTER, Sensor.TYPE_STEP_DETECTOR, Sensor.TYPE_SIGNIFICANT_MOTION))
    poseType?.let(::add)
    if (hasLinearAcceleration) add(Sensor.TYPE_LINEAR_ACCELERATION)
  }
  fun activityGranted(): Boolean = Build.VERSION.SDK_INT < 29 || ContextCompat.checkSelfPermission(context,
    Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
  fun inventory(): List<SensorCapability> = manager?.getSensorList(Sensor.TYPE_ALL).orEmpty().mapIndexed { index, sensor ->
    SensorCapability("${sensor.type}:$index", sensor.type, sensor.name, sensor.vendor, sensor.version,
      sensor.resolution, sensor.power, sensor.minDelay, sensor.fifoMaxEventCount, sensor.reportingMode,
      sensor.isWakeUpSensor, sensor.type in selectedTypes && manager?.getDefaultSensor(sensor.type) == sensor)
  }
  companion object {
    val activityTypes = setOf(Sensor.TYPE_STEP_COUNTER, Sensor.TYPE_STEP_DETECTOR, Sensor.TYPE_SIGNIFICANT_MOTION)
    fun rate(type: Int, saver: Boolean): Int? = when (type) {
      Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_LINEAR_ACCELERATION -> if (saver) 12 else 25
      Sensor.TYPE_GYROSCOPE -> if (saver) 10 else 25
      Sensor.TYPE_GRAVITY, Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR,
      Sensor.TYPE_GAME_ROTATION_VECTOR -> if (saver) 5 else 10
      Sensor.TYPE_MAGNETIC_FIELD -> 5
      Sensor.TYPE_PRESSURE -> 1
      else -> null // On-change / one-shot sensors have no promised periodic rate.
    }
  }
}
