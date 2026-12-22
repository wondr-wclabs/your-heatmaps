package com.example.yourheatmaps.data

import com.example.yourheatmaps.data.db.LocationVisitEntity
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class TodayDwellDurationTest {

  private val timeZone = TimeZone.getTimeZone("UTC")
  private val cell = GridCell(51.5, -0.1)
  private val otherCell = GridCell(51.501, -0.101)

  @Test
  fun storedVisit_isClippedAtLocalMidnight() {
    val now = timestamp("2026-09-24 00:30:00.000")
    val visit = visit(cell, timestamp("2026-09-23 23:30:00.000"), timestamp("2026-09-24 00:15:00.000"))

    val duration = calculateTodayDwellDurationMs(
      visits = listOf(visit),
      currentLocation = location(cell, timestamp("2026-09-24 00:15:00.000")),
      nowMs = now,
      isTracking = false,
      timeZone = timeZone,
    )

    assertEquals(15 * 60_000L, duration)
  }

  @Test
  fun currentLocation_selectsTheCurrentGridCellAfterMovement() {
    val now = timestamp("2026-09-24 12:00:00.000")
    val visits =
      listOf(
        visit(otherCell, timestamp("2026-09-24 10:00:00.000"), timestamp("2026-09-24 10:30:00.000")),
        visit(cell, timestamp("2026-09-24 11:00:00.000"), timestamp("2026-09-24 11:15:00.000")),
      )

    val duration = calculateTodayDwellDurationMs(
      visits = visits,
      currentLocation = location(cell, timestamp("2026-09-24 11:15:00.000")),
      nowMs = now,
      isTracking = false,
      timeZone = timeZone,
    )

    assertEquals(15 * 60_000L, duration)
  }

  @Test
  fun tracking_includesElapsedTimeSinceLatestSample() {
    val sampleTime = timestamp("2026-09-24 11:59:30.000")
    val now = timestamp("2026-09-24 12:01:00.000")

    val duration = calculateTodayDwellDurationMs(
      visits = listOf(visit(cell, sampleTime, sampleTime)),
      currentLocation = location(cell, sampleTime),
      nowMs = now,
      isTracking = true,
      timeZone = timeZone,
    )

    assertEquals(90_000L, duration)
  }

  @Test
  fun storedDuration_isCappedAtNow() {
    val now = timestamp("2026-09-24 12:00:00.000")
    val visit = visit(
      cell,
      timestamp("2026-09-24 11:50:00.000"),
      timestamp("2026-09-24 12:30:00.000"),
    )

    val duration = calculateTodayDwellDurationMs(
      visits = listOf(visit),
      currentLocation = location(cell, now),
      nowMs = now,
      isTracking = false,
      timeZone = timeZone,
    )

    assertEquals(10 * 60_000L, duration)
  }

  @Test
  fun futureStoredAndLiveTimestampsAreIgnored() {
    val now = timestamp("2026-09-24 12:00:00.000")
    val futureStart = timestamp("2026-09-24 12:01:00.000")
    val futureEnd = timestamp("2026-09-24 12:05:00.000")

    val duration = calculateTodayDwellDurationMs(
      visits = listOf(visit(cell, futureStart, futureEnd)),
      currentLocation = location(cell, futureStart),
      nowMs = now,
      isTracking = true,
      timeZone = timeZone,
    )

    assertEquals(0L, duration)
  }

  @Test
  fun negativeStoredDurationIsIgnored() {
    val now = timestamp("2026-09-24 12:00:00.000")
    val visit = visit(cell, now, now - 5_000L)

    val duration = calculateTodayDwellDurationMs(
      visits = listOf(visit),
      currentLocation = location(cell, now),
      nowMs = now,
      isTracking = false,
      timeZone = timeZone,
    )

    assertEquals(0L, duration)
  }

  @Test
  fun noLiveLocation_returnsZero() {
    val now = timestamp("2026-09-24 12:00:00.000")
    val visit = visit(cell, now - 60_000L, now)

    val duration = calculateTodayDwellDurationMs(
      visits = listOf(visit),
      currentLocation = null,
      nowMs = now,
      isTracking = false,
      timeZone = timeZone,
    )

    assertEquals(0L, duration)
  }

  @Test
  fun liveElapsedTime_crossingMidnight_isClipped() {
    val sampleTime = timestamp("2026-09-23 23:59:30.000")
    val now = timestamp("2026-09-24 00:00:30.000")

    val duration = calculateTodayDwellDurationMs(
      visits = emptyList(),
      currentLocation = location(cell, sampleTime),
      nowMs = now,
      isTracking = true,
      timeZone = timeZone,
    )

    assertEquals(30_000L, duration)
  }

  @Test
  fun liveElapsedTime_stopsAfterGpsFreshnessWindow() {
    val now = timestamp("2026-09-24 12:00:00.000")
    val duration = calculateTodayDwellDurationMs(emptyList(), location(cell, now - 600_000),
      now, true, timeZone)
    assertEquals(300_000L, duration)
  }

  @Test
  fun pausedWithLastKnownLocation_retainsStoredDuration() {
    val now = timestamp("2026-09-24 12:00:00.000")
    val duration = calculateTodayDwellDurationMs(listOf(visit(cell, now - 60_000, now)),
      location(cell, now), now + 60_000, false, timeZone)
    assertEquals(60_000L, duration)
  }

  private fun visit(cell: GridCell, startedAt: Long, endedAt: Long): LocationVisitEntity =
    LocationVisitEntity(
      cellLat = cell.lat,
      cellLng = cell.lng,
      startedAt = startedAt,
      endedAt = endedAt,
    )

  private fun location(cell: GridCell, timestampMs: Long): LiveLocation =
    LiveLocation(
      latitude = cell.lat,
      longitude = cell.lng,
      accuracyMeters = 5f,
      timestampMs = timestampMs,
    )

  private fun timestamp(value: String): Long =
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).apply {
      timeZone = this@TodayDwellDurationTest.timeZone
    }.parse(value)!!.time
}
