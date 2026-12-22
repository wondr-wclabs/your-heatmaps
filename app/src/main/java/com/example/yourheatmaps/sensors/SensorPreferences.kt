package com.example.yourheatmaps.sensors

import android.content.Context

/** Optional assistance never turns on implicitly for an existing GPS user. */
class SensorPreferences(context: Context) {
  private val prefs = context.applicationContext.getSharedPreferences("sensor_assistance", Context.MODE_PRIVATE)
  var enabled: Boolean
    get() = prefs.getBoolean("enabled", false)
    set(value) { check(prefs.edit().putBoolean("enabled", value).commit()) }
  var activityEnabled: Boolean
    get() = prefs.getBoolean("activity", false)
    set(value) { check(prefs.edit().putBoolean("activity", value).commit()) }
  var profile: BatteryProfile
    get() = runCatching { BatteryProfile.valueOf(prefs.getString("profile", "STANDARD")!!) }.getOrDefault(BatteryProfile.STANDARD)
    set(value) { check(prefs.edit().putString("profile", value.name).commit()) }
}
