package com.example.yourheatmaps.data

import org.junit.Assert.assertEquals
import org.junit.Test

class GridCellTest {

  @Test
  fun quantizes_toThreeDecimals() {
    assertEquals(GridCell(37.123, -122.988), GridCell.from(37.123456, -122.987654))
  }

  @Test
  fun nearbyCoordinates_withinOneCell_bucketTogether() {
    assertEquals(GridCell.from(51.500100, 0.100100), GridCell.from(51.500199, 0.100199))
  }

  @Test
  fun coordinates_acrossCellBoundary_bucketApart() {
    // 0.0005° rounds away from each other: 51.50049 -> 51.500, 51.50051 -> 51.501
    assertEquals(GridCell(51.500, 0.100), GridCell.from(51.500499, 0.100))
    assertEquals(GridCell(51.501, 0.100), GridCell.from(51.500501, 0.100))
  }

  @Test
  fun negativeCoordinates_roundCorrectly() {
    assertEquals(GridCell(-33.867, -151.206), GridCell.from(-33.867499, -151.206500))
  }
}
