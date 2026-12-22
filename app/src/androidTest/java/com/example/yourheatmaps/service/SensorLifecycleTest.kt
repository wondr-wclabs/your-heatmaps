package com.example.yourheatmaps.service

import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.yourheatmaps.data.db.HeatmapDatabase
import com.example.yourheatmaps.sensors.*
import com.example.yourheatmaps.positioning.RadioPreferences
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SensorLifecycleTest {
  @Test fun optionalCollectionDefaultsOffAndPreferencesPersistIndependently() {
    val base = ApplicationProvider.getApplicationContext<Context>()
    val prefix = "sensor-preferences-test-${UUID.randomUUID()}"
    val context = isolatedContext(base, prefix)
    try {
      val sensors = SensorPreferences(context); val radio = RadioPreferences(context)
      assertFalse(sensors.enabled); assertFalse(sensors.activityEnabled)
      assertFalse(radio.bleEnabled); assertFalse(radio.wifiEnabled)
      sensors.enabled = true; sensors.profile = BatteryProfile.SAVER
      assertTrue(SensorPreferences(context).enabled)
      assertFalse(SensorPreferences(context).activityEnabled)
      assertEquals(BatteryProfile.SAVER, SensorPreferences(context).profile)
      radio.wifiEnabled = true
      assertTrue(RadioPreferences(context).wifiEnabled); assertFalse(RadioPreferences(context).bleEnabled)
      assertEquals(radio.salt, RadioPreferences(context).salt)
      val oldSalt = radio.salt; radio.clear(); assertNotEquals(oldSalt, RadioPreferences(context).salt)
    } finally { cleanPrefs(base, prefix) }
  }

  @Test fun rapidSensorStartsPauseDrainAndDeletionCannotLeaveActiveWrites() = runBlocking {
    val base = ApplicationProvider.getApplicationContext<Context>()
    val prefix = "sensor-lifecycle-test-${UUID.randomUUID()}"
    val context = isolatedContext(base, prefix)
    val dbName = "$prefix.db"
    val db = Room.databaseBuilder(context, HeatmapDatabase::class.java, dbName).build()
    val scope = CoroutineScope(SupervisorJob()+Dispatchers.IO)
    val prefs = SensorPreferences(context)
    val coordinator = TrackingCoordinator(context, db.sensorDao(), scope, prefs)
    try {
      coordinator.start() // default-off means no collection/session insertion
      coordinator.stopAndDrain()
      assertEquals(0, count(db, "sensor_sessions"))
      prefs.enabled = true
      // Actual platform inventory/registrations; no synthetic production observations are injected.
      coordinator.start()
      withTimeout(10_000) {
        while (!coordinator.state.value.running && coordinator.state.value.error == null) delay(50)
      }
      assertNull(coordinator.state.value.error)
      coordinator.beginDiagnostic(); delay(200)
      coordinator.stopAndDrain()
      assertFalse(coordinator.state.value.running)
      assertFalse(coordinator.diagnostics.active(SystemClock.elapsedRealtimeNanos()))
      repeat(12) { coordinator.start(); coordinator.stop() }
      withTimeout(10_000) { coordinator.stopAndDrain() }
      db.sensorDao().clearSessions(); db.sensorDao().clearCalibrations(); coordinator.diagnostics.clear()
      delay(1500) // late platform callbacks cannot repopulate the isolated database after drain
      assertEquals(0, count(db, "sensor_sessions"))
      assertEquals(0, count(db, "motion_summaries"))
      assertEquals(0, count(db, "position_estimates"))
    } finally {
      coordinator.stopAndDrain(); scope.cancel(); db.close(); base.deleteDatabase(dbName); cleanPrefs(base, prefix)
    }
  }

  private fun count(db: HeatmapDatabase, table: String): Int =
    db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use { it.moveToFirst(); it.getInt(0) }
  private fun isolatedContext(base: Context, prefix: String) = object : ContextWrapper(base) {
    override fun getApplicationContext(): Context = this
    override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences("$prefix-$name", mode)
  }
  private fun cleanPrefs(base: Context, prefix: String) {
    listOf("sensor_assistance", "radio_context").forEach { base.deleteSharedPreferences("$prefix-$it") }
  }
}
