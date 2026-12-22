package com.example.yourheatmaps.data

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.room.Room
import com.example.yourheatmaps.data.db.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import kotlinx.coroutines.flow.first

@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {
  @Test fun v3UpgradeKeepsHistoryAndNewJourneySessionsSurviveRestart() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val name = "heatmark-v3-test-${UUID.randomUUID()}.db"
    try {
      val testContext = InstrumentationRegistry.getInstrumentation().context
      val entities = JSONObject(testContext.assets.open("com.example.yourheatmaps.data.db.HeatmapDatabase/3.json")
        .bufferedReader().use { it.readText() }).getJSONObject("database").getJSONArray("entities")
      val helper = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context)
        .name(name).callback(object : SupportSQLiteOpenHelper.Callback(3) {
          override fun onCreate(db: SupportSQLiteDatabase) {
            for (i in 0 until entities.length()) {
              val entity = entities.getJSONObject(i)
              val table = entity.getString("tableName")
              db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
              val indices = entity.optJSONArray("indices")
              if (indices != null) for (j in 0 until indices.length())
                db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
            }
            db.execSQL("INSERT INTO location_visits VALUES (1, 6.5, 3.4, 1700000000000, 1700000060000, 6.500123456, 3.400123456, 5.25, 1700000060000)")
            db.execSQL("INSERT INTO location_samples VALUES (1, 1, 6.500123456, 3.400123456, 5.25, 1700000060000)")
            db.execSQL("INSERT INTO named_places VALUES (1, 'House', 6.5, 3.4, 50)")
          }
          override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }).build())
      helper.writableDatabase; helper.close()
      var db = Room.databaseBuilder(context, HeatmapDatabase::class.java, name).build()
      try {
        val old = db.locationVisitDao().observeRecentSamples(0, 100).first().single()
        assertNull(old.sessionStartedAtMs)
        assertEquals(6.500123456, old.latitude, 0.0)
        assertEquals(60_000L, db.locationVisitDao().latestVisit()!!.let { it.endedAt - it.startedAt })
        assertEquals("House", db.namedPlaceDao().observePlaces().first().single().name)
        val start = 1_700_000_100_000L
        val repository = DefaultLocationRepository(db.locationVisitDao())
        repository.recordLocation(6.5, 3.4, start, start, 2f)
        repository.recordLocation(6.5, 3.4002, start + 5_000, start, 2f)
        db.close()
        db = Room.databaseBuilder(context, HeatmapDatabase::class.java, name).build()
        val samples = db.locationVisitDao().observeRecentSamples(start, 100).first()
        assertEquals(2, samples.size)
        assertTrue(samples.all { it.sessionStartedAtMs == start })
        assertEquals(2, buildMovementTrail(samples, start + 5_000).dots.size)
        db.locationVisitDao().clearAll()
        assertTrue(db.locationVisitDao().observeRecentSamples(0, 100).first().isEmpty())
      } finally { db.close() }
    } finally { context.deleteDatabase(name) }
  }
  @Test fun v2HistoryMigratesAndSensorAndRadioTablesRemainSeparate() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val name = "heatmark-v2-test-${UUID.randomUUID()}.db"
    try {
      val testContext = InstrumentationRegistry.getInstrumentation().context
      val schema = JSONObject(testContext.assets.open("com.example.yourheatmaps.data.db.HeatmapDatabase/2.json")
        .bufferedReader().use { it.readText() }).getJSONObject("database").getJSONArray("entities")
      val helper = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context)
        .name(name).callback(object : SupportSQLiteOpenHelper.Callback(2) {
          override fun onCreate(db: SupportSQLiteDatabase) {
            for (i in 0 until schema.length()) {
              val table = schema.getJSONObject(i)
              val tableName = table.getString("tableName")
              db.execSQL(table.getString("createSql").replace("\${TABLE_NAME}", tableName))
              val indices = table.optJSONArray("indices")
              if (indices != null) for (j in 0 until indices.length())
                db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", tableName))
            }
            db.execSQL("INSERT INTO location_visits VALUES (1, 6.5, 3.4, 1700000000000, 1700000060000, 6.500123456, 3.400123456, 5.25, 1700000060000)")
            db.execSQL("INSERT INTO named_places VALUES (1, 'House', 6.5, 3.4, 50)")
            db.execSQL("INSERT INTO location_samples VALUES (1, 1, 6.500123456, 3.400123456, 5.25, 1700000060000)")
          }
          override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }).build())
      helper.writableDatabase; helper.close()
      val db = Room.databaseBuilder(context, HeatmapDatabase::class.java, name).build()
      try {
        assertEquals(6.500123456, db.locationVisitDao().latestVisit()!!.lastLatitude!!, 0.0)
        db.sensorDao().start(SensorSessionEntity("test", "test-boot", 1700000070000, 100))
        db.sensorDao().summarize(MotionSummaryEntity(sessionId = "test", timestampMs = 1700000070000,
          elapsedNs = 200, motion = "WALKING", sessionSteps = 4, headingDegrees = 90.0, relativeHeightMeters = null))
        db.sensorDao().estimate(PositionEstimateEntity(sessionId = "test", timestampMs = 1700000070000,
          elapsedNs = 200, eastMeters = 1.0, northMeters = 2.0, uncertaintyMeters = 3.0, source = "step_heading_estimate"))
        db.radioDao().save(listOf(RadioFingerprintEntity("test-survey", "salted-test-hash", -50, 1700000070000)))
        fun count(table: String): Int = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use {
          it.moveToFirst(); it.getInt(0)
        }
        assertEquals(1, count("location_samples")) // estimates cannot populate GPS tables
        assertEquals(1, count("named_places"))
        db.sensorDao().clearSessions()
        assertEquals(0, count("motion_summaries")); assertEquals(0, count("position_estimates"))
        assertEquals(1, count("location_samples"))
        db.radioDao().clear(); assertEquals(0, count("radio_fingerprints"))
      } finally { db.close() }
    } finally { context.deleteDatabase(name) }
  }
  @Test fun v1HistorySurvivesAndNewMeasurementsAndNamesPersist() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val name = "heatmark-migration-test-${UUID.randomUUID()}.db"
    try {
      val helper = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context)
        .name(name).callback(object : SupportSQLiteOpenHelper.Callback(1) {
          override fun onCreate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE location_visits (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, cellLat REAL NOT NULL, cellLng REAL NOT NULL, startedAt INTEGER NOT NULL, endedAt INTEGER NOT NULL)")
            db.execSQL("CREATE INDEX index_location_visits_cellLat_cellLng_endedAt ON location_visits (cellLat, cellLng, endedAt)")
            db.execSQL("INSERT INTO location_visits VALUES (1, 6.5, 3.4, 1700000000000, 1700000060000)")
          }
          override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }).build())
      helper.writableDatabase
      helper.close()
      val db = Room.databaseBuilder(context, HeatmapDatabase::class.java, name).build()
      try {
        val old = db.locationVisitDao().latestVisit()!!
        assertEquals(60_000L, old.endedAt - old.startedAt)
        assertNull(old.lastLatitude)
        NamedPlaceRepository(db.namedPlaceDao()).save(NamedPlaceEntity(name = "House", latitude = 6.5,
          longitude = 3.4, radiusMeters = 50.0))
        DefaultLocationRepository(db.locationVisitDao()).recordLocation(6.500123456, 3.400123456,
          1_700_000_070_000L, accuracyMeters = 5.25f)
        assertEquals(6.500123456, db.locationVisitDao().latestVisit()!!.lastLatitude!!, 0.0)
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM named_places").use {
          it.moveToFirst(); assertEquals(1, it.getInt(0))
        }
        db.locationVisitDao().clearAll()
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM location_samples").use {
          it.moveToFirst(); assertEquals(0, it.getInt(0))
        }
      } finally { db.close() }
    } finally { context.deleteDatabase(name) }
  }
}
