package com.example.yourheatmaps.service

import com.example.yourheatmaps.data.PlacePresence
import com.example.yourheatmaps.data.db.NamedPlaceEntity
import org.junit.Assert.*
import org.junit.Test

class ArrivalPolicyTest {
  private val t=1_700_000_000_000L
  private val place=NamedPlaceEntity(id=1,name="House",latitude=6.5,longitude=3.4,radiusMeters=50.0)
  private val arrival=PlacePresence(place,t,newlyConfirmed=true)
  @Test fun freshConfirmedArrivalCanNotify() { assertEquals(place,arrivalNoticePlace(arrival,t,t+5_000,-1)) }
  @Test fun repeatedSamePlaceAndNonTransitionsCannotNotify() {
    assertNull(arrivalNoticePlace(arrival,t,t,1))
    assertNull(arrivalNoticePlace(arrival.copy(newlyConfirmed=false),t,t,-1))
    assertNull(arrivalNoticePlace(PlacePresence(),t,t,-1))
  }
  @Test fun staleAndFutureFixesCannotNotify() {
    assertNull(arrivalNoticePlace(arrival,t,t+30_001,-1))
    assertNull(arrivalNoticePlace(arrival,t,t-1,-1))
  }
  @Test fun DifferentConfirmedPlaceCanNotifyAfterPreviousPlace() {
    assertEquals(place,arrivalNoticePlace(arrival,t,t,2))
  }
}
