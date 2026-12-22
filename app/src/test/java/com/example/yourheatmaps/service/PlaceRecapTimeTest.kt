package com.example.yourheatmaps.service

import com.example.yourheatmaps.data.localDayBounds
import org.junit.Assert.*
import org.junit.Test
import java.util.*

class PlaceRecapTimeTest {
  private fun moment(zone: TimeZone, year: Int, month: Int, day: Int, hour: Int, minute: Int) =
    Calendar.getInstance(zone).apply { clear(); set(year,month-1,day,hour,minute) }.timeInMillis
  @Test fun beforeFiveMinutesSchedulesTodayAndAtFiveSchedulesTomorrow() {
    val zone=TimeZone.getTimeZone("Africa/Lagos")
    assertEquals(moment(zone,2026,10,5,0,5),nextRecapTime(moment(zone,2026,10,5,0,0),zone))
    assertEquals(moment(zone,2026,10,6,0,5),nextRecapTime(moment(zone,2026,10,5,0,5),zone))
  }
  @Test fun dstRecapUsesLocalCalendarNotFixedTwentyFourHours() {
    val zone=TimeZone.getTimeZone("America/New_York")
    val before=moment(zone,2026,3,8,0,5)
    val next=nextRecapTime(before,zone)
    assertEquals(moment(zone,2026,3,9,0,5),next)
    assertEquals(23*60*60*1_000L,next-before)
  }
  @Test fun localDaysHaveCorrectDstLengths() {
    val zone=TimeZone.getTimeZone("America/New_York")
    val spring=localDayBounds(moment(zone,2026,3,8,12,0),zone)
    val autumn=localDayBounds(moment(zone,2026,11,1,12,0),zone)
    assertEquals(23*60*60*1_000L,spring.second-spring.first)
    assertEquals(25*60*60*1_000L,autumn.second-autumn.first)
  }
}
