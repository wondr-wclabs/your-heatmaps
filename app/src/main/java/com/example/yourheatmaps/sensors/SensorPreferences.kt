package com.example.yourheatmaps.sensors

import android.content.Context
import com.example.yourheatmaps.commitEdit

/** Optional assistance never turns on implicitly for an existing GPS user. */
class SensorPreferences(context: Context) {
  private val prefs = context.applicationContext.getSharedPreferences("sensor_assistance", Context.MODE_PRIVATE)
  var enabled: Boolean
    get() = prefs.getBoolean("enabled", false)
    set(value) { check(prefs.commitEdit { putBoolean("enabled", value) }) }
  var activityEnabled: Boolean
    get() = prefs.getBoolean("activity", false)
    set(value) { check(prefs.commitEdit { putBoolean("activity", value) }) }
  var profile: BatteryProfile
    get() = runCatching { BatteryProfile.valueOf(prefs.getString("profile", "STANDARD")!!) }.getOrDefault(BatteryProfile.STANDARD)
    set(value) { check(prefs.commitEdit { putString("profile", value.name) }) }
}
