package com.example.yourheatmaps.service

import com.example.yourheatmaps.data.localDayBounds
import java.util.*

data class ReportWindow(val start: Long, val end: Long, val dueAt: Long)
fun nextReportTime(now: Long, minutes: Int, zone: TimeZone=TimeZone.getDefault()): Long {
  require(minutes in 0..1439)
  val due=Calendar.getInstance(zone).apply {
    timeInMillis=now; set(Calendar.HOUR_OF_DAY,minutes/60); set(Calendar.MINUTE,minutes%60)
    set(Calendar.SECOND,0); set(Calendar.MILLISECOND,0)
  }
  if(due.timeInMillis<=now) due.add(Calendar.DAY_OF_YEAR,1)
  return due.timeInMillis
}
/** The latest scheduled report, with a stable cutoff even if Android delivers the alarm late. */
fun dueReportWindow(now: Long, minutes: Int, todaySoFar: Boolean, zone: TimeZone=TimeZone.getDefault()): ReportWindow {
  require(minutes in 0..1439)
  val due=Calendar.getInstance(zone).apply {
    timeInMillis=now; set(Calendar.HOUR_OF_DAY,minutes/60); set(Calendar.MINUTE,minutes%60)
    set(Calendar.SECOND,0); set(Calendar.MILLISECOND,0)
  }
  if(due.timeInMillis>now) due.add(Calendar.DAY_OF_YEAR,-1)
  val day=localDayBounds(due.timeInMillis,zone)
  return if(todaySoFar) ReportWindow(day.first,due.timeInMillis,due.timeInMillis)
    else ReportWindow(localDayBounds(day.first-1,zone).first,day.first,due.timeInMillis)
}
