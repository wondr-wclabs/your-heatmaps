package com.example.yourheatmaps.data

import com.example.yourheatmaps.data.db.LocationVisitEntity
import java.util.Calendar
import java.util.TimeZone

enum class HeatRange(val label: String) { TODAY("Today"), WEEK("7 days"), ALL("All time") }

fun heatRangeStart(nowMs: Long, range: HeatRange, timeZone: TimeZone = TimeZone.getDefault()): Long {
  val today = localDayBounds(nowMs, timeZone).first
  return when (range) {
    HeatRange.TODAY -> today
    HeatRange.WEEK -> Calendar.getInstance(timeZone).apply {
      timeInMillis = today
      add(Calendar.DAY_OF_YEAR, -6)
    }.timeInMillis
    HeatRange.ALL -> 0L
  }
}

data class HeatCell(val cell: GridCell, val durationMs: Long, val lastLocation: LiveLocation? = null)

/** Real recorded dwell intervals, clipped to the selected local calendar range. */
fun aggregateHeatCells(
  visits: List<LocationVisitEntity>,
  location: LiveLocation?,
  tracking: Boolean,
  nowMs: Long,
  range: HeatRange,
  timeZone: TimeZone = TimeZone.getDefault(),
): List<HeatCell> {
  val start = heatRangeStart(nowMs, range, timeZone)
  val intervals = mutableMapOf<GridCell, MutableList<Pair<Long, Long>>>()
  val measurements = mutableMapOf<GridCell, LiveLocation>()
  fun add(cell: GridCell, from: Long, to: Long) {
    val a = maxOf(from, start)
    val b = minOf(to, nowMs)
    if (b > a && cell.lat.isFinite() && cell.lng.isFinite()) {
      intervals.getOrPut(cell) { mutableListOf() }.add(a to b)
    }
  }
  visits.forEach {
    val cell = GridCell(it.cellLat, it.cellLng)
    add(cell, it.startedAt, it.endedAt)
    val fix = it.lastMeasurement()
    if (fix != null && fix.timestampMs <= nowMs && it.endedAt >= start &&
      fix.timestampMs >= (measurements[cell]?.timestampMs ?: 0L)) measurements[cell] = fix
  }
  if (tracking && location != null && location.timestampMs > 0L) {
    add(GridCell.from(location.latitude, location.longitude), location.timestampMs,
      minOf(nowMs, location.timestampMs + DefaultLocationRepository.MAX_GAP_MS))
    if (validCoordinates(location.latitude, location.longitude) && location.timestampMs <= nowMs) {
      measurements[GridCell.from(location.latitude, location.longitude)] = location
    }
  }
  return intervals.map { (cell, values) ->
    var end = Long.MIN_VALUE
    var duration = 0L
    values.sortedBy { it.first }.forEach { (a, b) ->
      duration += (b - maxOf(a, end)).coerceAtLeast(0L)
      end = maxOf(end, b)
    }
    HeatCell(cell, duration, measurements[cell])
  }.sortedByDescending { it.durationMs }
}
