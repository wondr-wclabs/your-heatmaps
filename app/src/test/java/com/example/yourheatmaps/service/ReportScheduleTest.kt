package com.example.yourheatmaps.service

import org.junit.Assert.*
import org.junit.Test
import java.util.*

class ReportScheduleTest {
  private val zone=TimeZone.getTimeZone("Africa/Lagos")
  private fun at(day: Int,hour: Int=0,minute: Int=0,z: TimeZone=zone)=Calendar.getInstance(z).apply {
    clear(); set(2026,Calendar.OCTOBER,day,hour,minute)
  }.timeInMillis
  @Test fun eveningReportCoversTodayUpToChosenTimeNotLateDelivery() {
    val report=dueReportWindow(at(5,23,30),22*60,true,zone)
    assertEquals(at(5),report.start); assertEquals(at(5,22),report.end); assertEquals(report.end,report.dueAt)
  }
  @Test fun nextScheduleSkipsAlreadyDueTime() {
    assertEquals(at(5,22),nextReportTime(at(5,21),22*60,zone))
    assertEquals(at(6,22),nextReportTime(at(5,22),22*60,zone))
  }
  @Test fun beforeChosenTimeOnlyPreviousDueWindowIsRecoverable() {
    val report=dueReportWindow(at(6,10),22*60,true,zone)
    assertEquals(at(5),report.start); assertEquals(at(5,22),report.end)
  }
  @Test fun completedDayModeUsesPreviousLocalCalendarDay() {
    val report=dueReportWindow(at(6,22,30),22*60,false,zone)
    assertEquals(at(5),report.start); assertEquals(at(6),report.end)
    assertEquals(at(6,22),report.dueAt)
  }
  @Test fun midnightTodaySoFarDoesNotInventCompletedDay() {
    val report=dueReportWindow(at(6,0,1),0,true,zone)
    assertEquals(report.start,report.end)
  }
  @Test fun completedDayAcrossDstIsNotAssumedToBe24Hours() {
    val z=TimeZone.getTimeZone("America/New_York")
    val now=Calendar.getInstance(z).apply { clear(); set(2026,Calendar.NOVEMBER,2,10,0) }.timeInMillis
    val report=dueReportWindow(now,9*60,false,z)
    assertEquals(25*60*60*1000L,report.end-report.start)
  }
  @Test(expected=IllegalArgumentException::class) fun invalidMinutesRejected() { nextReportTime(at(5),1440,zone) }
}
