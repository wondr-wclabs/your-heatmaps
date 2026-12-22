package com.example.yourheatmaps.positioning

import android.content.Context
import com.example.yourheatmaps.commitEdit
import java.util.UUID

class RadioPreferences(context: Context) {
  private val prefs = context.applicationContext.getSharedPreferences("radio_context", Context.MODE_PRIVATE)
  var wifiEnabled: Boolean
    get() = prefs.getBoolean("wifi", false)
    set(value) { check(prefs.commitEdit { putBoolean("wifi", value) }) }
  var bleEnabled: Boolean
    get() = prefs.getBoolean("ble", false)
    set(value) { check(prefs.commitEdit { putBoolean("ble", value) }) }
  var beaconService: String
    get() = prefs.getString("beacon_service", "")!!
    set(value) {
      require(value.isEmpty() || runCatching { UUID.fromString(value) }.isSuccess)
      check(prefs.commitEdit { putString("beacon_service", value) })
    }
  val salt: String
    @Synchronized get() = prefs.getString("salt", null) ?: UUID.randomUUID().toString().also {
      check(prefs.commitEdit { putString("salt", it) })
    }
  fun clear() { check(prefs.commitEdit { clear() }) }
}
