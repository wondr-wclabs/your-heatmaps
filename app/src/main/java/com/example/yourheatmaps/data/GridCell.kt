package com.example.yourheatmaps.data

import kotlin.math.roundToLong

/**
 * A cell in the coordinate grid that locations are bucketed into before they are stored.
 * Two coordinates in the same cell count as "the same place" for dwell-time purposes.
 */
data class GridCell(val lat: Double, val lng: Double) {

  companion object {
    // ~111m per 0.001° of latitude: close enough to a "part of a street / corner of a building" bucket.
    const val GRID_DECIMALS = 3
    private val SCALE = Math.pow(10.0, GRID_DECIMALS.toDouble())

    fun from(latitude: Double, longitude: Double): GridCell =
      GridCell((latitude * SCALE).roundToLong() / SCALE, (longitude * SCALE).roundToLong() / SCALE)
  }
}
