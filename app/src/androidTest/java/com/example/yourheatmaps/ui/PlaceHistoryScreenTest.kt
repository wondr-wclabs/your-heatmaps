package com.example.yourheatmaps.ui

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.yourheatmaps.data.*
import com.example.yourheatmaps.data.db.*
import com.example.yourheatmaps.theme.YourHeatmapsTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.TimeZone

@RunWith(AndroidJUnit4::class)
class PlaceHistoryScreenTest {
  @get:Rule val compose = createComposeRule()

  @Test fun historyReadsActualRoomStaysAndCanChangeDayAndReturnToMap() = runBlocking {
    // Isolated test database: never insert fixture visits into the user's history.
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context,HeatmapDatabase::class.java).build()
    try {
      val start = localDayBounds(System.currentTimeMillis()-3*86_400_000L,TimeZone.getDefault()).first
      listOf("House", "Gym").forEachIndexed { i,name ->
        db.namedPlaceDao().save(NamedPlaceEntity(id=i+1L,name=name,latitude=6.5,longitude=3.4+i*0.01,radiusMeters=50.0))
        db.placeStayDao().insert(PlaceStayEntity(placeId=i+1L,placeName=name,latitude=6.5,longitude=3.4+i*0.01,
          radiusMeters=50.0,startedAt=start+3_600_000L+i*3_600_000L,
          endedAt=start+3_600_000L+i*3_600_000L+(i+1)*600_000L,sessionStartedAtMs=start,isOpen=false))
      }
      var backCount=0
      compose.setContent { YourHeatmapsTheme {
        PlaceHistoryScreen(PlaceHistoryRepository(db.placeStayDao(),db.locationVisitDao(),db.namedPlaceDao()),start) { backCount++ }
      } }
      compose.waitUntil(10_000) { compose.onAllNodesWithText("Recorded time").fetchSemanticsNodes().isNotEmpty() }
      compose.onNodeWithText("0h 30m 00s").assertIsDisplayed()
      compose.onNodeWithText("0h 30m 00s matched to places and areas").assertIsDisplayed()
      compose.onNodeWithText("0h 00m 00s not assigned to a place or confirmed travel").assertIsDisplayed()
      compose.onNode(hasScrollAction()).performScrollToNode(hasText("Road & travel time"))
      compose.onNodeWithText("Road & travel time").assertIsDisplayed()
      compose.onNodeWithContentDescription("Previous day").performClick()
      compose.waitUntil(10_000) { compose.onAllNodesWithText("0h 00m 00s").fetchSemanticsNodes().isNotEmpty() }
      compose.onNode(hasScrollAction()).performScrollToNode(hasText("No confirmed place stays"))
      compose.onNodeWithText("No confirmed place stays").assertIsDisplayed()
      compose.onNodeWithContentDescription("Back to map").performClick()
      compose.runOnIdle { assertEquals(1,backCount) }
    } finally { db.close() }
  }
}
