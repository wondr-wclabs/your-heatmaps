package com.example.yourheatmaps.positioning

import android.content.Context
import java.util.UUID

class RadioPreferences(context: Context) {
  private val prefs = context.applicationContext.getSharedPreferences("radio_context", Context.MODE_PRIVATE)
  var wifiEnabled: Boolean
    get() = prefs.getBoolean("wifi", false)
    set(value) { check(prefs.edit().putBoolean("wifi", value).commit()) }
  var bleEnabled: Boolean
    get() = prefs.getBoolean("ble", false)
    set(value) { check(prefs.edit().putBoolean("ble", value).commit()) }
  var beaconService: String
    get() = prefs.getString("beacon_service", "")!!
    set(value) {
      require(value.isEmpty() || runCatching { UUID.fromString(value) }.isSuccess)
      check(prefs.edit().putString("beacon_service", value).commit())
    }
  val salt: String
    @Synchronized get() = prefs.getString("salt", null) ?: UUID.randomUUID().toString().also {
      check(prefs.edit().putString("salt", it).commit())
    }
  fun clear() { check(prefs.edit().clear().commit()) }
}
