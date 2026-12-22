package com.example.yourheatmaps.service

import com.example.yourheatmaps.data.*
import org.junit.Assert.*
import org.junit.Test
import java.util.TimeZone

class PlaceNotificationContentTest {
  private val t=1_700_000_000_000L
  private val zone=TimeZone.getTimeZone("UTC")
  private val place=ResolvedPlace(1,"Gym",PlaceBoundary.Circle(GeoPoint(6.5,3.4),50.0),"Campus")
  private val state=CurrentPlaceContext(place,supported=true,observedAt=t,supportedAt=t,durationMs=1_200_000)
  @Test fun bannerContainsPlaceAndConfirmedTimeNotRecording() {
    val content=currentPlaceNotification(state,t,true,zone)
    assertEquals("At Gym · Campus",content.title); assertEquals("0h 20m 00s here today",content.text)
    assertFalse((content.title+content.text).contains("Recording",true))
  }
  @Test fun unknownNeverGuessesAPlaceOrTime() {
    val content=currentPlaceNotification(CurrentPlaceContext(),t,true,zone)
    assertEquals("Place not identified",content.title); assertEquals("Time here not yet confirmed",content.text)
  }
  @Test fun staleBoundaryAndPausedStateUseLastConfirmedTime() {
    assertTrue(currentPlaceNotification(state,t+60_000,true,zone).title.startsWith("Last at"))
    assertTrue(currentPlaceNotification(state.copy(supported=false),t+5_000,true,zone).text.endsWith("last confirmed time"))
    assertTrue(currentPlaceNotification(state,t,false,zone).title.startsWith("Last at"))
  }
  @Test fun previousDaysTimeIsNotClaimedAsToday() {
    assertTrue(currentPlaceNotification(state,t+86_400_000,true,zone).text.startsWith("0h 00m 00s"))
  }
}
