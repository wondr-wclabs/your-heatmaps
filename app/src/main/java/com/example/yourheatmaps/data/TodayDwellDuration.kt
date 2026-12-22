package com.example.yourheatmaps.data

import com.example.yourheatmaps.data.db.LocationVisitEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

fun calculateTodayDwellDurationMs(
  visits: List<LocationVisitEntity>,
  currentLocation: LiveLocation?,
  nowMs: Long,
  isTracking: Boolean,
  timeZone: TimeZone = TimeZone.getDefault(),
): Long {
  if (currentLocation == null) return 0L
  if (!currentLocation.latitude.isFinite() || !currentLocation.longitude.isFinite()) return 0L

  val (dayStart, dayEnd) = localDayBounds(nowMs, timeZone)
  val calculationEnd = minOf(nowMs, dayEnd)
  if (calculationEnd <= dayStart) return 0L

  val currentCell = GridCell.from(currentLocation.latitude, currentLocation.longitude)
  val intervals = visits
    .asSequence()
    .filter { it.cellLat == currentCell.lat && it.cellLng == currentCell.lng }
    .mapNotNull { visit ->
      interval(
        start = maxOf(visit.startedAt, dayStart),
        end = minOf(visit.endedAt, calculationEnd),
      )
    }
    .toMutableList()

  if (isTracking && currentLocation.timestampMs > 0L) {
    interval(
      start = maxOf(currentLocation.timestampMs, dayStart),
      end = minOf(calculationEnd, currentLocation.timestampMs + DefaultLocationRepository.MAX_GAP_MS),
    )?.let(intervals::add)
  }

  return mergedDuration(intervals)
}

fun formatDwellDuration(durationMs: Long): String {
  val totalSeconds = durationMs.coerceAtLeast(0L) / 1000L
  val hours = totalSeconds / 3600L
  val minutes = (totalSeconds / 60L) % 60L
  val seconds = totalSeconds % 60L
  return String.format(Locale.US, "%dh %02dm %02ds", hours, minutes, seconds)
}

fun formatCurrentDate(
  timestampMs: Long,
  locale: Locale = Locale.getDefault(),
  timeZone: TimeZone = TimeZone.getDefault(),
): String =
  SimpleDateFormat("EEEE, d MMMM yyyy", locale).apply {
    this.timeZone = timeZone
  }.format(Date(timestampMs))

private data class DwellInterval(val start: Long, val end: Long)

internal fun localDayBounds(timestampMs: Long, timeZone: TimeZone): Pair<Long, Long> {
  val calendar = Calendar.getInstance(timeZone).apply {
    timeInMillis = timestampMs
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
  }
  val start = calendar.timeInMillis
  val end = Calendar.getInstance(timeZone).apply {
    timeInMillis = start
    add(Calendar.DAY_OF_YEAR, 1)
  }.timeInMillis
  return start to end
}

private fun interval(start: Long, end: Long): DwellInterval? =
  if (end > start) DwellInterval(start, end) else null

private fun mergedDuration(intervals: List<DwellInterval>): Long {
  if (intervals.isEmpty()) return 0L

  val sorted = intervals.sortedWith(compareBy<DwellInterval> { it.start }.thenBy { it.end })
  var totalMs = 0L
  var start = sorted.first().start
  var end = sorted.first().end

  sorted.drop(1).forEach { next ->
    if (next.start <= end) {
      end = maxOf(end, next.end)
    } else {
      totalMs = addDuration(totalMs, end - start)
      start = next.start
      end = next.end
    }
  }

  return addDuration(totalMs, end - start)
}

private fun addDuration(totalMs: Long, durationMs: Long): Long =
  if (durationMs > Long.MAX_VALUE - totalMs) Long.MAX_VALUE else totalMs + durationMs
