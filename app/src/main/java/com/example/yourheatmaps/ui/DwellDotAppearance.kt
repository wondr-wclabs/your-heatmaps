package com.example.yourheatmaps.ui

import kotlin.math.sqrt

/** Shared by the map and its legend: only real recorded cells receive these styles. */
val DwellSpectrum = listOf("#6DBFA5", "#4968AC", "#9E4D91", "#F2B544", "#F4ED62")

data class DwellDotAppearance(val colorHex: String, val radius: Float)

fun dwellDotAppearance(durationMs: Long, cellSpacing: Float): DwellDotAppearance {
  val minutes = durationMs.coerceAtLeast(0L) / 60_000.0
  val band = when {
    minutes < 15 -> 0
    minutes < 60 -> 1
    minutes < 120 -> 2
    minutes < 240 -> 3
    else -> 4
  }
  // A little breathing room preserves the dotted grid instead of merging into blobs.
  val maximum = (cellSpacing.coerceAtLeast(0f) * .42f).coerceIn(1.5f, 14f)
  val radius = (1.5 + sqrt(minutes) * .32).toFloat().coerceAtMost(maximum)
  return DwellDotAppearance(DwellSpectrum[band], radius)
}
