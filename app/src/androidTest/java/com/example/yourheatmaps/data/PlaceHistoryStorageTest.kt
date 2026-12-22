package com.example.yourheatmaps.data

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.yourheatmaps.data.db.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PlaceHistoryStorageTest {
  private val t = 1_700_000_000_000L
  private fun fix(offset: Long, accuracy: Float = 3f) = LiveLocation(6.5,3.4,accuracy,t+offset)

  @Test fun v5MigrationKeepsSnapshotsAndNewCatalogAndJourneysSurviveRestart() = runBlocking {
    val context=ApplicationProvider.getApplicationContext<Context>()
    val name="heatmark-v5-test-${UUID.randomUUID()}.db"
    try {
      val entities=JSONObject(InstrumentationRegistry.getInstrumentation().context.assets
        .open("com.example.yourheatmaps.data.db.HeatmapDatabase/5.json").bufferedReader().use { it.readText() })
        .getJSONObject("database").getJSONArray("entities")
      val helper=FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context)
        .name(name).callback(object: SupportSQLiteOpenHelper.Callback(5) {
          override fun onCreate(db: SupportSQLiteDatabase) {
            for(i in 0 until entities.length()) {
              val entity=entities.getJSONObject(i); val table=entity.getString("tableName")
              db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}",table))
              val indices=entity.optJSONArray("indices")
              if(indices!=null) for(j in 0 until indices.length())
                db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}",table))
            }
            db.execSQL("INSERT INTO named_places VALUES (1,'Gym',6.5,3.4,50)")
            db.execSQL("INSERT INTO place_stays (id,placeId,placeName,latitude,longitude,radiusMeters,startedAt,endedAt,sessionStartedAtMs,isOpen) VALUES (1,1,'Gym',6.5,3.4,50,$t,${t+10_000},$t,0)")
          }
          override fun onUpgrade(db: SupportSQLiteDatabase,oldVersion: Int,newVersion: Int)=Unit
        }).build())
      helper.writableDatabase; helper.close()
      var db=Room.databaseBuilder(context,HeatmapDatabase::class.java,name).build()
      try {
        val original=db.placeStayDao().read(t,t+20_000).single()
        assertEquals("Gym",original.placeName); assertEquals("saved",original.source)
        assertTrue(original.isVenue); assertNull(original.boundaryJson); assertEquals("",original.contextPath)
        val saved=db.namedPlaceDao().readPlaces().single()
        assertEquals("place",saved.placeType); assertTrue(saved.useMappedBuilding)
        db.contextDao().installPlaces(listOf(MapPlaceEntity(-4,"Mapped POI","venue",
          "{\"type\":\"Point\",\"coordinates\":[3.4,6.5]}",t)),
          PlaceCoverageEntity(name="Test download",south=6.4,west=3.3,north=6.6,east=3.5,downloadedAt=t))
        val leg=JourneyLegEntity("$t:0:5000",t,t+5_000,t,"Test road")
        db.contextDao().saveLegs(listOf(leg,leg))
        db.close(); db=Room.databaseBuilder(context,HeatmapDatabase::class.java,name).build()
        assertEquals(1,db.contextDao().readPlaces().size); assertEquals(1,db.contextDao().coverageCount())
        assertEquals(listOf(leg),db.contextDao().readLegs(t,t+20_000))
        db.contextDao().removeCatalog()
        assertTrue(db.contextDao().readPlaces().isEmpty()); assertEquals(0,db.contextDao().coverageCount())
        assertEquals(original,db.placeStayDao().read(t,t+20_000).single())
        assertEquals(1,db.contextDao().readLegs(t,t+20_000).size)
        db.contextDao().clearLegs(); assertTrue(db.contextDao().readLegs(t,t+20_000).isEmpty())
      } finally { db.close() }
    } finally { context.deleteDatabase(name) }
  }

  @Test fun recordedStaysPersistThroughRestartRenameAndRemovalWithoutInventingGapTime() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val name = "heatmark-place-test-${UUID.randomUUID()}.db"
    var db = Room.databaseBuilder(context,HeatmapDatabase::class.java,name).build()
    try {
      db.namedPlaceDao().save(NamedPlaceEntity(id=1,name="House",latitude=6.5,longitude=3.4,radiusMeters=50.0))
      var repository = PlaceHistoryRepository(db.placeStayDao(),db.locationVisitDao(),db.namedPlaceDao())
      listOf(0L,5_000,10_000,15_000).forEach { repository.record(fix(it),t) }
      assertEquals(15_000L,repository.read(t,t+100_000).namedMs)
      repository.record(fix(20_000,Float.NaN),t)
      assertNull(db.placeStayDao().openStay())
      db.close()
      db = Room.databaseBuilder(context,HeatmapDatabase::class.java,name).build()
      repository = PlaceHistoryRepository(db.placeStayDao(),db.locationVisitDao(),db.namedPlaceDao())
      listOf(50_000L,55_000,60_000).forEach { repository.record(fix(it),t+50_000) }
      repository.finish()
      assertNull(db.placeStayDao().openStay())
      db.namedPlaceDao().save(NamedPlaceEntity(id=1,name="Home renamed",latitude=6.5,longitude=3.4,radiusMeters=100.0))
      val renamed = repository.read(t,t+100_000)
      assertEquals(25_000L,renamed.namedMs); assertEquals(2,renamed.entries.size)
      assertEquals("Home renamed",renamed.places.single().name)
      assertTrue(renamed.entries.all { it.stay.placeName == "House" && it.stay.radiusMeters == 50.0 && !it.reconstructed })
      db.namedPlaceDao().delete(1)
      assertEquals("House",repository.read(t,t+100_000).places.single().name)
      db.placeStayDao().clearAll()
      assertTrue(repository.read(t,t+100_000).entries.isEmpty())
    } finally { db.close(); context.deleteDatabase(name) }
  }

  @Test fun v4MigrationRetainsExistingVisitsNamesAndRawSessionEvidence() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val name = "heatmark-v4-test-${UUID.randomUUID()}.db"
    try {
      val testContext = InstrumentationRegistry.getInstrumentation().context
      val schema = JSONObject(testContext.assets.open("com.example.yourheatmaps.data.db.HeatmapDatabase/4.json")
        .bufferedReader().use { it.readText() }).getJSONObject("database").getJSONArray("entities")
      val helper = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context)
        .name(name).callback(object : SupportSQLiteOpenHelper.Callback(4) {
          override fun onCreate(db: SupportSQLiteDatabase) {
            for (i in 0 until schema.length()) {
              val entity = schema.getJSONObject(i)
              val table = entity.getString("tableName")
              db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}",table))
              val indices = entity.optJSONArray("indices")
              if (indices != null) for (j in 0 until indices.length())
                db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}",table))
            }
            db.execSQL("INSERT INTO location_visits VALUES (1,6.5,3.4,$t,${t+10_000},6.5,3.4,3,${t+10_000})")
            listOf(0L,5_000,10_000).forEachIndexed { i,offset ->
              db.execSQL("INSERT INTO location_samples VALUES (${i+1},1,6.5,3.4,3,${t+offset},$t)")
            }
            db.execSQL("INSERT INTO named_places VALUES (1,'House',6.5,3.4,50)")
          }
          override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }).build())
      helper.writableDatabase; helper.close()
      val db = Room.databaseBuilder(context,HeatmapDatabase::class.java,name).build()
      try {
        assertEquals(10_000L,db.locationVisitDao().latestVisit()!!.let { it.endedAt-it.startedAt })
        assertEquals("House",db.namedPlaceDao().readPlaces().single().name)
        assertEquals(3,db.locationVisitDao().historySamples(t,t+20_000,100).size)
        assertTrue(db.placeStayDao().read(t,t+20_000).isEmpty())
        val result = PlaceHistoryRepository(db.placeStayDao(),db.locationVisitDao(),db.namedPlaceDao()).read(t,t+20_000)
        assertTrue(result.reconstructed); assertEquals(10_000L,result.namedMs)
        db.placeStayDao().insert(PlaceStayEntity(placeId=1,placeName="House",latitude=6.5,longitude=3.4,radiusMeters=50.0,
          startedAt=t,endedAt=t+10_000,sessionStartedAtMs=t,isOpen=false))
        val recorded = PlaceHistoryRepository(db.placeStayDao(),db.locationVisitDao(),db.namedPlaceDao()).read(t,t+20_000)
        assertFalse(recorded.reconstructed); assertEquals(10_000L,recorded.namedMs)
      } finally { db.close() }
    } finally { context.deleteDatabase(name) }
  }
}
